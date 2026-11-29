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
    private static final long BATCH_NS = 50_000;
    private static final long DISPATCH_POLL_NS = 250_000;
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
    private final boolean followerDispatch;
    private final int batchLimit;
    private final int capacity, sendBuffer;
    private final Worker[] workers;
    private final Consumer<SelectionKey> collect = this::collect;
    private volatile boolean stopping;
    private boolean closed;
    private Peer first, last, returnedFirst, returnedLast;
    // The return monitor publishes both lists and serializes D's role selection.
    private Peer postedFirst, postedLast;
    private boolean dispatcherLeading;
    private int idleFollowers;
    private int postedSinceLead;
    private long nextLeadNs;
    private boolean acceptReady;
    private boolean waitingInSelect; // guarded by returns
    private int dispatches;
    private long lastPollNs; // current leader only, for audit

    LibmanSelector(InetSocketAddress address, int capacity, int owners, int sendBuffer,
            LibmanBenchmark.Fixture fixture, boolean wakeOnlyWhenWaiting, boolean followerDispatch, int batchLimit)
            throws IOException {
        this.capacity = capacity;
        this.sendBuffer = sendBuffer;
        this.fixture = fixture;
        this.wakeOnlyWhenWaiting = wakeOnlyWhenWaiting;
        this.followerDispatch = followerDispatch;
        this.batchLimit = batchLimit;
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
        long followerJobs, leaderJobs, jobsWhilePolling, followerSignals, continuationJobs, cleanupJobs;
        long followerWaitNs, postedWaitNs, postedSamples;
        long electionWaitNs, leaderRoleNs, maxPollGapNs;
        long batches, batchItems, batchYields, readyJobs;
        int maxBatch;
        final Peer[] agenda = batchLimit == 0 ? null : new Peer[batchLimit];
        final DelayHistogram readyDelay = audit ? new DelayHistogram() : null;
        final DelayHistogram postedDelay = audit ? new DelayHistogram() : null;
        Worker(int index) { thread = Thread.ofPlatform().name("libman-" + index).unstarted(this); }

        @Override public void run() {
            try {
                while (!stopping) {
                    if (batchLimit != 0) {
                        int count = takeBatch(this);
                        if (count == 0) break;
                        runBatch(count);
                        continue;
                    }
                    Peer peer = followerDispatch ? takeDispatched(this) : takeClassic(this);
                    if (peer == null) break;
                    handle(peer);
                }
            } catch (Throwable error) {
                failure.compareAndSet(null, error);
                stop();
            }
        }

        private void runBatch(int count) throws IOException {
            int index = 0;
            long deadline = System.nanoTime() + BATCH_NS;
            try {
                while (index < count && !stopping && (index == 0 || System.nanoTime() - deadline < 0)) {
                    Peer peer = agenda[index];
                    agenda[index++] = null;
                    handle(peer);
                }
            } finally {
                if (index < count) batchYields++;
                for (; index < count; index++) {
                    Peer peer = agenda[index];
                    agenda[index] = null;
                    post(peer, this, peer.readyPublication);
                }
            }
        }

        private void handle(Peer peer) throws IOException {
            if (peer.disposed) {
                closeSocket(peer);
                return;
            }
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
                if (followerDispatch && !stopping && canContinueWrite(peer)) post(peer, this);
                else publish(peer, generation, this);
            }
        }
    }

    private Peer takeClassic(Worker worker) throws IOException {
        if (leadership.isLocked()) worker.contended++;
        long started = audit ? System.nanoTime() : 0L;
        leadership.lock();
        long elected = audit ? System.nanoTime() : 0L;
        if (audit) worker.electionWaitNs += elected - started;
        try { return take(worker); }
        finally {
            if (audit) worker.leaderRoleNs += System.nanoTime() - elected;
            leadership.unlock();
        }
    }

    private Peer takeDispatched(Worker worker) throws IOException, InterruptedException {
        long started = audit ? System.nanoTime() : 0L;
        synchronized (returns) {
            while (!stopping) {
                if (!dispatcherLeading) {
                    dispatcherLeading = true;
                    break;
                }
                if (postedFirst != null) return takePosted(worker, true);
                awaitFollower(worker);
            }
            if (stopping) return null;
        }
        long elected = audit ? System.nanoTime() : 0L;
        if (audit) worker.electionWaitNs += elected - started;
        try {
            return take(worker);
        } finally {
            if (audit) worker.leaderRoleNs += System.nanoTime() - elected;
            synchronized (returns) {
                dispatcherLeading = false;
                returns.notify();
            }
        }
    }

    private void awaitFollower(Worker worker) throws InterruptedException {
        idleFollowers++;
        long parked = audit ? System.nanoTime() : 0L;
        try {
            returns.wait();
        } finally {
            idleFollowers--;
            if (audit) worker.followerWaitNs += System.nanoTime() - parked;
        }
    }

    private int takeBatch(Worker worker) throws IOException, InterruptedException {
        while (!stopping) {
            boolean probeFirst = false;
            synchronized (returns) {
                while (!stopping) {
                    boolean probeDue = postedSinceLead >= POLL_EVERY || System.nanoTime() - nextLeadNs >= 0;
                    if (postedFirst != null && (dispatcherLeading || !probeDue)) {
                        int count = 0;
                        while (postedFirst != null && count < batchLimit)
                            worker.agenda[count++] = takePosted(worker, dispatcherLeading);
                        postedSinceLead += count;
                        worker.batches++;
                        worker.batchItems += count;
                        worker.maxBatch = Math.max(worker.maxBatch, count);
                        return count;
                    }
                    if (!dispatcherLeading) {
                        dispatcherLeading = true;
                        probeFirst = postedFirst != null;
                        postedSinceLead = 0;
                        nextLeadNs = System.nanoTime() + DISPATCH_POLL_NS;
                        break;
                    }
                    awaitFollower(worker);
                }
                if (stopping) return 0;
            }
            publishReadyBatch(worker, probeFirst);
        }
        return 0;
    }

    private void publishReadyBatch(Worker worker, boolean probeFirst) throws IOException {
        long elected = audit ? System.nanoTime() : 0L;
        int size = 0;
        try {
            if (probeFirst) {
                applyReturns(worker);
                expireStalls(worker);
                pollNow(worker);
                dispatches = 0;
            }
            Peer peer = take(worker);
            if (peer != null) {
                worker.agenda[size++] = peer;
                long deadline = System.nanoTime() + BATCH_NS;
                while (size < batchLimit && first != null && dispatches < POLL_EVERY
                        && !stopping && System.nanoTime() - deadline < 0) {
                    peer = claimReady(worker);
                    if (peer != null) worker.agenda[size++] = peer;
                }
            }
        } finally {
            if (audit) worker.leaderRoleNs += System.nanoTime() - elected;
            synchronized (returns) {
                // Release leadership at publication. Any worker can consume these
                // disarmed socket tokens before running I/O outside the monitor.
                for (int i = 0; i < size; i++) {
                    appendPosted(worker.agenda[i], true);
                    worker.agenda[i] = null;
                }
                dispatcherLeading = false;
                if (idleFollowers > 0) returns.notifyAll();
            }
        }
    }

    private boolean canContinueWrite(Peer peer) {
        // The previous claim still owns this socket with interestOps(0).
        // A runnable WRITE without an armed READ or OP_WRITE wait can skip rearm.
        return !peer.closeRequested && !peer.blocked && peer.input == null && peer.output != null;
    }

    private void post(Peer peer, Worker worker) {
        post(peer, worker, false);
    }

    private void post(Peer peer, Worker worker, boolean readiness) {
        boolean wake;
        synchronized (returns) {
            boolean empty = postedLast == null;
            appendPosted(peer, readiness);
            wake = empty && idleFollowers == 0 && waitingInSelect;
            if (idleFollowers != 0) {
                worker.followerSignals++;
                returns.notify();
            }
        }
        if (wake) {
            worker.wakes++;
            selector.wakeup();
        }
    }

    private void appendPosted(Peer peer, boolean readiness) {
        if (peer.posted) throw new IllegalStateException("duplicate dispatcher publication");
        peer.posted = true;
        peer.readyPublication = readiness;
        if (audit) peer.postedSince = System.nanoTime();
        if (postedLast == null) postedFirst = peer;
        else postedLast.returnNext = peer;
        postedLast = peer;
    }

    private Peer takePosted(Worker worker, boolean follower) {
        Peer peer = postedFirst;
        postedFirst = peer.returnNext;
        if (postedFirst == null) postedLast = null;
        peer.returnNext = null;
        peer.posted = false;
        if (postedFirst != null && idleFollowers > 0) returns.notify();
        if (follower) {
            worker.followerJobs++;
            if (waitingInSelect) worker.jobsWhilePolling++;
        } else {
            worker.leaderJobs++;
        }
        if (!peer.disposed) {
            if (!peer.executing) throw new IllegalStateException("continuation lost its socket claim");
            if (peer.readyPublication) worker.readyJobs++;
            else worker.continuationJobs++;
        } else worker.cleanupJobs++;
        if (audit) {
            long wait = System.nanoTime() - peer.postedSince;
            worker.postedWaitNs += wait;
            worker.postedSamples++;
            worker.postedDelay.record(wait);
        }
        return peer;
    }

    private Peer take(Worker worker) throws IOException {
        while (!stopping) {
            applyReturns(worker);
            expireStalls(worker);
            if (acceptReady) {
                acceptReady = false;
                accept();
            }
            if (first != null && dispatches < POLL_EVERY) {
                Peer peer = claimReady(worker);
                if (peer == null) continue;
                return peer;
            }
            if (followerDispatch && first == null) {
                synchronized (returns) {
                    if (postedFirst != null) {
                        if (batchLimit != 0) return null;
                        if (idleFollowers == 0) return takePosted(worker, false);
                    }
                }
            }
            dispatches = 0;
            if (first != null) {
                pollNow(worker);
            } else if (stalls.isEmpty()) {
                waitForSelect(worker, 0);
            } else {
                long delay = stalls.peek().stall - System.nanoTime();
                if (delay > 0) waitForSelect(worker, 1 + (delay - 1) / 1_000_000);
            }
        }
        return null;
    }

    private Peer claimReady(Worker worker) {
        Peer peer = first;
        first = peer.next;
        if (first == null) last = null;
        peer.next = null;
        peer.linked = false;
        if (peer.disposed) return null;
        if (peer.executing) throw new IllegalStateException("duplicate socket claim");
        peer.executing = true;
        peer.generation++;
        updateInterest(peer, 0, worker);
        worker.claims++;
        if (audit) worker.readyDelay.record(System.nanoTime() - peer.readySince);
        dispatches++;
        return peer;
    }

    private void pollNow(Worker worker) throws IOException {
        worker.selects++;
        if (audit) measurePollGap(worker);
        selector.selectNow(collect);
    }

    private void waitForSelect(Worker worker, long delayMs) throws IOException {
        if (wakeOnlyWhenWaiting) {
            synchronized (returns) {
                // The publisher sees the wait marker or leaves a return for the leader to consume.
                if (returnedFirst != null || stopping
                        || (followerDispatch && postedFirst != null && (batchLimit != 0 || idleFollowers == 0))) return;
                if (followerDispatch && postedFirst != null) returns.notify();
                waitingInSelect = true;
            }
        }
        try {
            worker.selects++;
            if (audit) measurePollGap(worker);
            if (delayMs == 0) selector.select(collect);
            else selector.select(collect, delayMs);
        } finally {
            if (wakeOnlyWhenWaiting) {
                synchronized (returns) { waitingInSelect = false; }
            }
        }
    }

    private void measurePollGap(Worker worker) {
        long now = System.nanoTime();
        if (lastPollNs != 0) worker.maxPollGapNs = Math.max(worker.maxPollGapNs, now - lastPollNs);
        lastPollNs = now;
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
        if (audit) peer.readySince = System.nanoTime();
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
                dispose(peer, worker);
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

    private void expireStalls(Worker worker) throws IOException {
        for (Peer peer; (peer = stalls.peek()) != null && System.nanoTime() - peer.stall >= 0;) {
            stalls.remove();
            peer.stall = 0;
            if (!peer.executing) dispose(peer, worker);
        }
    }

    private void clearStall(Peer peer) {
        if (peer.stall == 0) return;
        stalls.remove(peer);
        peer.stall = 0;
    }

    private void dispose(Peer peer, Worker worker) throws IOException {
        if (peer.disposed) return;
        peer.disposed = true;
        clearStall(peer);
        peer.key.cancel();
        peers.remove(peer);
        if (followerDispatch && worker != null && !stopping) {
            peer.cleanupPosted = true;
            post(peer, worker);
        } else closeSocket(peer);
    }

    private void closeSocket(Peer peer) throws IOException {
        try { peer.channel.close(); }
        finally {
            peer.input = peer.output = null;
            try {
                if (peer.endpoint != null) peer.endpoint.release();
            } finally {
                live.decrementAndGet();
            }
        }
    }

    private final class Peer implements LibmanBenchmark.RawPeer {
        final SocketChannel channel;
        final SelectionKey key;
        Peer next, returnNext;
        LibmanBenchmark.Session endpoint;
        ByteBuffer input, output;
        Thread handlerThread;
        long generation, completedGeneration, stall, postedSince, readySince;
        int ready;
        boolean linked, executing, disposed, blocked, draining, closeRequested, posted, cleanupPosted;
        boolean readyPublication;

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
        stop();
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
                try { dispose(peer, null); }
                catch (IOException close) { shutdown.addSuppressed(close); }
            }
            for (Peer peer = postedFirst; peer != null;) {
                Peer next = peer.returnNext;
                // Retired peers have left the registry. Continuation peers were closed above.
                if (peer.posted && peer.disposed && peer.cleanupPosted) {
                    try { closeSocket(peer); }
                    catch (IOException close) { shutdown.addSuppressed(close); }
                }
                peer.returnNext = null;
                peer = next;
            }
            first = last = returnedFirst = returnedLast = null;
            postedFirst = postedLast = null;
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

    private void stop() {
        stopping = true;
        if (followerDispatch) synchronized (returns) { returns.notifyAll(); }
        selector.wakeup();
    }

    long[] postedSnapshot() {
        var totals = new long[5];
        synchronized (returns) {
            for (Worker w : workers) {
                totals[0] += w.followerJobs;
                totals[1] += w.jobsWhilePolling;
                totals[2] += w.continuationJobs;
                totals[3] += w.cleanupJobs;
                totals[4] += w.leaderJobs;
            }
        }
        return totals;
    }

    void printStats() {
        for (Worker w : workers) System.out.printf("WORKER %s %d %d %d %d %d %d %d %d %d %d%n",
                w.thread.getName(), w.selects, w.claims, w.reads, w.writes, w.wakes, w.interests,
                w.overlaps, w.contended, w.resets, w.zeroWrites);
        if (followerDispatch) for (Worker w : workers)
            System.out.printf("DISPATCHER %s %d %d %d %d %d %d %d %d %d%n", w.thread.getName(),
                    w.followerJobs, w.leaderJobs, w.jobsWhilePolling, w.followerSignals, w.continuationJobs,
                    w.cleanupJobs, w.followerWaitNs, w.postedWaitNs, w.postedSamples);
        if (audit) for (Worker w : workers)
            System.out.printf("TIMINGS %s %d %d %d %d %d%n", w.thread.getName(), w.readyDelay.p99(),
                    w.postedDelay.p99(), w.maxPollGapNs, w.electionWaitNs, w.leaderRoleNs);
        if (batchLimit != 0) for (Worker w : workers)
            System.out.printf("BATCH %s %d %d %d %d %d%n", w.thread.getName(),
                    w.batches, w.batchItems, w.maxBatch, w.batchYields, w.readyJobs);
    }

    private static final class DelayHistogram {
        private static final int BITS = 4;
        private final long[] buckets = new long[(Long.SIZE - BITS) << BITS];
        private long count, max;

        void record(long nanos) {
            int shift = Math.max(0, 63 - Long.numberOfLeadingZeros(nanos) - BITS);
            buckets[(shift << BITS) + (int) (nanos >>> shift)]++;
            count++;
            max = Math.max(max, nanos);
        }

        long p99() {
            long rank = (count * 99 + 99) / 100;
            for (int i = 0; i < buckets.length; i++) {
                rank -= buckets[i];
                if (rank <= 0) {
                    int shift = Math.max(0, (i >>> BITS) - 1);
                    long upper = (((long) i - (shift << BITS) + 1) << shift) - 1;
                    return Math.min(upper, max);
                }
            }
            throw new IllegalStateException("invalid audit sample count");
        }
    }
}
