import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.regex.Pattern;

import l1j.server.Config;
import l1j.server.Server;
import l1j.server.server.Account;
import l1j.server.server.Opcodes;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CSocket;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.buffer.Assemble;
import l1j.server.server.model.network.packet.UserPacketCallbackMap;
import l1j.server.server.model.network.packet.CBytesPacket;
import l1j.server.server.model.network.packet.IPacketWriter;
import l1j.server.server.model.network.safe.CPacketFilter;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.utill.CConnectionState;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.window.PlaySupportWindow;
import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoPacketWriter;

/** Real gameplay listener, scheduler, socket pumps and Java crypto; no database or live world. */
public final class SelectorCioIntegrationTest {
    private static final int ALIVE = Opcodes.C_ALIVE & 255;
    private static final int MOVE = Opcodes.C_MOVE & 255;
    private static final int BURST = 201;
    private static final Pattern POOL_REPORT = Pattern.compile(
            "JProRing direct bytes=(\\d+)/(\\d+) receive slots=(\\d+) send slots=(\\d+).*");

    public static void main(String[] arguments) throws Exception {
        int restarts = Integer.getInteger("rkern.test.listenerRestarts", 1);
        int reconnects = Integer.getInteger("rkern.test.resetReconnects", 24);
        check(restarts > 0 && reconnects > 0, "stress iteration counts must be positive");
        check(!Files.exists(Path.of("CTransport.dll")) && !Files.exists(Path.of("CIOPacketCodec.dll")), "DLL-free working directory");
        try {
            Files.createDirectory(Path.of("config"));
            Files.writeString(Path.of("config/Network.ini"), "DisruptorShardCount=2\nNetworkClientPermission=2\nMaxPacketsPerCompletion=8\nPacketLimitPerSec=10000\n");
            Config.MAX_ONLINE_USERS = 16;
            int gamePort = reservePort();
            Config.GAME_SERVER_PORT = gamePort;
            System.setProperty("ctransport.macLimit", "1");
            int companionPort = reservePort();
            while (companionPort == gamePort) companionPort = reservePort();
            System.setProperty("pss.uiBridge.port", Integer.toString(companionPort));
            CPacketFilter.getInstance().load();
            verifyHandshakeAdmissionRollback();
            AtomicInteger rejectedOpcodePackets = new AtomicInteger();
            Set<Integer> owners = ConcurrentHashMap.newKeySet();
            AtomicInteger responses = new AtomicInteger();
            var clients = new ConcurrentHashMap<Integer, CUserSocket>();
            CountDownLatch timer = new CountDownLatch(1);
            CountDownLatch ownerHeld = new CountDownLatch(1);
            CountDownLatch releaseOwner = new CountDownLatch(1);
            CountDownLatch competingOwnerSend = new CountDownLatch(1);
            CountDownLatch competingByteSend = new CountDownLatch(1);
            CountDownLatch productionTailSends = new CountDownLatch(2);
            CountDownLatch overflowStaged = new CountDownLatch(1);
            CountDownLatch overflowRetired = new CountDownLatch(1);
            AtomicInteger overflowCalls = new AtomicInteger();
            UserPacketCallbackMap.PacketFunc alive = UserPacketCallbackMap.gPacketTableFromClient[ALIVE];
            UserPacketCallbackMap.PacketFunc move = UserPacketCallbackMap.gPacketTableFromClient[MOVE];
            UserPacketCallbackMap.gPacketTableFromClient[MOVE] = (payload, client) -> { rejectedOpcodePackets.incrementAndGet(); return true; };
            UserPacketCallbackMap.gPacketTableFromClient[ALIVE] = (payload, client) -> {
                CUserSocket socket = client;
                int shard = CIOThreadCallback.currentShardIndex();
                check(shard >= 0 && socket.affinityShard() == shard, "packet executed on its existing CIO shard");
                owners.add(shard);
                int value = payload.readInt();
                if (value == 0 || value == 900 || value == 909) clients.put(value, socket);
                if (value == 903 || value == 904) {
                    check(socket.tryWritePacket(client, new Reply(value, () -> {})), "owner packet admitted");
                    if (value == 903) competingOwnerSend.countDown();
                    return true;
                }
                if (value == 905) {
                    check(socket.tryWritePacket(client, new BoundedReply(value, 7, () ->
                            check(socket.tryWritePacket(client, new Reply(906, () -> {})), "reentrant SEND admitted"))),
                            "bounded ordinary encoder staged");
                    competingByteSend.countDown();
                    return true;
                }
                if (value == 911 || value == 912) {
                    byte[] payloadBytes = body(0x45, value);
                    IPacketWriter<CUserSocket> packet = value == 911 ? new CBytesPacket(payloadBytes)
                            : new ProtoPacketWriter.Raw(payloadBytes);
                    check(socket.tryWritePacket(client, packet), "existing game packet admitted as a bounded SEND");
                    productionTailSends.countDown();
                    return true;
                }
                if (value == 907) {
                    check(socket.tryWritePacket(client, new Reply(value, () -> {})), "tail reserved for overflow test");
                    overflowStaged.countDown();
                    return true;
                }
                if (value == 908) {
                    check(!socket.tryWritePacket(client, new BoundedReply(value, 3, overflowCalls::incrementAndGet)),
                            "overflowing tail encoder must fail");
                    overflowRetired.countDown();
                    return false;
                }
                if (value == 902) {
                    clients.put(value, socket);
                    ownerHeld.countDown();
                    try { check(releaseOwner.await(5, TimeUnit.SECONDS), "stalled test owner released"); }
                    catch (InterruptedException interrupted) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(interrupted);
                    }
                    return true;
                }
                int responseIndex = responses.incrementAndGet();
                if (responseIndex == 1) {
                    check(CIOThreadCallback.getInstance().scheduleNetworkTimeout(shard, new CIOThreadCallback.WheelTask() {
                        @Override public void run() {
                            check(CIOThreadCallback.currentShardIndex() == shard, "existing timer owner");
                            timer.countDown();
                        }
                        @Override public boolean isCancelled() { return false; }
                    }, 20), "game wheel accepts work from the Selector owner");
                }
                try (CAsyncSendConstBuffer reply = new CAsyncSendConstBuffer(
                        out -> out.put((byte) 0x45).putInt(value), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                    check(reply.send(socket, 1), "shared Java source admitted");
                }
                return true;
            };
            try {
                check(Server.startLoginServer(), "normal RKern login listener started");
                verifyExpiredShutdownRetry(gamePort);
                try (Socket first = connect(gamePort); Socket second = connect(gamePort)) {
                    check(Arrays.equals(readBody(first), Opcodes.S_KEYBYTES), "first initial key bytes");
                    check(Arrays.equals(readBody(second), Opcodes.S_KEYBYTES), "second initial key bytes");
                    try (Socket excess = connect(gamePort)) {
                        try { check(excess.getInputStream().read() == -1, "IP limit closes excess connection"); }
                        catch (SocketException expected) { check(!excess.isInputShutdown(), "peer reset"); }
                    }
                    var firstCodec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
                    var secondCodec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
                    var stream = new ByteArrayOutputStream();
                    // The existing session gate must ignore movement before authentication and still advance the key.
                    stream.write(frame(firstCodec.toServer(body(MOVE, 1))));
                    for (int i = 0; i < BURST; i++) stream.write(frame(firstCodec.toServer(body(ALIVE, i))));
                    byte[] batch = stream.toByteArray();
                    first.getOutputStream().write(batch, 0, 1);
                    first.getOutputStream().write(batch, 1, batch.length - 1);
                    second.getOutputStream().write(frame(secondCodec.toServer(body(ALIVE, 900))));
                    for (int i = 0; i < BURST; i++) expectEncrypted(first, firstCodec, i);
                    expectEncrypted(second, secondCodec, 900);
                    check(responses.get() == BURST + 1 && rejectedOpcodePackets.get() == 0, "packet and session gates reconcile");
                    verifyFragmentedMaxFrame(first, firstCodec);
                    check(owners.equals(Set.of(0, 1)), "both existing CIO shards performed packet work");
                    check(timer.await(5, TimeUnit.SECONDS), "game timer ran alongside I/O");
                    CUserSocket firstSession = clients.get(0);
                    CUserSocket secondSession = clients.get(900);
                    verifyConcurrentSendFifo(first, firstCodec, firstSession, competingOwnerSend, competingByteSend, productionTailSends);
                    if (Boolean.getBoolean("rkern.bench.writeCompletionDirect")
                            && Boolean.getBoolean("rkern.bench.completionIngressAudit"))
                        verifyWriteCompletionRecheck(first, firstCodec, firstSession);
                    var shareEncodes = new AtomicInteger();
                    try (var shared = new CAsyncSendConstBuffer(out -> {
                        shareEncodes.incrementAndGet();
                        out.put(body(0x45, 1301));
                    }, -1, Integer.MAX_VALUE)) {
                        check(shared.send(firstSession, 1) && shared.send(secondSession, 2), "one plaintext fans out across owners");
                    }
                    check(shareEncodes.get() == 1, "shared plaintext encoded once");
                    expectEncrypted(first, firstCodec, 1301);
                    expectEncrypted(second, secondCodec, 1301);
                    check(firstSession.bindVerifiedMacIdentity(1L), "first verified MAC accepted");
                    check(!secondSession.bindVerifiedMacIdentity(1L), "per-MAC limit enforced");
                    check(secondSession.bindVerifiedMacIdentity(2L), "second verified MAC accepted");
                    Account account = new Account();
                    account.setAccountId(41);
                    firstSession.onAccountChanged(account);
                    secondSession.onAccountChanged(account);
                    firstSession.onSessionStateChanged(CConnectionState.IN_GAME);
                    check(Server.findEnteringAccount(41) != 0, "first account entry registered");
                    try {
                        secondSession.onSessionStateChanged(CConnectionState.IN_GAME);
                        throw new AssertionError("duplicate character entry was accepted");
                    } catch (IllegalStateException expected) {
                        check(Server.networkAccountRegistryDiagnostics()[3] == 1, "duplicate denial counted");
                    }
                    byte[] large = new byte[21_000];
                    Arrays.fill(large, (byte) 0x52);
                    try (var broadcast = new CAsyncSendConstBuffer(out -> out.put(large), -1, Integer.MAX_VALUE)) {
                        check(broadcast.send(firstSession, 1), "large shared source from a foreign producer admitted");
                    }
                    check(Arrays.equals(readBody(first), firstCodec.fromServer(large)), "large encrypted broadcast");
                    var areaSource = CAsyncSendConstBuffer.class.getDeclaredConstructor(
                            CSharedBroadcast.NativeWireWriter.class, int.class, int.class, int.class);
                    areaSource.setAccessible(true);
                    AtomicInteger areaEncodes = new AtomicInteger();
                    CSharedBroadcast.NativeWireWriter areaWriter = out -> {
                        areaEncodes.incrementAndGet();
                        out.put(large);
                    };
                    try (var area = areaSource.newInstance(areaWriter, -1, Integer.MAX_VALUE, large.length + 2)) {
                        check(area.send(firstSession, 1), "large area attack source admitted");
                    }
                    check(areaEncodes.get() == 1 && Arrays.equals(readBody(first), firstCodec.fromServer(large)),
                            "large area attack uses a single pooled plaintext");
                    try (var malformed = areaSource.newInstance(areaWriter, -1, Integer.MAX_VALUE, large.length + 3)) {
                        try {
                            malformed.send(firstSession, 1);
                            throw new AssertionError("invalid exact-size broadcast was accepted");
                        } catch (IllegalStateException expected) {
                            check(!malformed.hasFrozenSource(), "invalid frame was never published");
                        }
                    }
                    Server.stopNewConnections();
                    first.getOutputStream().write(frame(firstCodec.toServer(body(ALIVE, 901))));
                    expectEncrypted(first, firstCodec, 901);
                    check(Server.networkPoolReport().startsWith("JProRing"), "Java pool diagnostics available");
                    try (var draining = new CAsyncSendConstBuffer(out -> out.put(large), -1, Integer.MAX_VALUE)) {
                        for (int i = 0; i < 12; i++) check(draining.send(firstSession, 1), "SEND admitted before graceful close");
                        firstSession.requestClientClose(null);
                        check(!draining.send(firstSession, 1), "new SEND rejected during graceful close");
                    }
                    for (int i = 0; i < 12; i++) {
                        check(Arrays.equals(readBody(first), firstCodec.fromServer(large)), "game FIFO drains before FIN");
                    }
                    check(first.getInputStream().read() == -1, "game graceful close sends FIN after admitted frames");
                }
                awaitIdlePool();
                long descriptorsBefore = fileDescriptors();
                for (int i = 0; i < restarts; i++) {
                    Server.stopLoginServer();
                    check(Server.startLoginServer(), "same CIO scheduler can attach a fresh listener after shutdown");
                    try (Socket restarted = connect(gamePort)) {
                        check(Arrays.equals(readBody(restarted), Opcodes.S_KEYBYTES), "restart handshake");
                    }
                    awaitIdlePool();
                }
                long descriptorsAfter = fileDescriptors();
                if (descriptorsBefore >= 0) {
                    check(descriptorsAfter <= descriptorsBefore + 2, "listener and Selector descriptors were reclaimed");
                    System.out.printf("FD listeners before=%d after=%d%n", descriptorsBefore, descriptorsAfter);
                }
                verifyIpReservationDuringListenerRestart(gamePort, clients);
                verifyTailOverflow(gamePort, clients, overflowStaged, overflowRetired, overflowCalls);
                awaitIdlePool();
                try (Socket stalled = connect(gamePort)) {
                    check(Arrays.equals(readBody(stalled), Opcodes.S_KEYBYTES), "pending WRITE fixture handshake");
                    stalled.setSoLinger(true, 0);
                    var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
                    stalled.getOutputStream().write(frame(codec.toServer(body(ALIVE, 902))));
                    check(ownerHeld.await(5, TimeUnit.SECONDS), "owner held before transport WRITE");
                    CUserSocket blocked = clients.get(902);
                    byte[] queueBody = new byte[21_000];
                    try (var queued = new CAsyncSendConstBuffer(out -> out.put(queueBody), -1, Integer.MAX_VALUE)) {
                        for (int i = 0; i < 12; i++) check(queued.send(blocked, 1), "WRITE pending before peer reset");
                        var pool = POOL_REPORT.matcher(Server.networkPoolReport());
                        check(pool.matches() && Integer.parseInt(pool.group(4)) > 0, "pending WRITE retains pooled buffers");
                    }
                } finally {
                    releaseOwner.countDown();
                }
                awaitIdlePool();
                for (int i = 0; i < reconnects; i++) {
                    try (Socket reset = connect(gamePort)) {
                        check(Arrays.equals(readBody(reset), Opcodes.S_KEYBYTES), "reconnect after prior lease cleanup");
                        reset.setSoLinger(true, 0);
                        reset.getOutputStream().write(new byte[] { 60, 0, 1 });
                    }
                    awaitIdlePool();
                }
            } finally {
                try { Server.stopLoginServer(); }
                finally {
                    UserPacketCallbackMap.gPacketTableFromClient[ALIVE] = alive;
                    UserPacketCallbackMap.gPacketTableFromClient[MOVE] = move;
                }
            }
        } finally {
            PlaySupportWindow.stopIndependent();
            CIOThreadCallback owners = CIOThreadCallback.getInstance();
            owners.shutdown();
            check(owners.awaitTermination(5, TimeUnit.SECONDS), "existing game owners joined");
            CSessionLifecycle.stopAccepting();
            check(CSessionLifecycle.awaitDrained(5, TimeUnit.SECONDS), "session cleanup finished");
        }
        System.out.println("PASS RKern login entry, cipher FIFO, fragmented maximum frame, timer, MAC/account admission, large broadcast, graceful FIFO drain, "
                + restarts + " restarts and " + reconnects + " reset/reconnect cycles with zero outstanding leases");
    }

    private static void verifyExpiredShutdownRetry(int port) throws Exception {
        Server.stopNewConnections();
        var deadline = Server.class.getDeclaredField("networkShutdownDeadlineNs");
        deadline.setAccessible(true);
        deadline.setLong(null, System.nanoTime() - 1L);
        try {
            Server.stopLoginServer();
            throw new AssertionError("expired first shutdown budget should be reported");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().contains("deadline expired"), "expired shutdown budget");
        }
        Server.stopLoginServer();
        check(Server.startLoginServer(), "retry released the listener and allowed rebind");
        try (Socket peer = connect(port)) {
            check(Arrays.equals(readBody(peer), Opcodes.S_KEYBYTES), "listener works after timeout and retry");
        }
        awaitIdlePool();
    }

    private static void verifyHandshakeAdmissionRollback() throws Exception {
        var address = new java.net.InetSocketAddress("127.0.0.1", 0);
        var config = new CIOConfig(address);
        var scheduler = CIOThreadCallback.getInstance();
        int owners = scheduler.bindNetworkIngress(config);
        var pool = new CIOBufferPool(4, 1, 1, 1, owners);
        try (var listener = new l1j.server.server.model.network.core.connection.CIOServer(
                address, 4, owners, 16, pool, scheduler, config)) {
            int port = listener.localAddress().getPort();
            var held = pool.acquireSend(32);
            check(held != null, "initial SEND pool reservation");
            try {
                for (int i = 0; i < 3; i++) {
                    try (Socket peer = connect(port)) {
                        try { check(peer.getInputStream().read() == -1, "handshake closes when the SEND pool is full"); }
                        catch (SocketException expected) { check(!peer.isInputShutdown(), "peer reset"); }
                    }
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    while (listener.liveConnections() != 0 && System.nanoTime() < deadline) Thread.sleep(5);
                    check(listener.liveConnections() == 0 && listener.pendingSessionCleanup() == 0,
                            "failed handshake retires admission and cleanup");
                }
            } finally {
                pool.release(held);
            }
            try (Socket peer = connect(port)) {
                check(Arrays.equals(readBody(peer), Opcodes.S_KEYBYTES), "handshake succeeds after the SEND slot returns");
            }
        }
    }

    private static void verifyIpReservationDuringListenerRestart(int port, java.util.Map<Integer, CUserSocket> clients)
            throws Exception {
        var logoutStarted = new CountDownLatch(1);
        var releaseLogout = new CountDownLatch(1);
        var logoutCalls = new AtomicInteger();
        CUserSocket old;
        try (Socket peer = connect(port)) {
            check(Arrays.equals(readBody(peer), Opcodes.S_KEYBYTES), "cleanup fixture handshake");
            var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
            peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 909))));
            expectEncrypted(peer, codec, 909);
            old = clients.get(909);
            var player = new L1PcInstance() {
                @Override public void logout() {
                    logoutCalls.incrementAndGet();
                    logoutStarted.countDown();
                    try {
                        check(releaseLogout.await(15, TimeUnit.SECONDS), "logout fixture released");
                    } catch (InterruptedException failure) {
                        Thread.currentThread().interrupt();
                        throw new AssertionError(failure);
                    }
                }
            };
            player.setNetConnection(old);
            var activeChar = CUserSocket.class.getDeclaredField("_activeChar");
            activeChar.setAccessible(true);
            activeChar.set(old, player);
        }
        try {
            check(logoutStarted.await(5, TimeUnit.SECONDS) && !old.isLogoutComplete(), "old session retained");
            Server.stopLoginServer();
            check(Server.startLoginServer(), "listener restarted while old logout is pending");
            try (Socket first = connect(port); Socket denied = connect(port)) {
                check(Arrays.equals(readBody(first), Opcodes.S_KEYBYTES), "one same-IP slot available");
                try { check(denied.getInputStream().read() == -1, "old logout still occupies the second IP slot"); }
                catch (SocketException expected) { check(!denied.isInputShutdown(), "denied peer was reset"); }
                releaseLogout.countDown();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (!old.isLogoutComplete() && System.nanoTime() < deadline) Thread.sleep(5);
                check(old.isLogoutComplete() && logoutCalls.get() == 1, "old session released exactly once");
                try (Socket second = connect(port)) {
                    check(Arrays.equals(readBody(second), Opcodes.S_KEYBYTES), "next peer can use released IP slot");
                }
            }
        } finally {
            releaseLogout.countDown();
        }
        awaitIdlePool();
    }

    private static void awaitIdlePool() throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        String report;
        do {
            report = Server.networkPoolReport();
            var matcher = POOL_REPORT.matcher(report);
            check(matcher.matches(), "pool report: " + report);
            check(Long.parseLong(matcher.group(1)) <= Long.parseLong(matcher.group(2)), "direct memory cap: " + report);
            long[] accounts = Server.networkAccountRegistryDiagnostics();
            if (matcher.group(3).equals("0") && matcher.group(4).equals("0")
                    && accounts[0] == 0 && accounts[1] == 0 && accounts[2] == 0
                    && Arrays.stream(Server.networkPoolSnapshot()).allMatch(bucket -> bucket[2] == 0)) return;
            Thread.sleep(5);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("leases or socket identities retained after disconnect: " + report);
    }

    private static long fileDescriptors() throws IOException {
        Path descriptors = Path.of("/proc/self/fd");
        if (!Files.isDirectory(descriptors)) return -1;
        try (var files = Files.list(descriptors)) { return files.count(); }
    }

    private static int reservePort() throws IOException {
        try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) { return socket.getLocalPort(); }
    }

    private static Socket connect(int port) throws IOException {
        Socket socket = new Socket("127.0.0.1", port);
        socket.setTcpNoDelay(true);
        socket.setSoTimeout(5000);
        return socket;
    }

    private static byte[] body(int opcode, int value) {
        return ByteBuffer.allocate(5).order(ByteOrder.LITTLE_ENDIAN).put((byte) opcode).putInt(value).array();
    }

    private static byte[] frame(byte[] body) {
        return ByteBuffer.allocate(body.length + 2).order(ByteOrder.LITTLE_ENDIAN)
                .putShort((short) (body.length + 2)).put(body).array();
    }

    private static byte[] readBody(Socket socket) throws IOException {
        InputStream stream = socket.getInputStream();
        int lo = stream.read(), hi = stream.read();
        if (lo < 0 || hi < 0) throw new EOFException("game frame header");
        int length = (lo | hi << 8) - 2;
        byte[] body = stream.readNBytes(length);
        check(body.length == length, "game frame body delivered completely");
        return body;
    }

    private static void expectEncrypted(Socket socket, SelectorTransportTest.ScalarClient codec, int value) throws IOException {
        check(Arrays.equals(readBody(socket), codec.fromServer(body(0x45, value))), "ordered encrypted game response " + value);
    }

    private static void verifyFragmentedMaxFrame(Socket socket, SelectorTransportTest.ScalarClient codec) throws IOException {
        byte[] largeBody = Arrays.copyOf(body(ALIVE, 1201), 65529);
        byte[] largeWire = frame(codec.toServer(largeBody));
        socket.getOutputStream().write(largeWire[0]);
        socket.getOutputStream().write(largeWire, 1, 4095);
        socket.getOutputStream().write(largeWire, 4096, largeWire.length - 4096);
        socket.getOutputStream().write(frame(codec.toServer(body(ALIVE, 1202))));
        expectEncrypted(socket, codec, 1201);
        expectEncrypted(socket, codec, 1202);
    }

    private static void verifyConcurrentSendFifo(Socket peer, SelectorTransportTest.ScalarClient codec,
            CUserSocket session, CountDownLatch ownerSent, CountDownLatch byteSent, CountDownLatch productionSent) throws Exception {
        var release = new CountDownLatch(1);
        try (var producers = Executors.newVirtualThreadPerTaskExecutor()) {
            var sends = new ArrayList<Future<Boolean>>();
            try {
                for (int i = 0; i < 20; i++) {
                    int sequence = 1000 + i;
                    var reserved = new CountDownLatch(1);
                    sends.add(producers.submit(() -> session.tryWritePacket(session.client(), new Reply(sequence, () -> {
                        reserved.countDown();
                        try { check(release.await(10, TimeUnit.SECONDS), "release concurrent encoder"); }
                        catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
                    }))));
                    check(reserved.await(5, TimeUnit.SECONDS), "each foreign FIFO ticket reserved before encoding");
                }
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 903))));
                check(ownerSent.await(5, TimeUnit.SECONDS), "owning shard published its send behind reserved tickets");
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 905))));
                check(byteSent.await(5, TimeUnit.SECONDS), "bounded packet scheduled after the staged owner packet");
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 911))));
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 912))));
                check(productionSent.await(5, TimeUnit.SECONDS), "both production encoders accepted");
            } finally { release.countDown(); }
            for (var send : sends) check(send.get(5, TimeUnit.SECONDS), "foreign packet admitted");
        }
        for (int i = 0; i < 20; i++) expectEncrypted(peer, codec, 1000 + i);
        expectEncrypted(peer, codec, 903);
        expectEncrypted(peer, codec, 905);
        expectEncrypted(peer, codec, 906);
        expectEncrypted(peer, codec, 911);
        expectEncrypted(peer, codec, 912);
        peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 904))));
        expectEncrypted(peer, codec, 904);
    }

    private static void verifyWriteCompletionRecheck(Socket peer, SelectorTransportTest.ScalarClient codec,
            CUserSocket session) throws Exception {
        var fixture = CSocket.class.getDeclaredField("writeCompletionRecheckProbe");
        fixture.setAccessible(true);
        var activeWrite = CSocket.class.getSuperclass().getDeclaredField("_writing");
        activeWrite.setAccessible(true);
        var acquired = new CountDownLatch(1);
        var recheck = new CountDownLatch(1);
        var reserved = new CountDownLatch(1);
        var seal = new CountDownLatch(1);
        var once = new AtomicBoolean();
        Consumer<CSocket> probe = socket -> {
            if (socket == session && once.compareAndSet(false, true)) {
                acquired.countDown();
                awaitFixture(recheck);
            }
        };
        fixture.set(null, probe);
        try (var producer = Executors.newVirtualThreadPerTaskExecutor()) {
            try {
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 904))));
                check(acquired.await(5, TimeUnit.SECONDS), "WRITE completion acquired idle token");
                Future<Boolean> next = producer.submit(() -> session.tryWritePacket(session.client(),
                        new Reply(1414, () -> {
                            reserved.countDown();
                            awaitFixture(seal);
                        })));
                check(reserved.await(5, TimeUnit.SECONDS), "foreign SEND reserved during WRITE recheck window");
                recheck.countDown();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (activeWrite.get(session) != null && System.nanoTime() < deadline) Thread.sleep(1);
                check(activeWrite.get(session) == null, "older WRITE retired while newer SEND was still unpublished");
                expectEncrypted(peer, codec, 904);
                seal.countDown();
                check(next.get(5, TimeUnit.SECONDS), "foreign SEND finished");
                expectEncrypted(peer, codec, 1414);
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 904))));
                expectEncrypted(peer, codec, 904);
                System.out.println("PASS WRITE recheck race and equal-sized completions");
            } finally {
                recheck.countDown();
                seal.countDown();
                fixture.set(null, null);
            }
        }
    }

    private static void awaitFixture(CountDownLatch ready) {
        try { check(ready.await(8, TimeUnit.SECONDS), "release fixture barrier"); }
        catch (InterruptedException e) { throw new AssertionError(e); }
    }

    private static void verifyTailOverflow(int port, ConcurrentHashMap<Integer, CUserSocket> clients,
            CountDownLatch staged, CountDownLatch retired, AtomicInteger calls) throws Exception {
        try (var peer = connect(port); var encoders = Executors.newVirtualThreadPerTaskExecutor()) {
            check(Arrays.equals(readBody(peer), Opcodes.S_KEYBYTES), "overflow fixture handshake");
            var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
            peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 909))));
            expectEncrypted(peer, codec, 909);
            CUserSocket socket = clients.get(909);
            var reserved = new CountDownLatch(1);
            var release = new CountDownLatch(1);
            var foreign = encoders.submit(() -> socket.tryWritePacket(socket.client(), new Reply(910, () -> {
                reserved.countDown();
                try { check(release.await(10, TimeUnit.SECONDS), "release overflow fixture reservation"); }
                catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
            })));
            try {
                check(reserved.await(5, TimeUnit.SECONDS), "foreign encoder held ahead of overflow fixture");
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 907))));
                check(staged.await(5, TimeUnit.SECONDS), "ordinary packet staged behind foreign encoder");
                peer.getOutputStream().write(frame(codec.toServer(body(ALIVE, 908))));
                check(retired.await(5, TimeUnit.SECONDS), "overflow retired before earlier encoder released");
                check(calls.get() == 1, "overflow ran exactly once");
                try { check(peer.getInputStream().read() == -1, "overflow closes before publishing invalid bytes"); }
                catch (SocketException reset) { check(!peer.isInputShutdown(), "peer reset after overflow"); }
            } finally { release.countDown(); }
            check(!foreign.get(5, TimeUnit.SECONDS), "earlier pending ticket canceled after overflow close");
        }
    }

    private static class Reply extends IPacketWriter<CUserSocket> {
        private final int sequence;
        private final Runnable beforeEncoding;

        private Reply(int sequence, Runnable beforeEncoding) {
            this.sequence = sequence;
            this.beforeEncoding = beforeEncoding;
        }

        @Override protected boolean write(CUserSocket client, Assemble writer) {
            beforeEncoding.run();
            writer.writeByte(0x45);
            writer.writeInt(sequence);
            return true;
        }
    }

    private static final class BoundedReply extends Reply implements IPacketWriter.DirectTail {
        private final int maximum;

        private BoundedReply(int sequence, int maximum, Runnable beforeEncoding) {
            super(sequence, beforeEncoding);
            this.maximum = maximum;
        }

        @Override public int maximumWireBytes() { return maximum; }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
