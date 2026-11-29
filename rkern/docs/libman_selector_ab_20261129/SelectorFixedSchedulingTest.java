import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.time.Duration;
import java.util.ArrayList;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import l1j.server.server.model.network.core.transport.selector.CSelectorTransport;
import l1j.server.server.model.network.core.transport.selector.CSelectorTransport.Connection;

/** Exercise mixed ready turns and repeated empty-to-nonempty posts on real sockets. */
public final class SelectorFixedSchedulingTest {
    private static final InetSocketAddress LOOPBACK = new InetSocketAddress("127.0.0.1", 0);
    private static final int WRITERS = 8;
    private static final int TOTAL_PER_WRITER = 512;
    private static final int READ = -1;
    private static final int REPLY = -2;

    public static void main(String[] args) throws Exception {
        checkReadyOrder();
        checkMailboxWakeups();
    }

    private static void checkReadyOrder() throws Exception {
        var driver = new AtomicReference<CSelectorTransport.OwnerDriver>();
        var opened = new ArrayList<Connection>();
        var events = new ArrayList<Integer>();
        var peers = new ArrayList<Socket>();
        var writers = new ArrayList<Writer>();
        var transport = CSelectorTransport.bindHosted(LOOPBACK, config(WRITERS + 1),
                new CSelectorTransport.RawHandler() {
                    @Override public void onOpen(Connection connection) { opened.add(connection); }
                }, owners -> driver.set(owners.getFirst()));
        var owner = driver.get();
        try {
            for (int i = 0; i <= WRITERS; i++) peers.add(connect(transport));
            advanceUntil(owner, () -> opened.size() == peers.size());
            for (int id = 0; id < WRITERS; id++) {
                var writer = new Writer(opened.get(id), id, events);
                writers.add(writer);
                writer.post();
            }
            owner.advance();
            // All writers are active and the reader has no key on the ready list yet.
            check(writers.stream().allMatch(w -> w.sent > 0 && w.sent < TOTAL_PER_WRITER),
                    "test requires outstanding continuations for every writer");
            Socket reader = peers.getLast();
            Connection readConnection = opened.getLast();
            check(readConnection.readRaw(ByteBuffer.allocate(1), bytes -> {
                check(bytes == 1, "read request arrived");
                events.add(READ);
                check(readConnection.writeRaw(ByteBuffer.wrap(new byte[] { 42 }), count -> {
                    check(count == 1, "first response completed");
                    events.add(REPLY);
                }), "first response armed");
            }), "raw read armed");

            reader.getOutputStream().write(41);
            int turn = events.size();
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (!events.contains(REPLY)) {
                Thread.sleep(1);
                turn = events.size();
                owner.advance();
                check(System.nanoTime() - deadline < 0, "read progressed");
                check(writers.stream().allMatch(w -> w.sent < TOTAL_PER_WRITER),
                        "reader made progress before the write backlog drained");
            }
            int read = events.indexOf(READ);
            check(events.get(read + 1) == REPLY && reader.getInputStream().read() == 42,
                    "first write ran in the read turn");
            boolean priority = Boolean.getBoolean("rkern.bench.selectorPrioritizeReads");
            int writesAhead = read - turn;
            check(priority ? writesAhead <= 4 : writesAhead == WRITERS,
                    "unexpected write turns ahead of read: " + writesAhead);
            if (priority) {
                advanceUntil(owner, () -> events.size() > read + 2);
                check(events.get(read + 2) == (events.get(read - 1) + 1) % WRITERS,
                        "the retained write head ran after the promoted read");
            }
            advanceUntil(owner, () -> writers.stream().allMatch(w -> w.sent == TOTAL_PER_WRITER));
            for (int i = 0; i < WRITERS; i++) {
                var received = peers.get(i).getInputStream().readNBytes(TOTAL_PER_WRITER);
                check(received.length == TOTAL_PER_WRITER, "every writer finished");
                for (int j = 0; j < received.length; j++)
                    check(received[j] == (byte) j, "continuation bytes stayed in order");
            }
            owner.closeOnOwner();
            var stats = transport.shutdownSchedulingStats();
            check(stats.readOvertakes() == (priority ? 1 : 0), "exactly one promoted read");
            System.out.printf("PASS fixed ready order writes_ahead=%d read_overtakes=%d first_write_inline=true%n",
                    writesAhead, stats.readOvertakes());
        } finally {
            owner.closeOnOwner();
            for (Socket peer : peers) peer.close();
        }
    }

    private static void checkMailboxWakeups() throws Exception {
        var opened = new ArrayBlockingQueue<Connection>(16);
        var closed = new Semaphore(0);
        try (var transport = CSelectorTransport.bind(LOOPBACK, config(16), new CSelectorTransport.RawHandler() {
            @Override public void onOpen(Connection connection) { opened.add(connection); }
            @Override public void onClosed(Connection connection, CSelectorTransport.CloseReason reason) {
                closed.release();
            }
        }); var keepOpen = connect(transport)) {
            Connection sentinel = opened.poll(5, TimeUnit.SECONDS);
            check(sentinel != null, "accepted sentinel");
            var ran = new Semaphore(0);
            for (int i = 0; i < 256; i++) {
                Thread.sleep(1); // Let the owner return to Selector wait between publications.
                check(sentinel.tryExecute(ignored -> ran.release()), "post admitted to the empty mailbox");
                check(ran.tryAcquire(5, TimeUnit.SECONDS), "empty-to-nonempty post woke the owner");
                if (i % 8 != 0) continue;
                try (var peer = connect(transport)) {
                    Connection closing = opened.poll(5, TimeUnit.SECONDS);
                    check(closing != null && closing != sentinel, "accepted close target");
                    check(sentinel.tryExecute(ignored -> ran.release()), "command admitted alongside close");
                    closing.requestClose((i & 8) == 0);
                    check(closed.tryAcquire(5, TimeUnit.SECONDS), "close woke the owner");
                    check(ran.tryAcquire(5, TimeUnit.SECONDS), "close did not hide pending commands");
                    check(peer.getInputStream().read() == -1, "requested close reached the peer");
                }
            }
            transport.close();
            var stats = transport.shutdownSchedulingStats();
            boolean mailbox = Boolean.getBoolean("rkern.bench.selectorSkipEmptyMailbox");
            check((stats.emptyCommandLocksSkipped() > 0) == mailbox, "command guard activity");
            check((stats.emptyCloseLocksSkipped() > 0) == mailbox, "close guard activity");
            check(transport.shutdownStats().getFirst().remainingCommands() == 0, "mailbox drained");
            System.out.printf("PASS fixed mailbox 256 idle wakes, 32 close races, empty_commands=%d empty_closes=%d%n",
                    stats.emptyCommandLocksSkipped(), stats.emptyCloseLocksSkipped());
        }
    }

    private static CSelectorTransport.Config config(int sockets) {
        return new CSelectorTransport.Config(1, sockets, 32, 16, 1, 1, 1, 3, 1, 0, Duration.ofSeconds(10));
    }

    private static Socket connect(CSelectorTransport transport) throws IOException {
        var peer = new Socket();
        peer.setTcpNoDelay(true);
        peer.setSoTimeout(5000);
        peer.connect(transport.localAddress(), 5000);
        return peer;
    }

    private static void advanceUntil(CSelectorTransport.OwnerDriver owner,
            java.util.function.BooleanSupplier done) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!done.getAsBoolean()) {
            owner.advance();
            check(System.nanoTime() - deadline < 0, "hosted owner progressed");
            if (!done.getAsBoolean()) Thread.sleep(1);
        }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static final class Writer {
        final Connection connection;
        final int id;
        final ArrayList<Integer> events;
        final ByteBuffer data = ByteBuffer.allocate(1);
        int sent;

        Writer(Connection connection, int id, ArrayList<Integer> events) {
            this.connection = connection;
            this.id = id;
            this.events = events;
        }

        void post() {
            data.clear().put((byte) sent).flip();
            check(connection.writeRaw(data, count -> {
                if (count < 0) return;
                check(count == 1, "one-byte continuation");
                events.add(id);
                if (++sent < TOTAL_PER_WRITER) post();
            }), "raw continuation armed");
        }
    }
}
