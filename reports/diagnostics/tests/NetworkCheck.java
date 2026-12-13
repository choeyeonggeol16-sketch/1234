package l1j.server.server.model.network.core.connection;

import java.lang.management.ManagementFactory;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import l1j.server.diagnostics.CNetworkReport;
import l1j.server.diagnostics.CProfile;
import l1j.server.server.model.network.buffer.Disassemble;
import l1j.server.server.model.network.core.transport.selector.CSelectorTransport.Connection;

/** Inert socket shells with no peer, listener, user or connection. Run in a fresh JVM. */
public final class NetworkCheck {
    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    // Test only. The normal constructor requires a live transport owner and peer.
    // No socket is opened. The dispatch test exercises a rejected synthetic frame.
    private static <T> T shell(Class<T> type) throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        var f = allocator.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        return type.cast(allocator.getMethod("allocateInstance", Class.class)
                .invoke(f.get(null), type));
    }

    private static void backlog(CUserSocket a) throws Exception {
        check(CNetworkReport.ReportPacketBufferUsage().contains("시작 전"));
        CUserSocket b = shell(CUserSocket.class);
        CUserSocket drained = shell(CUserSocket.class);
        a._outstandingWireBytes = 2048;
        a._reservedWireBytes = 64;
        b._outstandingWireBytes = 7;
        b._sendReadPaused = true;
        drained._outstandingWireBytes = 99999;
        drained.markServerDrainReported();
        String line = CIOServer.ReportPacketBufferUsage(List.of(a, b, drained), 2);
        check(line.contains("2119 B") && line.contains("2/2") && line.contains("보류 1"));
        check(!line.contains("일부"));
        String large = CIOServer.ReportPacketBufferUsage(Collections.nCopies(5000, b), 5000);
        check(large.contains("일부") && large.contains("/5000"));
        check(a._outstandingWireBytes == 2048 && a._reservedWireBytes == 64);
        a._outstandingWireBytes = a._reservedWireBytes = 0;
        System.out.println("PASS pending reservations, paused reads, drained exclusion and partial report");
    }

    private static void field(Class<?> owner, Object instance, String key, Object value) throws Exception {
        var f = owner.getDeclaredField(key);
        f.setAccessible(true);
        f.set(instance, value);
    }

    private static void boundedRows(CIOBufferPool pool) throws Exception {
        CIOServer listener = shell(CIOServer.class);
        Set<CUserSocket> retained = ConcurrentHashMap.newKeySet();
        field(CIOServer.class, listener, "retained", retained);
        field(CIOServer.class, listener, "pool", pool);
        var peer = shell(Connection.class);
        var ip = InetAddress.getByAddress(new byte[] {127, 0, 0, 1});
        field(Connection.class, peer, "remoteAddress", new InetSocketAddress(ip, 12345));
        CUserSocket drained = shell(CUserSocket.class);
        drained.markServerDrainReported();
        retained.add(drained);
        check(listener.ReportSocket(10).length == 0);
        for (int i = 0; i < 520; i++) {
            CUserSocket socket = shell(CUserSocket.class);
            field(CIOSocket.class, socket, "peer", peer);
            socket._outstandingWireBytes = 2048;
            socket._reservedWireBytes = 3;
            retained.add(socket);
        }
        check(listener.ReportSocket(-1).length == 0 && listener.ReportSocket(10).length == 10);
        var rows = listener.ReportSocket(Integer.MAX_VALUE);
        check(rows.length == 513);
        for (long[] row : rows) check(row.length == 12 && row[8] == 2051);
        String line = listener.ReportBufferPool();
        check(line.contains("send slots=1") && !line.contains("accounts=") && !line.contains("owners="));
        System.out.println("PASS bounded socket rows, approximate bytes and pool report without owner access");
    }

    private static void batch(CIOBufferEx lease, int frames, boolean actions) {
        lease._wireLength = frames * 8;
        lease._frameCount = frames;
        lease._packedFrames = true;
        lease._actionOnly = actions;
        lease.writer().position(lease._wireLength);
        ByteBuffer wire = lease.buffer();
        for (int n = 0; n < frames; n++) {
            wire.putShort(n * 8, (short) 8);
            wire.put(n * 8 + 2, (byte) (actions ? 204 : 251 - n));
        }
    }

    private static final class Work {
        final CUserSocket socket;
        final CIOBufferEx lease;
        final Disassemble decoded = new Disassemble();
        final ByteBuffer input = ByteBuffer.allocate(6);

        Work(CUserSocket socket, CIOBufferEx lease) {
            this.socket = socket;
            this.lease = lease;
            input.put(0, (byte) 228);
            batch(lease, 2, false);
        }

        int step() {
            decoded.reset(input, 0, input.capacity());
            if (socket.dispatchPlaintext(decoded)) throw new AssertionError();
            if (!socket.preparePackedEncryption(lease)) throw new AssertionError();
            return decoded.remaining();
        }
    }

    private static void profile(Work w) {
        check(CProfile.StartProfile());
        check(w.step() == 5);
        String report = CProfile.StopProfile();
        check(report.contains("opcode 228") && report.contains("1프레임   12 B"));
        check(report.contains("opcode 251") && report.contains("1프레임   8 B"));
        check(w.lease.buffer().get(2) == (byte)251 && w.lease.buffer().get(10) == (byte)250);
        check(w.step() == 5 && CProfile.ReportProfile().equals(report));
        batch(w.lease, 8, true);
        check(CProfile.StartProfile());
        check(w.socket.preparePackedEncryption(w.lease));
        report = CProfile.StopProfile();
        check(report.contains("opcode 204") && report.contains("8프레임   64 B"));
        check(!report.contains("opcode 251") && !report.contains("opcode 228"));
        check(CProfile.ResetProfile());
        batch(w.lease, 2, false);
        w.lease.buffer().putShort(0, (short) 0);
        check(!w.socket.preparePackedEncryption(w.lease));
        batch(w.lease, 2, false);
        System.out.println("PASS incoming and outgoing opcodes, framed bytes, packed actions, reset and malformed pack");
    }

    private static volatile long sink;
    private static void measure(String phase, Work w) {
        var meter = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        if (!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        int runs = 100000;
        long[] bytes = new long[7], nanos = new long[7];
        for (int pass = -5; pass < nanos.length; pass++) {
            long sum = 0;
            long start = meter.getCurrentThreadCpuTime();
            long initial = meter.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < runs; i++) sum += w.step();
            long allocated = meter.getCurrentThreadAllocatedBytes() - initial;
            long duration = meter.getCurrentThreadCpuTime() - start;
            check(sum == runs * 5L);
            sink = sum;
            if (pass >= 0) {
                nanos[pass] = duration;
                bytes[pass] = allocated;
            }
        }
        Arrays.sort(bytes);
        Arrays.sort(nanos);
        System.out.printf("OBSERVATION network %s steps=%d cpuNsPerStep=%d allocatedBytesPerBlock=%d%n",
                phase, runs, nanos[3] / runs, bytes[3]);
    }

    public static void main(String[] args) throws Exception {
        CUserSocket socket = shell(CUserSocket.class);
        CIOBufferPool pool = new CIOBufferPool(1, 1, 1, 1);
        CIOBufferEx lease = pool.acquireSend(128);
        try {
            Work w = new Work(socket, lease);
            if (args.length > 0 && args[0].equals("baseline")) {
                measure("baseline", w);
                return;
            }
            backlog(socket);
            boundedRows(pool);
            profile(w);
            if (args.length > 0 && args[0].equals("measure")) {
                measure("inactive", w);
                check(CProfile.StartProfile());
                try { measure("capture", w); } finally { CProfile.StopProfile(); }
                measure("stopped", w);
            }
        } finally {
            pool.release(lease);
            check(pool.usedSendSlots() == 0);
        }
    }
}
