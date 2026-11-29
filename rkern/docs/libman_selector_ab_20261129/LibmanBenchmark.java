import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.channels.Selector;
import java.time.Duration;
import java.util.ArrayDeque;
import java.util.concurrent.atomic.LongAdder;

import l1j.server.server.Opcodes;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.buffer.Disassemble;
import l1j.server.server.model.network.codec.SocketSecureKey;
import l1j.server.server.model.network.core.transport.selector.CSelectorTransport;

/** One bounded encrypted test endpoint shared by the existing transport and the Libman experiment. */
public final class LibmanBenchmark {
    static final InetSocketAddress LOOPBACK = new InetSocketAddress("127.0.0.1", 0);
    static final int REQUEST = Opcodes.C_ALIVE & 255;
    static final int RESPONSE = 0x45;
    static final int REQUEST_BYTES = 11;
    private static final int CONNECTION_SLACK = 16;

    interface RawPeer {
        boolean read(ByteBuffer target);
        boolean write(ByteBuffer source);
    }

    interface Server extends AutoCloseable {
        int port() throws IOException;
        int sockets();
        @Override void close() throws IOException;
        default void stats() {}
        default long[] postedSnapshot() { return new long[5]; }
    }

    private record Buffers(ByteBuffer receive, ByteBuffer send) {}

    static final class Fixture {
        private final ArrayDeque<Buffers> free = new ArrayDeque<>();
        private final int capacity, sendSize, payload;
        private int allocated, leased;
        final LongAdder callbacks = new LongAdder();
        final LongAdder reads = new LongAdder();
        final LongAdder writes = new LongAdder();

        Fixture(int clients, int payload, int window) {
            if (clients < 1 || payload < 5 || payload > 65533 || window < 1 || window > 32)
                throw new IllegalArgumentException("invalid benchmark capacities");
            capacity = clients + CONNECTION_SLACK;
            this.payload = payload;
            sendSize = Math.max(Opcodes.S_KEYBYTES.length + 2, (payload + 2) * window);
        }

        synchronized Session newSession(RawPeer peer) {
            Buffers buffers = free.pollFirst();
            if (buffers == null) {
                if (allocated == capacity) throw new IllegalStateException("buffer capacity exceeded");
                buffers = new Buffers(direct(1024), direct(sendSize));
                allocated++;
            }
            leased++;
            return new Session(this, peer, buffers);
        }

        private static ByteBuffer direct(int bytes) {
            return ByteBuffer.allocateDirect(bytes).order(ByteOrder.LITTLE_ENDIAN);
        }

        synchronized void release(Buffers buffers) {
            buffers.receive.clear();
            buffers.send.clear();
            free.addLast(buffers);
            if (--leased < 0 || free.size() + leased != allocated)
                throw new IllegalStateException("invalid lease return");
        }

        synchronized int leases() { return leased; }

        synchronized long directBytes() { return (long) allocated * (1024 + sendSize); }
    }

    static final class Session implements CSelectorTransport.RawEndpoint {
        private final Fixture fixture;
        private final RawPeer peer;
        private final Buffers buffers;
        private final ByteBuffer in, out;
        private final SocketSecureKey cipher = new SocketSecureKey();
        private final Disassemble decoded = new Disassemble();
        private final Assemble writer = new Assemble();
        private final byte[] response;
        private int sequence;
        private boolean released;

        Session(Fixture fixture, RawPeer peer, Buffers buffers) {
            this.fixture = fixture;
            this.peer = peer;
            this.buffers = buffers;
            in = buffers.receive;
            out = buffers.send;
            response = new byte[fixture.payload];
            cipher.initKey(Opcodes.getSeed());
        }

        void open() {
            out.putShort((short) (2 + Opcodes.S_KEYBYTES.length)).put(Opcodes.S_KEYBYTES).flip();
            peer.write(out);
        }

        @Override public void onRawRead(int bytes) {
            if (bytes <= 0) return;
            fixture.reads.increment();
            pump();
        }

        @Override public void onRawWrite(long bytes, boolean gather) {
            if (bytes < 0) return;
            fixture.writes.increment();
            if (out.hasRemaining()) peer.write(out);
            else pump();
        }

        @Override public void onRawDeadline() {}

        private void pump() {
            in.flip();
            out.clear();
            int frame = fixture.payload + 2;
            int replied = 0;
            while (in.remaining() >= 2 && out.remaining() >= frame) {
                int start = in.position();
                if (in.getShort(start) != REQUEST_BYTES) throw new AssertionError("test request frame size");
                if (in.remaining() < REQUEST_BYTES) break;
                decoded.resetTrusted(in, start + 2, REQUEST_BYTES - 2);
                cipher.decrypt(decoded, 0, REQUEST_BYTES - 2);
                int kind = decoded.readUnsignedByte();
                int request = decoded.readInt();
                decoded.clear();
                if (kind != REQUEST || request != sequence++) throw new AssertionError("test request order or cipher");
                in.position(start + REQUEST_BYTES);
                encodeReply(request, frame);
                replied++;
            }
            in.compact();
            fixture.callbacks.add(replied);
            if (out.position() == 0) peer.read(in);
            else {
                out.flip();
                peer.write(out);
            }
        }

        private void encodeReply(int sequence, int frame) {
            int start = out.position();
            body(response, RESPONSE, sequence);
            writer.armExternal(out, start, frame);
            writer.beginDirect();
            try {
                writer.writeShort(frame);
                writer.writeBytes(response);
                cipher.encrypt(writer, 2, response.length);
            } finally {
                writer.releaseResources();
            }
            out.limit(out.capacity()).position(start + frame);
        }

        void release() {
            if (released) throw new IllegalStateException("duplicate buffer release");
            released = true;
            fixture.release(buffers);
        }
    }

    static void body(byte[] bytes, int opcode, int sequence) {
        bytes[0] = (byte) opcode;
        for (int i = 0; i < 4; i++) bytes[1 + i] = (byte) (sequence >>> (8 * i));
        java.util.Arrays.fill(bytes, 5, bytes.length, (byte) sequence);
    }

    static Server open(String variant, int owners, int sendBuffer, Fixture fixture) throws IOException {
        int batch = switch (variant) {
            case "leader-follower-batch-1" -> 1;
            case "leader-follower-batch-4" -> 4;
            case "leader-follower-batch-8" -> 8;
            case "leader-follower-batch-16" -> 16;
            default -> 0;
        };
        if (variant.equals("leader-follower") || variant.equals("leader-follower-wake-on-wait")
                || variant.equals("leader-follower-dispatch") || batch != 0) {
            LibmanSelector transport = new LibmanSelector(LOOPBACK, fixture.capacity, owners, sendBuffer, fixture,
                    !variant.equals("leader-follower"), variant.equals("leader-follower-dispatch") || batch != 0, batch);
            return new Server() {
                public int port() throws IOException { return transport.port(); }
                public int sockets() { return transport.sockets(); }
                public void close() throws IOException { transport.close(); }
                public void stats() { transport.printStats(); }
                public long[] postedSnapshot() { return transport.postedSnapshot(); }
            };
        }
        if (!variant.equals("fixed") && !variant.equals("fixed-read-priority")
                && !variant.equals("fixed-empty-mailbox") && !variant.equals("fixed-both"))
            throw new IllegalArgumentException(variant);
        var config = new CSelectorTransport.Config(owners, Math.ceilDiv(fixture.capacity, owners),
                Math.min(fixture.capacity, 1024), Math.max(64, fixture.capacity), 1, 1, 1, 3, 1,
                sendBuffer, Duration.ofSeconds(30));
        var transport = CSelectorTransport.bind(LOOPBACK, config, new CSelectorTransport.RawHandler() {
            @Override public void onOpen(CSelectorTransport.Connection connection) {
                var session = fixture.newSession(new RawPeer() {
                    public boolean read(ByteBuffer in) { return connection.readRaw(in); }
                    public boolean write(ByteBuffer out) { return connection.writeRaw(out); }
                });
                connection.attachRawEndpoint(session);
                session.open();
            }

            @Override public void onClosed(CSelectorTransport.Connection connection, CSelectorTransport.CloseReason reason) {
                if (connection.rawEndpoint() instanceof Session session) session.release();
            }
        });
        return new Server() {
            public int port() { return transport.localAddress().getPort(); }
            public int sockets() { return transport.ownerDiagnostics().stream().mapToInt(d -> d.admitted()).sum(); }
            public void close() throws IOException {
                transport.close();
                if (transport.shutdownStats().stream().anyMatch(s -> s.remainingCommands() != 0 || s.remainingConnections() != 0))
                    throw new IOException("fixed Selector retained shutdown work");
            }
            public void stats() {
                if (!Boolean.getBoolean("rkern.bench.selectorSchedulingAudit")) return;
                var counts = transport.shutdownSchedulingStats();
                System.out.printf("FIXED_SCHEDULING %d %d %d%n", counts.readOvertakes(),
                        counts.emptyCommandLocksSkipped(), counts.emptyCloseLocksSkipped());
            }
        };
    }

    public static void main(String[] args) throws Exception {
        String variant = args[0];
        int clients = Integer.parseInt(args[1]), owners = Integer.parseInt(args[2]);
        int payload = Integer.parseInt(args[3]), window = Integer.parseInt(args[4]);
        try (Selector provider = Selector.open()) {
            System.err.println("SELECTOR_PROVIDER " + provider.getClass().getName());
        }
        var fixture = new Fixture(clients, payload, window);
        int sendBuffer = args.length > 5 ? Integer.parseInt(args[5]) : 0;
        Server server = open(variant, owners, sendBuffer, fixture);
        try (server) {
            var cpu = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            var memory = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            if (memory.isThreadAllocatedMemorySupported() && !memory.isThreadAllocatedMemoryEnabled())
                memory.setThreadAllocatedMemoryEnabled(true);
            var input = new BufferedReader(new InputStreamReader(System.in));
            System.out.println("READY " + server.port());
            for (String command; (command = input.readLine()) != null; ) {
                if (command.equals("STOP")) break;
                switch (command) {
                    case "POOL" -> System.out.printf("POOL %d %d %d %d%n", server.sockets(), fixture.leases(),
                            fixture.directBytes(), ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
                    case "SAMPLE" -> {
                        long cpuTime = cpu.getProcessCpuTime();
                        long allocation = memory.getTotalThreadAllocatedBytes();
                        long[] posted = server.postedSnapshot();
                        System.out.printf("SAMPLE %d %d %d %d %d %d %d %d %d %d%n", cpuTime, allocation,
                                fixture.callbacks.sum(), fixture.reads.sum(), fixture.writes.sum(),
                                posted[0], posted[1], posted[2], posted[3], posted[4]);
                    }
                    default -> throw new IllegalArgumentException(command);
                }
            }
        }
        if (server.sockets() != 0 || fixture.leases() != 0)
            throw new AssertionError("lingering sockets or leases");
        System.out.println("DRAINED 0 0");
        server.stats();
    }
}
