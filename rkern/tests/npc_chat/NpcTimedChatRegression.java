import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.Opcodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.character.animation.NpcSpeedData;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CIOServer;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.npc.chat.NpcChatSchedule;
import l1j.server.server.model.npc.chat.NpcChatTable;
import l1j.server.server.storage.CacheD;
import l1j.server.server.templates.L1Npc;

/** Use an isolated clean Net.sql database, actual NPC timers and encrypted loopback listeners. */
public final class NpcTimedChatRegression {
    private static final int NORMAL = 880_001, WORLD = 880_002, REPEAT = 880_003, FUTURE = 880_004;
    private static final int INVALID = 880_005, EMPTY = 880_006, NEW = 880_007, LEGACY = 880_008;
    private static final int X = 33000, Y = 33000;
    private final CNPCServer engine = CNPCServer.getInstance();
    private final CIOThreadCallback cio = CIOThreadCallback.getInstance();
    private final CioSyntheticPopulation listeners = new CioSyntheticPopulation(2);
    private final List<Peer> peers = new ArrayList<>();
    private final List<L1NpcInstance> npcs = new ArrayList<>();
    private final HikariDataSource db;
    private final CWorld world;
    private int minute;
    private int futureMinute;
    private long todayDue;

    private NpcTimedChatRegression(HikariDataSource db) {
        this.db = db;
        world = CWorld.getInstance();
    }

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected isolated Net.sql JDBC URL");
        Config.TIME_ZONE = "UTC";
        Config.CACHE_MAP_FILES = true;
        Config.MAX_ONLINE_USERS = 16;
        Config.AUTOSAVE_INTERVAL = Config.AUTOSAVE_INTERVAL_INVENTORY = 0;
        var config = new HikariConfig();
        config.setJdbcUrl(args[0]);
        config.setUsername("root");
        config.setMaximumPoolSize(5);
        try (var db = new HikariDataSource(config)) {
            var field = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            field.setAccessible(true);
            field.set(null, db);
            try {
                new NpcTimedChatRegression(db).run();
            } finally {
                field.set(null, null);
            }
        }
    }

    private void run() throws Exception {
        NpcSpeedData.do_load();
        installMap(4);
        installMap(0);
        var address = new InetSocketAddress("127.0.0.1", 0);
        var config = new CIOConfig(address);
        config.packetExecutorShardCount = 2;
        config.usePreLoginTimeout = false;
        CIOConfig.NETWORK_CLIENT_PERMISSION = 8;
        int shards = cio.bindNetworkIngress(config);
        var buffers = new CIOBufferPool(32, 64, 32, 32, shards);
        var cache = CacheD.getInstance();
        try (var server = new CIOServer(address, 16, shards, 16, buffers, cio, config)) {
            try {
                var near = connect(server, 0, X + 1, Y + 1);
                var far = connect(server, 1, X + 120, Y + 120);
                listeners.assertReady(server);
                seed();
                NpcChatTable.getInstance();
                var first = spawn(NORMAL, 191_100);
                // Startup admits the NPC before the existing wheel is running.
                engine.start();
                verify(near, far, first);
            } finally {
                for (var npc : npcs) world.removeObject(npc);
                for (var peer : peers) peer.close();
            }
            server.close();
            CSessionLifecycle.stopAccepting();
            check(CSessionLifecycle.awaitDrained(7, TimeUnit.SECONDS), "socket cleanup");
            check(cache.flushAll(5_000), "cache cleanup");
            listeners.assertDrained(server);
        } finally {
            engine.shutdown();
            CSessionLifecycle.stopAccepting();
            boolean drained = cache.drainBeforeOwnerShutdown(5_000);
            cio.shutdown();
            check(cio.awaitTermination(5, TimeUnit.SECONDS) && drained && cache.shutdown(5_000), "runtime shutdown");
        }
        check(!engine.postNpcWheelTask(npcs.get(0), new CIOThreadCallback.WheelTask() {
            public boolean isCancelled() { return false; }
            public void run() { throw new AssertionError("stopped owner ran work"); }
        }), "shutdown rejects NPC callback admission");
        System.out.println("PASS owner-wheel daily dialogue, reload, timing and lifecycle, normal/shout/world wire formats");
    }

    private void seed() throws Exception {
        execute("DELETE FROM npcchat WHERE npc_id BETWEEN " + NORMAL + " AND " + LEGACY);
        long elapsed = Math.floorMod(System.currentTimeMillis(), 60_000L);
        if (elapsed > 50_000L) Thread.sleep(60_050L - elapsed);
        long now = System.currentTimeMillis();
        todayDue = now - Math.floorMod(now, 60_000L);
        var time = java.time.Instant.ofEpochMilli(now).atOffset(java.time.ZoneOffset.UTC);
        minute = time.getHour() * 100 + time.getMinute();
        futureMinute = ((time.getHour() + 1) % 24) * 100 + time.getMinute();
        row(NORMAL, 3, "daily one", "daily next", 25, 0, 0, 0, 0, minute);
        row(WORLD, 3, "daily signal", "", 50, 1, 1, 0, 0, minute);
        row(REPEAT, 3, "daily repeat", "", 5, 0, 0, 1, 130, minute);
        row(FUTURE, 3, "daily future", "", 0, 0, 0, 0, 0, futureMinute);
        row(INVALID, 3, "wrong deadline", "", 0, 0, 0, 0, 0, 2360);
        row(EMPTY, 3, "", "", 0, 0, 0, 1, 100, minute);
        row(LEGACY, 0, "appearance", "", 20, 0, 0, 0, 0, 0);
        row(LEGACY, 1, "death", "", 20, 1, 0, 0, 0, 0);
        row(LEGACY, 2, "landing", "", 20, 0, 0, 0, 0, 0);
    }

    @SuppressWarnings("unchecked")
    private static void installMap(int id) throws ReflectiveOperationException {
        var field = L1WorldMap.class.getDeclaredField("_maps");
        field.setAccessible(true);
        var maps = (Map<Integer, L1Map>) field.get(L1WorldMap.getInstance());
        maps.put(id, new L1V1Map(id, new byte[132][132], X - 4, Y - 4,
                false, true, true, true, true, true, true, true, true, true, true, false));
    }

    private void verify(Peer near, Peer far, L1NpcInstance first) throws Exception {
        near.expect(first.getId(), 21, "fixture: daily one");
        near.expect(first.getId(), 21, "fixture: daily next");
        far.quiet("daily normal dialogue stays local");
        var snapshot = NpcChatTable.getInstance();
        world.storeAndEnterWorld(first);
        NpcChatTable.onWallClockAdjusted();
        check(NpcChatTable.reload() && snapshot.getTemplateGameTime(NORMAL) == NpcChatTable.getInstance().getTemplateGameTime(NORMAL),
                "unchanged reload reuses the shared definition");
        near.quiet("same SmartID and matching minute do not repeat after clock refresh and reload");

        var second = spawn(NORMAL, 191_101);
        near.expect(second.getId(), 21, "fixture: daily one");
        near.expect(second.getId(), 21, "fixture: daily next");
        long oldSmartId = world.smartIdOf(first);
        var replacement = spawn(NORMAL, first.getId());
        check(world.smartIdOf(replacement) != oldSmartId, "different lifetime under reused object ID");
        near.expect(replacement.getId(), 21, "fixture: daily one");
        near.expect(replacement.getId(), 21, "fixture: daily next");
        await(() -> first.npcChatDeadlineMs() == 0, "old world registration releases daily state");

        var signal = spawn(WORLD, 191_102);
        near.expect(signal.getId(), 2, "<fixture> daily signal");
        near.expect(signal.getId(), 3, "[fixture] daily signal");
        far.expect(signal.getId(), 3, "[fixture] daily signal");

        var ordinary = spawn(NEW, 191_105);
        var invalid = spawn(INVALID, 191_106);
        var empty = spawn(EMPTY, 191_107);
        var future = spawn(FUTURE, 191_108);
        await(() -> future.npcChatDeadlineMs() > System.currentTimeMillis() + 300_000L, "future deadline armed");
        var slot = L1NpcInstance.class.getDeclaredField("_npcChats");
        slot.setAccessible(true);
        check(slot.get(ordinary) == null && slot.get(invalid) == null && slot.get(empty) == null,
                "no lazy chat state for ordinary, invalid or empty definitions");

        execute("RENAME TABLE npcchat TO npcchat_unavailable");
        try {
            final var before = NpcChatTable.getInstance();
            long due = future.npcChatDeadlineMs();
            check(!NpcChatTable.reload() && NpcChatTable.getInstance() == before && future.npcChatDeadlineMs() == due,
                    "failed SQL reload retains prior deadlines and snapshot");
        } finally {
            execute("RENAME TABLE npcchat_unavailable TO npcchat");
        }
        row(NEW, 3, "added during reload", "", 0, 0, 0, 0, 0, minute);
        execute("UPDATE npcchat SET game_time=" + minute + " WHERE npc_id=" + FUTURE);
        check(NpcChatTable.reload(), "reload added and changed definitions");
        near.expectSet(List.of(new Speech(ordinary.getId(), 21, "fixture: added during reload"),
                new Speech(future.getId(), 21, "fixture: daily future")));
        execute("DELETE FROM npcchat WHERE npc_id=" + FUTURE);
        check(NpcChatTable.reload(), "reload deleted definition");
        await(() -> future.npcChatDeadlineMs() == 0, "removed definition cancels the existing future slot");

        row(FUTURE, 3, "after map change", "", 550, 0, 0, 0, 0, minute);
        check(NpcChatTable.reload(), "reload definition for moving NPC");
        var moving = spawn(FUTURE, 191_113);
        var surface = moving.getMap();
        var island = L1WorldMap.getInstance().getMap((short) 0);
        long movingIdentity = world.smartIdOf(moving);
        on(moving, () -> {
            check(world.relocateVisibleObject(moving, island.getX() + 1, island.getY() + 1, island),
                    "NPC leaves the originating map with a pending sequence");
            check(world.relocateVisibleObject(moving, X + 120, Y + 120, surface)
                    && world.smartIdOf(moving) == movingIdentity, "map transfer preserves the reservation identity");
        });
        far.expect(moving.getId(), 21, "fixture: after map change");
        near.quiet("delayed speech uses the current position");

        var removed = spawn(FUTURE, 191_114);
        await(() -> removed.npcChatDeadlineMs() > 0L, "removed actor has a pending sequence");
        world.removeObject(removed);
        await(() -> removed.npcChatDeadlineMs() == 0L, "world removal retires pending speech and daily deadline");
        near.quiet("unregistered NPC cannot send a delayed line");

        var repeating = spawn(REPEAT, 191_110);
        near.expect(repeating.getId(), 21, "fixture: daily repeat");
        near.expect(repeating.getId(), 21, "fixture: daily repeat");
        on(repeating, () -> {
            repeating.tickNpcChat(todayDue + 86_400_000L + 10);
            repeating.setHiddenStatus(L1NpcInstance.HIDDEN_STATUS_FLY);
            repeating.refreshTimedChatFromOwner(System.currentTimeMillis());
            check(repeating.npcChatDeadlineMs() == 0, "hide retires the repeated sequence and its daily deadline");
            repeating.setHiddenStatus(L1NpcInstance.HIDDEN_STATUS_NONE);
            repeating.refreshTimedChatFromOwner(System.currentTimeMillis());
            check(repeating.npcChatDeadlineMs() > todayDue + 86_400_000L,
                    "daily repeat consumes the simulated occurrence once without adding a second sequence");
        });
        near.expect(repeating.getId(), 21, "fixture: daily repeat");
        near.discard(repeating.getId());
        near.quiet("returning from hide in the consumed minute does not replay");

        var legacy = spawn(LEGACY, 191_112);
        legacy.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE);
        near.expect(legacy.getId(), 21, "fixture: appearance");
        legacy.setDead(true);
        legacy.startChat(L1NpcInstance.CHAT_TIMING_DEAD);
        near.expect(legacy.getId(), 2, "<fixture> death");
        legacy.setDead(false);
        legacy.startChat(L1NpcInstance.CHAT_TIMING_HIDE);
        near.expect(legacy.getId(), 21, "fixture: landing");

        on(second, () -> {
            final long precedingDay = todayDue - 86_400_000L;
            var delayed = new NpcChatSchedule();
            delayed.refresh(second, precedingDay - 1);
            check(delayed.deadline() == precedingDay, "test arms the old occurrence");
            check(delayed.takeDue(second, precedingDay + 60_000L) == null && delayed.deadline() == todayDue,
                    "late owner skips a missed minute and advances only to the next actual occurrence");
        });
        second.setDead(true);
        await(() -> second.npcChatDeadlineMs() == 0, "death suspends an active daily reservation");
        second.setDead(false);
        near.expect(second.getId(), 21, "fixture: daily one");
        near.expect(second.getId(), 21, "fixture: daily next");
    }

    private L1NpcInstance spawn(int npcId, int objectId) {
        var template = new L1Npc();
        template.set_npcId(npcId);
        template.set_name("fixture");
        template.set_hp(100);
        var npc = new L1NpcInstance(template);
        npc.setId(objectId);
        npc.setMap(L1WorldMap.getInstance().getMap((short) 4));
        npc.setX(X);
        npc.setY(Y);
        npcs.add(npc);
        world.storeAndEnterWorld(npc);
        return npc;
    }

    private Peer connect(CIOServer server, int seat, int x, int y) throws Exception {
        var peer = new Peer(server.localAddress());
        peers.add(peer);
        var field = CIOServer.class.getDeclaredField("sockets");
        field.setAccessible(true);
        final CUserSocket socket;
        synchronized (server) {
            socket = ((Set<?>) field.get(server)).stream().map(CUserSocket.class::cast)
                    .filter(s -> s.isConnected() && s.getActiveChar() == null).findFirst().orElseThrow();
        }
        var done = new CompletableFuture<Void>();
        cio.completeOnShard(socket.affinityShard(), () -> {
            var listener = listeners.bind(socket, seat);
            listener.setMap(L1WorldMap.getInstance().getMap((short) 4));
            listener.setX(x);
            listener.setY(y);
            world.addVisibleObject(listener);
        }, failure -> {
            if (failure == null) done.complete(null);
            else done.completeExceptionally(failure);
        });
        done.get(5, TimeUnit.SECONDS);
        return peer;
    }

    private void row(int id, int timing, String first, String third, int start, int shout, int world,
            int repeat, int period, int when) throws Exception {
        execute("INSERT INTO npcchat(npc_id,chat_timing,chat_id1,chat_id3,start_delay_time,chat_interval,"
                + "is_shout,is_world_chat,is_repeat,repeat_interval,game_time) VALUES(" + id + "," + timing
                + ",'" + first + "','" + third + "'," + start + ",100," + shout + "," + world + ","
                + repeat + "," + period + "," + when + ")");
    }

    private void execute(String sql) throws Exception {
        try (var connection = db.getConnection(); var statement = connection.createStatement()) { statement.execute(sql); }
    }

    private void on(L1NpcInstance npc, Runnable work) throws Exception {
        var done = new CompletableFuture<Void>();
        check(engine.postNpcWheelTask(npc, new CIOThreadCallback.WheelTask() {
            public boolean isCancelled() { return false; }
            public void run() {
                try { work.run(); done.complete(null); }
                catch (Throwable failure) { done.completeExceptionally(failure); }
            }
        }), "NPC owner fixture admission");
        done.get(6, TimeUnit.SECONDS);
    }

    private static void await(BooleanSupplier condition, String description) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(10);
        check(condition.getAsBoolean(), description);
    }

    private static void check(boolean valid, String description) {
        if (!valid) throw new AssertionError(description);
    }

    private record Speech(int id, int color, String text) {}

    private static final class Peer implements AutoCloseable {
        final Socket socket = new Socket();
        private final DataInputStream input;
        private final LinkedBlockingQueue<Speech> speech = new LinkedBlockingQueue<>();
        private volatile Throwable receiveFailure;

        Peer(InetSocketAddress address) throws Exception {
            socket.connect(address, 4_000);
            socket.setSoTimeout(4_000);
            input = new DataInputStream(socket.getInputStream());
            check(Arrays.equals(read(), Opcodes.S_KEYBYTES), "transport handshake");
            socket.setSoTimeout(0);
            Thread.startVirtualThread(this::listen);
        }

        private void listen() {
            var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
            try {
                while (!socket.isClosed()) {
                    byte[] plain = codec.fromServer(read());
                    if ((plain[0] & 255) != Opcodes.S_SAY_CODE) continue;
                    var buffer = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN);
                    buffer.get();
                    int color = buffer.get() & 255;
                    int id = buffer.getInt();
                    int end = buffer.position();
                    while (end < plain.length && plain[end] != 0) end++;
                    speech.add(new Speech(id, color, new String(plain, buffer.position(), end - buffer.position(),
                            StandardCharsets.US_ASCII)));
                }
            } catch (IOException | RuntimeException failure) {
                if (!socket.isClosed()) receiveFailure = failure;
            }
        }

        private byte[] read() throws IOException {
            int length = (input.readUnsignedByte() | input.readUnsignedByte() << 8) - 2;
            if (length <= 0) throw new IOException("invalid frame length");
            byte[] body = input.readNBytes(length);
            if (body.length != length) throw new EOFException("truncated frame");
            return body;
        }

        void expect(int id, int color, String text) throws Exception {
            var expected = new Speech(id, color, text);
            var got = speech.poll(4, TimeUnit.SECONDS);
            check(expected.equals(got), "expected " + expected + ", got " + got + ", receiver=" + receiveFailure);
        }

        void expectSet(List<Speech> expected) throws Exception {
            var pending = new ArrayList<>(expected);
            while (!pending.isEmpty()) {
                var got = speech.poll(4, TimeUnit.SECONDS);
                check(pending.remove(got), "unexpected line " + got + ", pending " + pending);
            }
        }

        void discard(int objectId) { speech.removeIf(line -> line.id() == objectId); }

        void quiet(String description) throws Exception {
            var got = speech.poll(260, TimeUnit.MILLISECONDS);
            check(got == null && receiveFailure == null, description + ", got " + got + ", receiver=" + receiveFailure);
        }

        @Override public void close() throws IOException { socket.close(); }
    }
}
