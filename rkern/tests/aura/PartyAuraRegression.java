import java.io.DataInputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.Opcodes;
import l1j.server.server.model.CParty;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.aura.CSkillEffect_p_aura;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CIOServer;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.storage.CacheD;
import l1j.server.server.utils.eKind;

/** Live CIO owners and timing wheel with normal socket, party and character registrations. */
public final class PartyAuraRegression {
    private static final int LEARNED = L1SkillId.BRAVE_AVATAR;
    private static final int EFFECT = L1SkillId.BRAVE_AVATAR_1ST;
    private final CIOThreadCallback cio = CIOThreadCallback.getInstance();
    private final CioSyntheticPopulation population = new CioSyntheticPopulation(4);
    private final List<Socket> wires = new ArrayList<>();
    private final List<CUserSocket> sessions = new ArrayList<>();
    private final L1V1Map map = newMap();

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected isolated Net.sql JDBC URL");
        Config.MAX_ONLINE_USERS = 16;
        Config.MAX_PT = 4;
        Config.AUTOSAVE_INTERVAL = Config.AUTOSAVE_INTERVAL_INVENTORY = 0;
        Config.깃털지급 = false;
        Config.CACHE_MAP_FILES = true;
        var config = new HikariConfig();
        config.setJdbcUrl(args[0]);
        config.setUsername("root");
        config.setMaximumPoolSize(5);
        try (var db = new HikariDataSource(config)) {
            var pool = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            pool.setAccessible(true);
            pool.set(null, db);
            try {
                new PartyAuraRegression().run();
            } finally {
                pool.set(null, null);
            }
        }
    }

    private void run() throws Exception {
        final var cache = CacheD.getInstance();
        var address = new InetSocketAddress("127.0.0.1", 0);
        var config = new CIOConfig(address);
        config.packetExecutorShardCount = 2;
        config.usePreLoginTimeout = false;
        CIOConfig.NETWORK_CLIENT_PERMISSION = 8;
        int shards = cio.bindNetworkIngress(config);
        var buffers = new CIOBufferPool(48, 64, 48, 32, shards);
        try (var server = new CIOServer(address, 16, shards, 32, buffers, cio, config)) {
            try {
                var first = connect(server, 0, 0, 34);
                var second = connect(server, 1, 0, 57);
                var member = connect(server, 2, 1, 52);
                var outsider = connect(server, 3, 0, 52);
                population.assertReady(server);
                check(sessions.stream().map(CUserSocket::affinityShard).distinct().count() == 2,
                        "fixtures use different CIO owners");
                int receiverShard = sessions.get(2).affinityShard();
                check(sessions.get(0).affinityShard() != receiverShard || sessions.get(1).affinityShard() != receiverShard,
                        "at least one caster crosses to the recipient's shard");
                var otherOwner = sessions.get(0).affinityShard() != receiverShard ? first : second;
                verifyReciprocalTimerAdmission(otherOwner, member);
                verify(server, first, second, member, outsider);
            } finally {
                for (var wire : wires) wire.close();
            }
            server.close();
            CSessionLifecycle.stopAccepting();
            check(CSessionLifecycle.awaitDrained(7, TimeUnit.SECONDS), "session cleanup drained");
            check(cache.flushAll(5_000), "CacheD work drained");
            population.assertDrained(server);
        } finally {
            CSessionLifecycle.stopAccepting();
            boolean drained = cache.drainBeforeOwnerShutdown(5_000);
            cio.shutdown();
            check(cio.awaitTermination(5, TimeUnit.SECONDS) && drained && cache.shutdown(5_000), "owners shut down");
        }
    }

    private L1PcInstance connect(CIOServer server, int seat, int type, int coordinate) throws Exception {
        var wire = new Socket();
        if (seat == wires.size()) wires.add(wire);
        else wires.set(seat, wire);
        wire.connect(server.localAddress(), 4_000);
        wire.setSoTimeout(4_000);
        var input = new DataInputStream(wire.getInputStream());
        int length = input.readUnsignedByte() | input.readUnsignedByte() << 8;
        check(length == Opcodes.S_KEYBYTES.length + 2 && Arrays.equals(input.readNBytes(length - 2), Opcodes.S_KEYBYTES),
                "socket handshake");
        wire.setSoTimeout(0);
        Thread.startVirtualThread(() -> {
            try { input.transferTo(OutputStream.nullOutputStream()); }
            catch (java.io.IOException closed) { /* peer retired */ }
        });

        var sockets = CIOServer.class.getDeclaredField("sockets");
        sockets.setAccessible(true);
        final CUserSocket session;
        synchronized (server) {
            session = ((Set<?>) sockets.get(server)).stream().map(CUserSocket.class::cast)
                    .filter(socket -> socket.isConnected() && socket.getActiveChar() == null).findFirst().orElseThrow();
        }
        if (seat == sessions.size()) sessions.add(session);
        else sessions.set(seat, session);
        var result = new L1PcInstance[1];
        on(seat, () -> {
            var pc = population.bind(session, seat);
            pc.setMap(map);
            move(pc, coordinate);
            pc.setType(type);
            pc.setClassId(type == 0 ? L1PcInstance.CLASSID_PRINCE : L1PcInstance.CLASSID_KNIGHT_MALE);
            pc.setMaxHp(100);
            pc.setCurrentHp(100);
            pc.SetStatStr(15);
            pc.SetStatDex(15);
            pc.SetStatInt(15);
            result[0] = pc;
            cio.registerPc(pc);
        });
        return result[0];
    }

    private void verify(CIOServer server, L1PcInstance first, L1PcInstance second,
            L1PcInstance member, L1PcInstance outsider) throws Exception {
        var base = snapshot(member);
        var partyRef = new CParty[1];
        on(0, () -> {
            var party = CParty.acceptInvite(first, member, 0);
            check(party != null && party.tryAddMember(second), "three-member party");
            partyRef[0] = party;
        });
        on(3, () -> outsider.AcquireSkill(LEARNED));
        var party = partyRef[0];
        check(first.getActiveAura() == null && member.getReceivedAura() == null, "unlearned skill has no source");
        on(0, () -> first.AcquireSkill(LEARNED));
        await(() -> has(member) && has(first) && base.withAura().equals(snapshot(member)),
                "learning in party activates self and diagonal 18-tile member");
        check(outsider.getActiveAura() == null && !has(outsider), "solo crown has no outgoing or received aura");
        check(member.getSkillEffectTimeSec(EFFECT) == 0 && base.withAura().equals(snapshot(member)),
                "indefinite effect preserves exact MR, resistance and primary stats");

        on(1, () -> second.AcquireSkill(LEARNED));
        await(() -> second.getActiveAura() != null, "second source starts");
        check(base.withAura().equals(snapshot(member)), "overlapping sources do not stack");
        on(0, () -> move(first, 30));
        await(() -> member.getReceivedAura() == second.getActiveAura(), "out-of-range source yields to the valid source");
        check(base.withAura().equals(snapshot(member)), "source handover keeps the full effect");

        on(2, () -> move(member, 76));
        await(() -> !has(member) && base.equals(snapshot(member)), "19 tiles retires the last source");
        check(base.equals(snapshot(member)), "out of range restores base values");
        on(2, () -> move(member, 75));
        await(() -> has(member), "the 2-second caster pulse restores an indefinite effect");
        on(2, () -> member.setMap(newMap()));
        await(() -> !has(member), "different map instance with same map ID is excluded");
        on(2, () -> member.setMap(map));
        await(() -> has(member), "same instance again");
        on(2, () -> member.setDead(true));
        await(() -> !has(member), "dead recipient retires aura");
        on(2, () -> { member.setDead(false); member.setCurrentHp(100); });
        await(() -> has(member), "revived recipient is eligible again");

        var old = captureApply(party, second.getActiveAura(), member, sessions.get(2));
        on(2, () -> {
            party.leaveMember(member);
            check(party.tryAddMember(member), "rejoin with a fresh slot");
            member.skillEffectRemoveFromOwner(EFFECT, true);
            old.runOnController(member);
            check(!has(member), "queued apply rejects a departed membership even after rejoin");
        });
        await(() -> has(member), "new membership can receive a fresh pulse");
        verifyRejectedDelivery(party, second, member);
        on(1, () -> second.setDead(true));
        await(() -> second.getActiveAura() == null && !has(member), "caster death retires outgoing source");
        on(1, () -> { second.setDead(false); second.setCurrentHp(100); });
        await(() -> has(member), "caster reactivates after revival");

        on(2, () -> {
            member.AddMDefend(7);
            member.AddSpecialResistance(eKind.ALL, 1);
            member.AddStatBonusStr(3);
            var adjusted = new Stats(base.mr + 7, base.resistance + 1, base.str + 3, base.dex, base.intelligence);
            for (int i = 0; i < 1_000; i++) {
                member.skillEffectRemoveFromOwner(EFFECT, true);
                member.skillEffectRemoveFromOwner(EFFECT, true);
                check(adjusted.equals(snapshot(member)), "only aura modifiers removed");
                CSkillInfo.ActivateAuraSkill(member, second.getActiveAura());
                CSkillInfo.ActivateAuraSkill(member, second.getActiveAura());
                check(adjusted.withAura().equals(snapshot(member)), "repeat has no stat drift");
            }
        });
        on(1, () -> {
            second.setType(1);
            second.setClassId(L1PcInstance.CLASSID_KNIGHT_MALE);
            second.DeleteAllAcquireSkills();
        });
        await(() -> second.getActiveAura() == null && !has(member), "class change retires outgoing aura");
        on(0, () -> move(first, 57));
        await(() -> has(member), "remaining source in range");
        var oldSessionPulse = captureApply(party, first.getActiveAura(), member, sessions.get(2));
        wires.get(0).close();
        await(() -> first.isLogoutComplete() && !has(member), "disconnect retires aura for prior recipients");
        on(1, () -> {
            if (first.getParty() == party) party.leaveMember(first);
            else party.leaveMember(second);
        });
        await(() -> member.getParty() == null && member.getReceivedAura() == null, "party disband retires membership");
        var rejoined = connect(server, 0, 0, 57);
        check(rejoined != first && rejoined.getId() == first.getId(), "same character ID with a fresh connection");
        on(0, () -> check(CParty.acceptInvite(rejoined, member, 0) != null, "new session joins"));
        on(2, () -> {
            oldSessionPulse.runOnController(member);
            check(!has(member), "an old emitter cannot apply through a recycled character ID");
        });
        on(0, () -> rejoined.AcquireSkill(LEARNED));
        await(() -> has(member), "new session applies its own aura");
        System.out.println("PASS cross-owner aura, range and lifecycle, reconnect, stale and rejected delivery, 1,000 modifier cycles");
    }

    private void verifyRejectedDelivery(CParty party, L1PcInstance caster, L1PcInstance member) throws Exception {
        on(2, () -> member.skillEffectRemoveFromOwner(EFFECT, true));
        var ready = new CountDownLatch(1);
        var release = new CountDownLatch(1);
        var deliver = captureApply(party, caster.getActiveAura(), member, sessions.get(2));
        var blocked = new CompletableFuture<Void>();
        Thread.startVirtualThread(() -> {
            try {
                check(cio.postCharacterEffectOnOwner(member, new CIOThreadCallback.WheelTask() {
                    public boolean isCancelled() { return false; }
                    public void run() {
                        ready.countDown();
                        try {
                            check(release.await(5, TimeUnit.SECONDS), "release blocked owner");
                        } catch (InterruptedException interrupted) {
                            Thread.currentThread().interrupt();
                            throw new AssertionError(interrupted);
                        }
                    }
                }), "admit blocker to creature FIFO");
                blocked.complete(null);
            } catch (Throwable failure) {
                blocked.completeExceptionally(failure);
            }
        });
        try {
            check(ready.await(5, TimeUnit.SECONDS), "target owner blocked before queue test");
            var idle = new CIOThreadCallback.WheelTask() {
                public boolean isCancelled() { return false; }
                public void run() { }
            };
            int admitted = 0;
            while (admitted < 64 && cio.postCharacterEffectOnOwner(member, idle)) admitted++;
            check(admitted > 0 && admitted < 64 && !cio.postCharacterEffectOnOwner(member, deliver),
                    "saturated owner refuses aura delivery");
        } finally {
            release.countDown();
        }
        blocked.get(5, TimeUnit.SECONDS);
        await(() -> has(member), "next pulse recovers from rejected aura delivery");
    }

    private void verifyReciprocalTimerAdmission(L1PcInstance first, L1PcInstance second) throws Exception {
        var field = CIOThreadCallback.class.getDeclaredField("shards");
        field.setAccessible(true);
        Object[] shards = (Object[]) field.get(cio);
        var locked = new CountDownLatch(2);
        var delivered = new CountDownLatch(2);
        var firstDone = deliverWithShardLocked(first, second, shards, locked, delivered);
        var secondDone = deliverWithShardLocked(second, first, shards, locked, delivered);
        CompletableFuture.allOf(firstDone, secondDone).get(5, TimeUnit.SECONDS);
        check(delivered.await(4, TimeUnit.SECONDS), "reciprocal timers execute on their target CIO shard");
    }

    private CompletableFuture<Void> deliverWithShardLocked(L1PcInstance source, L1PcInstance target,
            Object[] shards, CountDownLatch locked, CountDownLatch delivered) {
        final int from = source.getNetConnection().affinityShard();
        final int to = target.getNetConnection().affinityShard();
        var done = new CompletableFuture<Void>();
        cio.completeOnShard(from, () -> {
            synchronized (shards[from]) {
                locked.countDown();
                try {
                    check(locked.await(3, TimeUnit.SECONDS), "both source shard locks held");
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw new AssertionError(interrupted);
                }
                check(cio.schedulePartyAura(target, new CIOThreadCallback.WheelTask() {
                    public boolean isCancelled() { return false; }
                    public void run() { if (CIOThreadCallback.currentShardIndex() == to) delivered.countDown(); }
                }, 1), "aura timer admitted while source shard owns its session lock");
            }
        }, failure -> {
            if (failure == null) done.complete(null);
            else done.completeExceptionally(failure);
        });
        return done;
    }

    private static CIOThreadCallback.WheelTask captureApply(CParty party, CSkillEffect_p_aura source,
            L1PcInstance member, CUserSocket connection) throws Exception {
        var cls = Class.forName(CSkillEffect_p_aura.class.getName() + "$Apply");
        var ctor = cls.getDeclaredConstructor(CSkillEffect_p_aura.class, L1PcInstance.class, CUserSocket.class,
                int.class, Object.class);
        ctor.setAccessible(true);
        return (CIOThreadCallback.WheelTask) ctor.newInstance(source, member, connection,
                member.getSessionStamp(), party.GetAuraMembership(member));
    }

    private void on(int seat, Runnable action) throws Exception {
        var done = new CompletableFuture<Void>();
        cio.completeOnShard(sessions.get(seat).affinityShard(), action, failure -> {
            if (failure == null) done.complete(null);
            else done.completeExceptionally(failure);
        });
        done.get(7, TimeUnit.SECONDS);
    }

    private static void await(BooleanSupplier condition, String detail) throws Exception {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(6);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(10);
        check(condition.getAsBoolean(), detail);
    }

    private static void check(boolean ok, String detail) {
        if (!ok) throw new AssertionError(detail);
    }

    private static boolean has(L1PcInstance player) { return player.hasSkillEffect(EFFECT); }

    private static void move(L1PcInstance pc, int coordinate) { pc.setX(coordinate); pc.setY(coordinate); }

    private static L1V1Map newMap() {
        return new L1V1Map(1, new byte[64][64], 32, 32,
                false, true, true, true, true, true, true, true, true, true, true, false);
    }

    private record Stats(int mr, int resistance, int str, int dex, int intelligence) {
        Stats withAura() { return new Stats(mr + 10, resistance + 2, str + 1, dex + 1, intelligence + 1); }
    }

    private static Stats snapshot(L1PcInstance pc) {
        return new Stats(pc.GetMDefend(), pc.GetSpecialResistance(eKind.ALL),
                pc.GetTotalStatStr(), pc.GetTotalStatDex(), pc.GetTotalStatInt());
    }
}
