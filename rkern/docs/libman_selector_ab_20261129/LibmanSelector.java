import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.StandardSocketOptions;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.util.Comparator;
import java.util.HashSet;
import java.util.PriorityQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.Consumer;

/** Test transport. Any worker can lead; the worker taking a socket runs its I/O directly. */
final class LibmanSelector implements AutoCloseable {
    private static final int ACCEPT_LIMIT = 32;
    private static final int POLL_EVERY = 64;
    private static final long STALL_NS = TimeUnit.SECONDS.toNanos(30);
    private final boolean audit = Boolean.getBoolean("rkern.bench.libmanAudit");
    private final ReentrantLock leadership = new ReentrantLock(true);
    private final Object returns = new Object();
    private final AtomicInteger live = new AtomicInteger();
    private final AtomicInteger writing = new AtomicInteger();
    private final AtomicReference<Throwable> failure = new AtomicReference<>();
    private final HashSet<Peer> peers = new HashSet<>();
    private final PriorityQueue<Peer> stalls = new PriorityQueue<>(Comparator.comparingLong(p -> p.stall));
    private final Selector selector = Selector.open();
    private final ServerSocketChannel listener;
    private final LibmanBenchmark.Fixture fixture;
    private final boolean wakeOnlyWhenWaiting;
    private final int capacity, sendBuffer;
    private final Worker[] workers;
    private final Consumer<SelectionKey> collect = this::collect;
    private volatile boolean stopping;
    private boolean closed;
    private Peer first, last, returnedFirst, returnedLast;
    private boolean acceptReady;
    private boolean waitingInSelect; // guarded by returns
    private int dispatches;

    LibmanSelector(InetSocketAddress address, int capacity, int owners, int sendBuffer,
            LibmanBenchmark.Fixture fixture, boolean wakeOnlyWhenWaiting) throws IOException {
        this.capacity = capacity;
        this.sendBuffer = sendBuffer;
        this.fixture = fixture;
        this.wakeOnlyWhenWaiting = wakeOnlyWhenWaiting;
        ServerSocketChannel open = null;
        try {
            open = ServerSocketChannel.open();
            open.configureBlocking(false);
            open.bind(address, Math.min(capacity, 1024));
            open.register(selector, SelectionKey.OP_ACCEPT);
        } catch (IOException | RuntimeException error) {
            if (open != null) try { open.close(); } catch (IOException close) { error.addSuppressed(close); }
            try { selector.close(); } catch (IOException close) { error.addSuppressed(close); }
            throw error;
        }
        listener = open;
        workers = new Worker[owners];
        for (int i = 0; i < owners; i++) workers[i] = new Worker(i);
        for (Worker worker : workers) worker.thread.start();
    }

    int port() throws IOException { return ((InetSocketAddress) listener.getLocalAddress()).getPort(); }

    int sockets() { return live.get(); }

    private final class Worker implements Runnable {
        final Thread thread;
        long selects, claims, reads, writes, wakes, interests, overlaps, contended, resets, zeroWrites;
        Worker(int index) { thread = Thread.ofPlatform().name("libman-" + index).unstarted(this); }

        @Override public void run() {
            try {
                while (!stopping) {
                    if (leadership.isLocked()) contended++;
                    leadership.lock();
                    Peer peer;
                    try { peer = take(this); }
                    finally { leadership.unlock(); }
                    if (peer == null) break;

                    // This worker owns the whole socket until its completion is published.
                    long generation = peer.generation;
                    peer.handlerThread = thread;
                    try {
                        peer.handle(this);
                    } catch (IOException reset) {
                        resets++;
                        peer.closeRequested = true;
                    } catch (RuntimeException | Error error) {
                        peer.closeRequested = true;
                        throw error;
                    } finally {
                        peer.handlerThread = null;
                        publish(peer, generation, this);
                    }
                }
            } catch (Throwable error) {
                failure.compareAndSet(null, error);
                stopping = true;
                selector.wakeup();
            }
        }
    }

    private Peer take(Worker worker) throws IOException {
        while (!stopping) {
            applyReturns(worker);
            expireStalls();
            if (acceptReady) {
                acceptReady = false;
                accept();
            }
            if (first != null && dispatches < POLL_EVERY) {
                Peer peer = first;
                first = peer.next;
                if (first == null) last = null;
                peer.next = null;
                peer.linked = false;
                if (peer.disposed) continue;
                if (peer.executing) throw new IllegalStateException("duplicate socket claim");
                peer.executing = true;
                peer.generation++;
                updateInterest(peer, 0, worker);
                worker.claims++;
                dispatches++;
                return peer;
            }
            dispatches = 0;
            if (first != null) {
                worker.selects++;
                selector.selectNow(collect);
            } else if (stalls.isEmpty()) {
                waitForSelect(worker, 0);
            } else {
                long delay = stalls.peek().stall - System.nanoTime();
                if (delay > 0) waitForSelect(worker, 1 + (delay - 1) / 1_000_000);
            }
        }
        return null;
    }

    private void waitForSelect(Worker worker, long delayMs) throws IOException {
        if (wakeOnlyWhenWaiting) {
            synchronized (returns) {
                // The publisher sees the wait marker or leaves a return for the leader to consume.
                if (returnedFirst != null || stopping) return;
                waitingInSelect = true;
            }
        }
        try {
            worker.selects++;
            if (delayMs == 0) selector.select(collect);
            else selector.select(collect, delayMs);
        } finally {
            if (wakeOnlyWhenWaiting) {
                synchronized (returns) { waitingInSelect = false; }
            }
        }
    }

    private void collect(SelectionKey key) {
        if (!key.isValid()) return;
        if (key.channel() == listener) {
            acceptReady = true;
        } else {
            Peer peer = (Peer) key.attachment();
            if (peer.executing) throw new IllegalStateException("readiness while claimed");
            peer.ready |= key.readyOps();
            enqueue(peer);
        }
    }

    private void accept() throws IOException {
        for (int i = 0; i < ACCEPT_LIMIT; i++) {
            SocketChannel channel = listener.accept();
            if (channel == null) return;
            if (live.get() >= capacity) {
                channel.close();
                continue;
            }
            try {
                channel.configureBlocking(false);
                channel.setOption(StandardSocketOptions.TCP_NODELAY, true);
                if (sendBuffer != 0) channel.setOption(StandardSocketOptions.SO_SNDBUF, sendBuffer);
                Peer peer = new Peer(channel);
                peers.add(peer);
                live.incrementAndGet();
                enqueue(peer);
            } catch (IOException error) {
                channel.close();
            }
        }
    }

    private void enqueue(Peer peer) {
        if (peer.linked || peer.disposed) return;
        peer.linked = true;
        if (last == null) first = peer;
        else last.next = peer;
        last = peer;
    }

    private void publish(Peer peer, long generation, Worker worker) {
        boolean wake;
        synchronized (returns) {
            peer.completedGeneration = generation;
            boolean empty = returnedLast == null;
            wake = empty && (!wakeOnlyWhenWaiting || waitingInSelect);
            if (empty) returnedFirst = peer;
            else returnedLast.returnNext = peer;
            returnedLast = peer;
        }
        if (wake) {
            worker.wakes++;
            selector.wakeup();
        }
    }

    private void applyReturns(Worker worker) throws IOException {
        Peer peer;
        synchronized (returns) {
            peer = returnedFirst;
            returnedFirst = returnedLast = null;
        }
        while (peer != null) {
            Peer next = peer.returnNext;
            peer.returnNext = null;
            if (!peer.executing || peer.completedGeneration != peer.generation)
                throw new IllegalStateException("stale or duplicate socket completion");
            peer.executing = false;
            if (peer.closeRequested || peer.draining && peer.output == null) {
                dispose(peer);
            } else {
                if (peer.blocked && peer.stall == 0) {
                    peer.stall = System.nanoTime() + STALL_NS;
                    stalls.add(peer);
                } else if (!peer.blocked) {
                    clearStall(peer);
                }
                int interest = peer.draining || peer.input == null ? 0 : SelectionKey.OP_READ;
                if (peer.blocked) interest |= SelectionKey.OP_WRITE;
                updateInterest(peer, interest, worker);
                if (peer.output != null && !peer.blocked) enqueue(peer);
            }
            peer = next;
        }
    }

    private static void updateInterest(Peer peer, int value, Worker worker) {
        if (peer.key.interestOps() == value) return;
        peer.key.interestOps(value);
        worker.interests++;
    }

    private void expireStalls() throws IOException {
        for (Peer peer; (peer = stalls.peek()) != null && System.nanoTime() - peer.stall >= 0;) {
            stalls.remove();
            peer.stall = 0;
            if (!peer.executing) dispose(peer);
        }
    }

    private void clearStall(Peer peer) {
        if (peer.stall == 0) return;
        stalls.remove(peer);
        peer.stall = 0;
    }

    private void dispose(Peer peer) throws IOException {
        if (peer.disposed) return;
        peer.disposed = true;
        clearStall(peer);
        peer.key.cancel();
        peers.remove(peer);
        live.decrementAndGet();
        try { peer.channel.close(); }
        finally {
            peer.input = peer.output = null;
            if (peer.endpoint != null) peer.endpoint.release();
        }
    }

    private final class Peer implements LibmanBenchmark.RawPeer {
        final SocketChannel channel;
        final SelectionKey key;
        Peer next, returnNext;
        LibmanBenchmark.Session endpoint;
        ByteBuffer input, output;
        Thread handlerThread;
        long generation, completedGeneration, stall;
        int ready;
        boolean linked, executing, disposed, blocked, draining, closeRequested;

        Peer(SocketChannel channel) throws IOException {
            this.channel = channel;
            key = channel.register(selector, 0, this);
        }

        @Override public boolean read(ByteBuffer target) {
            verifyHandler();
            if (draining || closeRequested) return false;
            if (input != null || !target.hasRemaining()) throw new IllegalStateException("invalid READ arm");
            input = target;
            return true;
        }

        @Override public boolean write(ByteBuffer source) {
            verifyHandler();
            if (draining || closeRequested) return false;
            if (output != null || !source.hasRemaining()) throw new IllegalStateException("invalid WRITE arm");
            output = source;
            return true;
        }

        private void verifyHandler() {
            if (handlerThread != Thread.currentThread()) throw new IllegalStateException("wrong socket handler");
        }

        void handle(Worker worker) throws IOException {
            if (endpoint == null) {
                endpoint = fixture.newSession(this);
                endpoint.open();
            }
            if ((ready & SelectionKey.OP_WRITE) != 0) blocked = false;
            if ((ready & SelectionKey.OP_READ) != 0 && input != null && !draining) {
                if (audit && writing.get() != 0) worker.overlaps++;
                worker.reads++;
                int bytes = channel.read(input);
                if (bytes != 0) {
                    input = null;
                    if (bytes < 0) draining = true;
                    endpoint.onRawRead(bytes);
                }
            }
            ready = 0;
            if (blocked || output == null) return;
            if (audit) writing.incrementAndGet();
            int bytes;
            try {
                worker.writes++;
                bytes = channel.write(output);
            } finally {
                if (audit) writing.decrementAndGet();
            }
            blocked = bytes == 0;
            if (blocked) {
                worker.zeroWrites++;
            } else if (!draining || !output.hasRemaining()) {
                output = null;
                endpoint.onRawWrite(bytes, false);
            }
        }
    }

    @Override public synchronized void close() throws IOException {
        if (closed) return;
        stopping = true;
        selector.wakeup();
        boolean interrupted = false;
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        var shutdown = new IOException("Libman Selector shutdown failed");
        try {
            for (Worker worker : workers) {
                try {
                    long left = deadline - System.nanoTime();
                    if (left > 0) worker.thread.join(Math.max(1, TimeUnit.NANOSECONDS.toMillis(left)));
                } catch (InterruptedException stop) {
                    interrupted = true;
                }
                if (worker.thread.isAlive()) shutdown.addSuppressed(new IOException("alive: " + worker.thread.getName()));
            }
            if (shutdown.getSuppressed().length != 0) {
                try { selector.close(); } finally { listener.close(); }
                throw shutdown;
            }
            for (Peer peer : peers.toArray(Peer[]::new)) {
                try { dispose(peer); }
                catch (IOException close) { shutdown.addSuppressed(close); }
            }
            first = last = returnedFirst = returnedLast = null;
            try { listener.close(); } catch (IOException close) { shutdown.addSuppressed(close); }
            try { selector.close(); } catch (IOException close) { shutdown.addSuppressed(close); }
            closed = true;
            if (failure.get() != null) shutdown.addSuppressed(failure.get());
            if (!peers.isEmpty() || !stalls.isEmpty() || live.get() != 0)
                shutdown.addSuppressed(new IOException("retained selector work"));
            if (shutdown.getSuppressed().length != 0) throw shutdown;
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    void printStats() {
        for (Worker w : workers) System.out.printf("WORKER %s %d %d %d %d %d %d %d %d %d %d%n",
                w.thread.getName(), w.selects, w.claims, w.reads, w.writes, w.wakes, w.interests,
                w.overlaps, w.contended, w.resets, w.zeroWrites);
    }
}
