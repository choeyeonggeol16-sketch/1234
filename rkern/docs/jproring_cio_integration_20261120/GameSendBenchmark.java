import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.InputStreamReader;
import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Method;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.channels.Selector;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import l1j.server.Config;
import l1j.server.Server;
import l1j.server.server.Opcodes;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.packet.CBytesPacket;
import l1j.server.server.model.network.packet.UserPacketCallbackMap;
import l1j.server.server.model.network.packet.IPacketWriter;
import l1j.server.server.model.network.safe.CPacketFilter;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.window.PlaySupportWindow;

/** Lockstep benchmark client and actual DLL-free game listener in separate JVMs. */
public final class GameSendBenchmark {
    private static final int REQUEST = Opcodes.C_ALIVE & 255;
    private static final int RESPONSE = 0x45;

    public static void main(String[] args) throws Exception {
        if (args[0].equals("server")) serve(Integer.parseInt(args[1]), Integer.parseInt(args[2]),
                Integer.parseInt(args[3]), args[4]);
        else if (args[0].equals("client-rate")) driveRate(Integer.parseInt(args[1]), Integer.parseInt(args[2]),
                Integer.parseInt(args[3]), Integer.parseInt(args[4]), Integer.parseInt(args[5]),
                Integer.parseInt(args[6]), Integer.parseInt(args[7]), Integer.parseInt(args[8]), Integer.parseInt(args[9]));
        else drive(Integer.parseInt(args[1]), Integer.parseInt(args[2]), Integer.parseInt(args[3]),
                Integer.parseInt(args[4]), Integer.parseInt(args[5]), Integer.parseInt(args[6]),
                Integer.parseInt(args[7]), Integer.parseInt(args[8]));
    }

    private static int port() throws Exception {
        try (var socket = new ServerSocket()) {
            socket.bind(new InetSocketAddress("127.0.0.1", 0));
            return socket.getLocalPort();
        }
    }

    private static void serve(int clients, int owners, int payload, String packetKind) throws Exception {
        PrintStream protocol = System.out;
        System.setOut(System.err);
        Files.createDirectory(Path.of("config"));
        int connectionCapacity = clients + Integer.getInteger("rkern.bench.connectionHeadroom", 2);
        Files.writeString(Path.of("config/Network.ini"), "DisruptorShardCount=" + owners
                + "\nNetworkClientPermission=" + connectionCapacity
                + "\nMaxPacketsPerCompletion=32\nPacketLimitPerSec=1000000\nDropPackets=false\nUsePreLoginTimeout=false\n");
        Config.MAX_ONLINE_USERS = (short) connectionCapacity;
        Config.GAME_SERVER_PORT = port();
        int pssPort = port();
        while (pssPort == Config.GAME_SERVER_PORT) pssPort = port();
        System.setProperty("pss.uiBridge.port", Integer.toString(pssPort));
        CPacketFilter.getInstance().load();
        var sessions = ConcurrentHashMap.<CUserSocket>newKeySet();
        var rejected = new AtomicInteger();
        var locals = ThreadLocal.withInitial(() -> new Reply(payload));
        boolean externalSend = packetKind.equals("external-send");
        var sender = externalSend ? Executors.newSingleThreadExecutor() : null;
        int ingressBatch = Integer.getInteger("rkern.bench.packetIngressBatch", 0);
        var ingressProducer = ingressBatch == 0 ? null : Executors.newSingleThreadScheduledExecutor();
        var ingressAccepted = new LongAdder();
        var ingressRefused = new LongAdder();
        var ingressRan = new LongAdder();
        var ingressCanceled = new LongAdder();
        var ingressTask = new CIOThreadCallback.PacketTask() {
            @Override public void run() { ingressRan.increment(); }
            @Override public void cancel() { ingressCanceled.increment(); }
        };
        var old = UserPacketCallbackMap.gPacketTableFromClient[REQUEST];
        UserPacketCallbackMap.gPacketTableFromClient[REQUEST] = (request, client) -> {
            CUserSocket socket = client;
            if (socket.affinityShard() != CIOThreadCallback.currentShardIndex()) throw new AssertionError("shard");
            int sequence = request.readInt();
            if (sequence == 0) sessions.add(socket);
            if (externalSend) {
                sender.execute(() -> {
                    Reply packet = locals.get();
                    body(packet.body, RESPONSE, sequence);
                    if (!socket.tryWritePacket(client, packet)) rejected.incrementAndGet();
                });
                return true;
            }
            Reply packet = locals.get();
            body(packet.body, RESPONSE, sequence);
            boolean bytes = packetKind.equals("bytes") || (packetKind.equals("mixed") && (sequence & 1) == 0);
            boolean admitted = packetKind.equals("cached") && (sequence & 1) == 0
                    ? Proto.sendRaw(client, packet.body)
                    : socket.tryWritePacket(client, bytes ? new CBytesPacket(packet.body) : packet);
            if (!admitted) {
                rejected.incrementAndGet();
                return false;
            }
            return true;
        };
        try {
            if (!Server.startLoginServer()) throw new AssertionError("listener failed");
            try (Selector selector = Selector.open()) {
                System.err.println("SELECTOR_PROVIDER " + selector.getClass().getName());
            }
            if (ingressProducer != null) {
                var callback = CIOThreadCallback.getInstance();
                ingressProducer.scheduleAtFixedRate(() -> {
                    for (int shard = 0; shard < owners; shard++) {
                        for (int i = 0; i < ingressBatch; i++) {
                            if (callback.enqueuePacketImmediate(shard, ingressTask)) ingressAccepted.increment();
                            else ingressRefused.increment();
                        }
                    }
                }, 0, 1, TimeUnit.MILLISECONDS);
            }
            protocol.println("READY " + Config.GAME_SERVER_PORT);
            var cpu = (com.sun.management.OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();
            var threads = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
            if (threads.isThreadAllocatedMemorySupported() && !threads.isThreadAllocatedMemoryEnabled())
                threads.setThreadAllocatedMemoryEnabled(true);
            var input = new BufferedReader(new InputStreamReader(System.in));
            Method commits = optionalMethod(CUserSocket.class, "javaDirectPacketCommits");
            Method appends = optionalMethod(CUserSocket.class, "javaDirectByteAppends");
            Method poolSnapshot = optionalMethod(Server.class, "networkPoolSnapshot");
            Method writeSnapshot = optionalMethod(Server.class, "networkWriteSnapshot");
            Method packingSnapshot = optionalMethod(CUserSocket.class, "sendPackingSnapshot");
            Method completionCounts = optionalMethod(
                    "l1j.server.server.model.network.core.connection.CExecutionSerializerFast", "writeCompletionSnapshot");
            Method ingressCounts = optionalMethod(CIOThreadCallback.class, "packetIngressSnapshot");
            for (String command; (command = input.readLine()) != null; ) {
                if (command.equals("STOP")) break;
                if (command.equals("DIAG")) {
                    protocol.println("DIAG " + Server.networkPoolReport());
                    continue;
                }
                if (command.equals("COUNTS")) {
                    protocol.print("COUNTS");
                    for (long value : (long[]) completionCounts.invoke(null)) protocol.print(" " + value);
                    for (long value : (long[]) ingressCounts.invoke(null)) protocol.print(" " + value);
                    protocol.printf(" %d %d %d%n", ingressAccepted.sum(), ingressRefused.sum(), ingressRan.sum());
                    continue;
                }
                if (command.equals("POOL")) {
                    long used = 0, allocated = 0, capacity = 0, borrows = 0, returns = 0;
                    for (long[] bucket : (long[][]) poolSnapshot.invoke(null)) {
                        used += bucket[2];
                        if (bucket.length >= 7) {
                            borrows += bucket[3];
                            returns += bucket[4];
                            allocated += bucket[5];
                        } else {
                            // -1 means cumulative observations are unavailable, not zero.
                            borrows = returns = -1;
                            allocated += bucket[3];
                        }
                        capacity += bucket[0] * bucket[1];
                    }
                    protocol.printf("POOL %d %d %d %d %d %d %d%n", Server.networkAccountRegistryDiagnostics()[0],
                            used, allocated, capacity, borrows, returns,
                            ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed());
                    continue;
                }
                if (!command.equals("SAMPLE")) throw new IllegalArgumentException(command);
                long[] writes = writeSnapshot == null ? new long[3] : (long[]) writeSnapshot.invoke(null);
                long[] packing = new long[4];
                if (packingSnapshot != null && Boolean.getBoolean("rkern.network.measureWrites")) {
                    for (CUserSocket socket : sessions) {
                        long[] values = (long[]) packingSnapshot.invoke(socket);
                        for (int i = 0; i < packing.length; i++) packing[i] += values[i];
                    }
                }
                protocol.printf(Locale.ROOT, "SAMPLE %d %d %d %d %d %d %d %d %d %d %d %d%n", cpu.getProcessCpuTime(),
                        threads.getTotalThreadAllocatedBytes(), sumCounter(sessions, commits),
                        sumCounter(sessions, appends), rejected.get(), writes[0], writes[1], writes[2],
                        packing[0], packing[1], packing[2], packing[3]);
            }
            if (ingressProducer != null) {
                ingressProducer.shutdownNow();
                if (!ingressProducer.awaitTermination(5, TimeUnit.SECONDS)) throw new AssertionError("ingress producer stop");
            }
            if (rejected.get() != 0) throw new AssertionError("SEND rejected: " + rejected.get());
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            while (System.nanoTime() < deadline && !poolDrained(poolSnapshot)) Thread.sleep(5);
            String pool = Server.networkPoolReport();
            if (!poolDrained(poolSnapshot)) throw new AssertionError(pool);
            protocol.println("DRAINED " + pool);
            sessions.clear();
        } finally {
            if (sender != null) sender.shutdownNow();
            if (ingressProducer != null) ingressProducer.shutdownNow();
            try { Server.stopLoginServer(); }
            finally {
                UserPacketCallbackMap.gPacketTableFromClient[REQUEST] = old;
                PlaySupportWindow.stopIndependent();
                CIOThreadCallback scheduler = CIOThreadCallback.getInstance();
                scheduler.shutdown();
                if (!scheduler.awaitTermination(5, TimeUnit.SECONDS)) throw new AssertionError("CIO shutdown");
                if (ingressAccepted.sum() != ingressRan.sum() + ingressCanceled.sum())
                    throw new AssertionError("unaccounted ingress tasks");
                stopFixtureWorkers();
            }
        }
    }

    private static boolean poolDrained(Method snapshot) throws ReflectiveOperationException {
        if (Server.networkAccountRegistryDiagnostics()[0] != 0) return false;
        if (snapshot == null) return Server.networkPoolReport().contains("receive slots=0 send slots=0");
        return Arrays.stream((long[][]) snapshot.invoke(null)).allMatch(bucket -> bucket[2] == 0 && (bucket.length < 7 || bucket[3] == bucket[4]));
    }

    private static Method optionalMethod(Class<?> owner, String name) {
        try { return owner.getMethod(name); }
        catch (NoSuchMethodException unavailable) { return null; }
    }

    private static Method optionalMethod(String className, String name) {
        try { return optionalMethod(Class.forName(className), name); }
        catch (ClassNotFoundException unavailable) { return null; }
    }

    private static void stopFixtureWorkers() throws ReflectiveOperationException {
        if (!drainOwnedWork("l1j.server.server.model.network.core.session.CSessionLifecycle")) {
            var poolType = Class.forName("l1j.server.server.ThreadPool");
            poolType.getMethod("shutdown").invoke(poolType.getMethod("getInstance").invoke(null));
        }
        drainOwnedWork("l1j.server.server.model.world.CWorldWork");
    }

    private static boolean drainOwnedWork(String className) throws ReflectiveOperationException {
        Class<?> owner;
        try { owner = Class.forName(className); }
        catch (ClassNotFoundException unavailable) { return false; }
        owner.getMethod("stopAccepting").invoke(null);
        boolean drained = (boolean) owner.getMethod("awaitDrained", long.class, TimeUnit.class)
                .invoke(null, 5L, TimeUnit.SECONDS);
        if (!drained) throw new AssertionError(className + " did not drain");
        return true;
    }

    private static long sumCounter(Iterable<CUserSocket> sessions, Method counter) throws Exception {
        if (counter == null) return 0;
        long result = 0;
        for (CUserSocket socket : sessions) result += (Long) counter.invoke(socket);
        return result;
    }

    private static void drive(int port, int clients, int window, int payload, int warmupMillis, int measureMillis,
            int activeClients, int paceMillis)
            throws Exception {
        final boolean holdConnections = Boolean.getBoolean("rkern.bench.holdConnections");
        final int slowPeerMillis = Integer.getInteger("rkern.bench.slowPeerMillis", 0);
        var ready = new CountDownLatch(clients);
        var go = new CountDownLatch(1);
        var finished = new CountDownLatch(1);
        var opening = new Semaphore(Math.min(64, clients));
        var begin = new AtomicLong();
        long measure = TimeUnit.MILLISECONDS.toNanos(measureMillis);
        try (var executor = clients <= 256 ? Executors.newFixedThreadPool(clients)
                                          : Executors.newVirtualThreadPerTaskExecutor()) {
            var samples = new ArrayList<Future<long[]>>();
            for (int connection = 0; connection < clients; connection++) {
                boolean active = connection < activeClients;
                boolean slow = slowPeerMillis > 0 && connection % 64 == 0;
                samples.add(executor.submit(() -> {
                    try (var socket = new Socket()) {
                        DataInputStream in;
                        opening.acquire();
                        try {
                            if (slow) socket.setReceiveBufferSize(8192);
                            socket.setTcpNoDelay(true);
                            socket.setSoTimeout(clients > 256 ? 15000 : 5000);
                            socket.connect(new InetSocketAddress("127.0.0.1", port), 5000);
                            in = new DataInputStream(socket.getInputStream());
                            if (!Arrays.equals(read(in), Opcodes.S_KEYBYTES)) throw new AssertionError("initial key");
                        } finally { opening.release(); }
                        ready.countDown();
                        if (!active) {
                            finished.await();
                            return new long[0];
                        }
                        var out = socket.getOutputStream();
                        var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
                        var request = new byte[5];
                        var expected = new byte[payload];
                        var batch = new byte[window * 11]; // 2 byte framing + 4 byte cipher prefix + 5 byte request
                        go.await();
                        long from = begin.get(), to = from + measure;
                        long[] measured = new long[512];
                        int count = 0, sequence = 0;
                        while (System.nanoTime() < to) {
                            for (int i = 0; i < window; i++) {
                                body(request, REQUEST, sequence + i);
                                byte[] encoded = codec.toServer(request);
                                int offset = i * 11;
                                batch[offset] = 11;
                                System.arraycopy(encoded, 0, batch, offset + 2, encoded.length);
                            }
                            long sent = System.nanoTime();
                            out.write(batch);
                            if (slow) Thread.sleep(slowPeerMillis);
                            for (int i = 0; i < window; i++) {
                                body(expected, RESPONSE, sequence++);
                                if (!Arrays.equals(read(in), codec.fromServer(expected))) throw new AssertionError("wire mismatch");
                                long received = System.nanoTime();
                                if (sent >= from && received <= to) {
                                    if (count == measured.length) measured = Arrays.copyOf(measured, count * 2);
                                    measured[count++] = received - sent;
                                }
                            }
                            if (paceMillis != 0) Thread.sleep(paceMillis);
                        }
                        // Teardown starts after the controller samples the server at the measurement boundary.
                        if (holdConnections) finished.await();
                        return Arrays.copyOf(measured, count);
                    }
                }));
            }
            try {
                if (!ready.await(clients > 256 ? 35 : 6, TimeUnit.SECONDS)) {
                    for (var sample : samples) if (sample.isDone()) sample.get();
                    throw new AssertionError("client connect timeout, missing initial keys=" + ready.getCount());
                }
                System.out.println("READY");
                if (System.in.read() != '\n') throw new AssertionError("expected start");
                begin.set(System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(warmupMillis));
                go.countDown();
                waitUntil(begin.get());
                System.out.println("MEASURE");
                waitUntil(begin.get() + measure);
                System.out.println("END");
                if (holdConnections && System.in.read() != '\n')
                    throw new AssertionError("expected measurement acknowledgement");
                finished.countDown();
                var all = new ArrayList<long[]>();
                int count = 0;
                for (var sample : samples) {
                    long[] result = sample.get(8, TimeUnit.SECONDS);
                    count += result.length;
                    all.add(result);
                }
                if (count == 0) throw new AssertionError("no samples");
                long[] sorted = new long[count];
                int offset = 0;
                for (long[] result : all) {
                    System.arraycopy(result, 0, sorted, offset, result.length);
                    offset += result.length;
                }
                Arrays.sort(sorted);
                System.out.printf(Locale.ROOT, "RESULT %d %.2f %.3f %.3f %.3f %.3f%n", count, count * 1e9 / measure,
                        percentile(sorted, 500), percentile(sorted, 950), percentile(sorted, 990), percentile(sorted, 999));
            } finally {
                go.countDown();
                finished.countDown();
                executor.shutdownNow();
            }
        }
    }

    private static void driveRate(int port, int clients, int window, int payload, int warmupMs,
            int measureMs, int active, int rate, int burst) throws Exception {
        final int drainMs = 2_000;
        if (clients <= 0 || active <= 0 || active > clients || window < 1 || window > 512
                || payload < 5 || payload > 65533 || rate <= 0 || rate > 1_000_000
                || warmupMs < 0 || measureMs <= 0 || (long) warmupMs + measureMs > 300_000) throw new IllegalArgumentException("invalid rate test settings");
        if (burst < 1 || burst > window || rate % burst != 0) throw new IllegalArgumentException("fixed burst");
        final int slotsPerSecond = rate / burst;
        final long firstMeasured = ((long) warmupMs * slotsPerSecond + 999) / 1000;
        final long totalSlots = ((long) (warmupMs + measureMs) * slotsPerSecond + 999) / 1000;
        final long offered = (totalSlots - firstMeasured) * burst;
        if (offered == 0) throw new IllegalArgumentException("no scheduled measurement requests");
        var ready = new CountDownLatch(clients);
        var go = new CountDownLatch(1);
        var releaseSockets = new CountDownLatch(1);
        var input = new BufferedReader(new InputStreamReader(System.in));
        var opening = new Semaphore(Math.min(64, clients));
        var startAt = new AtomicLong();
        long warmupNs = TimeUnit.MILLISECONDS.toNanos(warmupMs);
        long measureNs = TimeUnit.MILLISECONDS.toNanos(measureMs);
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var jobs = new ArrayList<Future<RateSamples>>(clients);
            for (int index = 0; index < clients; index++) {
                final int lane = index;
                jobs.add(executor.submit(() -> {
                    try (var socket = new Socket()) {
                        final DataInputStream in;
                        opening.acquire();
                        try {
                            socket.setTcpNoDelay(true);
                            socket.setSoTimeout(15_000);
                            socket.connect(new InetSocketAddress("127.0.0.1", port), 5_000);
                            in = new DataInputStream(socket.getInputStream());
                            if (!Arrays.equals(read(in), Opcodes.S_KEYBYTES)) throw new AssertionError("initial key");
                        } finally { opening.release(); }
                        ready.countDown();
                        if (lane >= active) {
                            releaseSockets.await();
                            return null;
                        }
                        go.await();
                        long start = startAt.get();
                        long end = start + warmupNs + measureNs;
                        var samples = driveRatePeer(socket, in, window, payload, lane, active, slotsPerSecond, burst, start,
                                firstMeasured, totalSlots, end, end + TimeUnit.MILLISECONDS.toNanos(drainMs));
                        releaseSockets.await();
                        return samples;
                    }
                }));
            }
            try {
                if (!ready.await(35, TimeUnit.SECONDS)) {
                    for (var job : jobs) if (job.isDone()) job.get();
                    throw new AssertionError("client connect timeout, missing initial keys=" + ready.getCount());
                }
                System.out.println("READY");
                if (!"".equals(input.readLine()))
                    throw new AssertionError("expected start");
                long start = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(20);
                startAt.set(start);
                go.countDown();
                waitUntil(start + warmupNs);
                System.out.println("MEASURE");
                waitUntil(start + warmupNs + measureNs);
                System.out.println("END");
                if (!"".equals(input.readLine())) throw new AssertionError("expected measurement acknowledgement");
                releaseSockets.countDown();
                long attempted = 0, windowMisses = 0, failures = 0, onTime = 0;
                var latencies = new long[0];
                var rtts = new long[0];
                int count = 0, progressed = 0;
                for (int i = 0; i < active; i++) {
                    RateSamples peer = jobs.get(i).get(drainMs + 3_000L, TimeUnit.MILLISECONDS);
                    attempted += peer.attempted;
                    windowMisses += peer.windowMisses;
                    failures += peer.failures;
                    onTime += peer.onTime;
                    if (count + peer.count > latencies.length) {
                        int capacity = Math.max(count + peer.count, Math.max(64, latencies.length * 2));
                        latencies = Arrays.copyOf(latencies, capacity);
                        rtts = Arrays.copyOf(rtts, capacity);
                    }
                    System.arraycopy(peer.latencies, 0, latencies, count, peer.count);
                    System.arraycopy(peer.rtts, 0, rtts, count, peer.count);
                    if (peer.count != 0) progressed++;
                    count += peer.count;
                }
                Arrays.sort(latencies, 0, count);
                Arrays.sort(rtts, 0, count);
                long scheduleMisses = offered - attempted - windowMisses;
                long incomplete = attempted - count;
                if (scheduleMisses < 0 || incomplete < 0 || count < onTime)
                    throw new AssertionError("incorrect fixed-rate accounting");
                double p50 = ratePercentile(latencies, count, 500), p95 = ratePercentile(latencies, count, 950);
                double p99 = ratePercentile(latencies, count, 990), p999 = ratePercentile(latencies, count, 999);
                double withinWindowRps = onTime * 1e9 / measureNs;
                System.out.printf(Locale.ROOT, "RATE_RESULT offered=%d attempted=%d completed=%d received_by_end=%d "
                        + "received_during_drain=%d missed_window=%d missed_schedule=%d incomplete=%d io_errors=%d "
                        + "timely_rps=%.2f scheduled_p50_us=%.3f scheduled_p95_us=%.3f scheduled_p99_us=%.3f "
                        + "scheduled_p999_us=%.3f active=%d responded=%d%n", offered, attempted, count, onTime, count - onTime,
                        windowMisses, scheduleMisses, incomplete, failures, withinWindowRps, p50, p95, p99, p999, active, progressed);
                System.out.printf(Locale.ROOT, "RESULT %d %.2f %.3f %.3f %.3f %.3f%n", onTime, withinWindowRps,
                        ratePercentile(rtts, count, 500), ratePercentile(rtts, count, 950),
                        ratePercentile(rtts, count, 990), ratePercentile(rtts, count, 999));
            } finally {
                releaseSockets.countDown();
                go.countDown();
                executor.shutdownNow();
            }
        }
    }

    private static double ratePercentile(long[] latencies, int count, int rank) {
        return count == 0 ? Double.NaN : latencies[(int) ((count * (long) rank + 999) / 1000) - 1] / 1000.0;
    }

    private static final class RateSamples {
        // The semaphore handoff publishes deadlines; only the writer touches sequence allocation.
        final Semaphore writable;
        final Semaphore readable = new Semaphore(0);
        final long[] deadlines;
        final long[] sends;
        final boolean[] measured;
        long[] latencies = new long[32];
        long[] rtts = new long[32];
        volatile int issued;
        volatile boolean done;
        int attempted, windowMisses, sendFailures, receiveFailures, onTime, count;
        int failures;

        RateSamples(int window) {
            writable = new Semaphore(window);
            deadlines = new long[window];
            sends = new long[window];
            measured = new boolean[window];
        }

        void record(long latency, long rtt, boolean withinWindow) {
            if (count == latencies.length) {
                latencies = Arrays.copyOf(latencies, count * 2);
                rtts = Arrays.copyOf(rtts, count * 2);
            }
            rtts[count] = rtt;
            latencies[count++] = latency;
            if (withinWindow) onTime++;
        }
    }

    private static RateSamples driveRatePeer(Socket socket, DataInputStream in, int window, int payload,
            int lane, int active, int rate, int burst, long start, long firstMeasured, long totalSlots, long end, long drainEnd)
            throws Exception {
        var peer = new RateSamples(window);
        var out = socket.getOutputStream();
        var writer = Thread.ofVirtual().start(() -> {
            var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
            byte[] request = new byte[5];
            int frame = request.length + 6;
            byte[] batch = new byte[burst * frame];
            for (int i = 0; i < burst; i++) {
                batch[i * frame] = (byte) frame;
                batch[i * frame + 1] = (byte) (frame >>> 8);
            }
            try {
                for (long slot = lane; slot < totalSlots; slot += active) {
                    long deadline = start + slot * TimeUnit.SECONDS.toNanos(1) / rate;
                    waitUntil(deadline);
                    if (System.nanoTime() >= end) break;
                    boolean measured = slot >= firstMeasured;
                    if (!peer.writable.tryAcquire(burst)) {
                        if (measured) peer.windowMisses += burst;
                        continue;
                    }
                    final int previous = peer.issued;
                    for (int i = 0; i < burst; i++) {
                        int sequence = previous + i;
                        int index = sequence % window;
                        body(request, REQUEST, sequence);
                        byte[] encrypted = codec.toServer(request);
                        System.arraycopy(encrypted, 0, batch, i * frame + 2, encrypted.length);
                        peer.deadlines[index] = deadline;
                        peer.measured[index] = measured;
                    }
                    if (measured) peer.attempted += burst;
                    long sent = System.nanoTime();
                    for (int i = 0; i < burst; i++) peer.sends[(previous + i) % window] = sent;
                    peer.issued = previous + burst;
                    peer.readable.release(burst);
                    out.write(batch);
                }
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            } catch (java.io.IOException failure) {
                peer.sendFailures++;
            } finally {
                peer.done = true;
                peer.readable.release();
            }
        });
        try {
            var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
            var expected = new byte[payload];
            for (int sequence = 0; ; sequence++) {
                long left = drainEnd - System.nanoTime();
                if (left <= 0 || !peer.readable.tryAcquire(left, TimeUnit.NANOSECONDS)) break;
                if (peer.done && sequence >= peer.issued) break;
                socket.setSoTimeout((int) Math.max(1, (drainEnd - System.nanoTime()) / 1_000_000L));
                body(expected, RESPONSE, sequence);
                byte[] response = read(in);
                long received = System.nanoTime();
                if (!Arrays.equals(response, codec.fromServer(expected))) throw new AssertionError("wire mismatch at sequence " + sequence);
                int index = sequence % window;
                if (peer.measured[index] && received <= drainEnd)
                    peer.record(received - peer.deadlines[index], received - peer.sends[index], received <= end);
                peer.writable.release();
            }
        } catch (java.net.SocketTimeoutException drained) {
            // Outstanding requests are retained in the incomplete count.
        } catch (java.io.IOException failure) {
            peer.receiveFailures++;
        } finally {
            if (!peer.done) {
                writer.interrupt();
                socket.close();
            }
            writer.join();
        }
        peer.failures = peer.sendFailures + peer.receiveFailures;
        return peer;
    }

    private static void waitUntil(long end) throws InterruptedException {
        long wait;
        while ((wait = end - System.nanoTime()) > 0) TimeUnit.NANOSECONDS.sleep(wait);
    }

    private static double percentile(long[] sorted, int rank) {
        return sorted[(int) ((sorted.length * (long) rank + 999) / 1000) - 1] / 1000.0;
    }

    private static byte[] read(DataInputStream in) throws Exception {
        int length = in.readUnsignedByte() | (in.readUnsignedByte() << 8);
        if (length < 3) throw new AssertionError("frame length " + length);
        byte[] body = new byte[length - 2];
        in.readFully(body);
        return body;
    }

    private static void body(byte[] data, int opcode, int sequence) {
        data[0] = (byte) opcode;
        for (int i = 0; i < 4; i++) data[i + 1] = (byte) (sequence >>> (i * 8));
        Arrays.fill(data, 5, data.length, (byte) sequence);
    }

    private static final class Reply extends IPacketWriter<CUserSocket> {
        final byte[] body;
        Reply(int payload) { body = new byte[payload]; }
        @Override protected boolean write(CUserSocket client, Assemble writer) {
            writer.writeBytes(body);
            return true;
        }
    }
}
