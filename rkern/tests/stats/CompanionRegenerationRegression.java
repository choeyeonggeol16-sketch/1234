import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1EffectInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.animation.NpcSpeedData;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.character.companion.basic.buff.CompanionBuffInfo;
import l1j.server.server.model.character.companion.basic.skills.CompanionSkillEffect;
import l1j.server.server.model.character.companion.basic.stat.CompanionStatEffect;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.templates.L1Npc;
import sun.misc.Unsafe;

/** Isolated fixture for real world registration and the NPC owner's regeneration wheel. */
public final class CompanionRegenerationRegression {
    private static final long LONG_DELAY = 200_000L;
    private static final int HP_ADD = 7;
    private static int nextId = 900_000;

    public static void main(String[] args) throws Exception {
        installDefinitions();
        final int previousInterval = CompanionSettings.REGENERATION_TICK_SECONDS;
        final CNPCServer owner = CNPCServer.getInstance();
        owner.start();
        try {
            verifyExtraOnly();
            verifyTemplateLanes();
            verifyIdentityAndLifecycle();
            verifyHpCallback();
            verifyCombatCompetition();
            verifyConfigurationBounds();
            verifyWheel();
        } finally {
            CompanionSettings.REGENERATION_TICK_SECONDS = previousInterval;
            owner.shutdown();
            check(owner.awaitTermination(5, TimeUnit.SECONDS), "NPC owners terminate");
            final CIOThreadCallback cio = CIOThreadCallback.getInstance();
            cio.shutdown();
            check(cio.awaitTermination(5, TimeUnit.SECONDS), "CIO threads terminate");
        }
        System.out.println("PASS companion HP/MP, cadence, lifecycle, combat and shared owner wheel");
    }

    private static void verifyExtraOnly() throws Exception {
        CompanionSettings.REGENERATION_TICK_SECONDS = 3;
        final CountingMaster master = new CountingMaster();
        final L1CompanionInstance companion = companion(template(0, 0), master);
        withRegistered(companion, () -> {
            final long first = companion.npcRegenerationDeadlineMs();
            check(first > 0L && first <= System.currentTimeMillis() + 3_000L,
                    "extra-only companion has a deadline in its first interval");
            companion.StartRegeneration();
            check(companion.npcRegenerationDeadlineMs() == first, "duplicate registration keeps the phase");
            companion.setCurrentHp(10);
            companion.setCurrentMp(10);
            companion.tickRegeneration(first - 1L);
            vitals(companion, 10, 10, "tick before deadline");
            companion.tickRegeneration(first);
            vitals(companion, 10 + HP_ADD, 11, "both resources below maximum");
            check(companion.npcRegenerationDeadlineMs() == first + 3_000L, "positive interval preserved");

            final long late = first + LONG_DELAY;
            companion.tickRegeneration(late);
            vitals(companion, 10 + 2 * HP_ADD, 12, "late visit heals once");
            companion.tickRegeneration(late);
            vitals(companion, 10 + 2 * HP_ADD, 12, "same wheel time cannot replay healing");
            check(companion.npcRegenerationDeadlineMs() == late + 3_000L, "late visit rearms from now");

            final int maxHp = companion.getMaxHp();
            final int maxMp = companion.getMaxMp();
            companion.setCurrentHp(maxHp);
            companion.setCurrentMp(maxMp - 1);
            master.sendAttempts.set(0);
            companion.tickRegeneration(late + 3_000L);
            vitals(companion, maxHp, maxMp, "full HP allows MP regeneration");
            check(master.sendAttempts.get() == 0, "MP-only tick skips HP notification");

            companion.setCurrentHp(maxHp - 2);
            master.sendAttempts.set(0);
            companion.tickRegeneration(late + 6_000L);
            vitals(companion, maxHp, maxMp, "HP clamps while MP is already full");
            check(master.sendAttempts.get() > 0, "HP change still requests notification");
            master.sendAttempts.set(0);
            companion.tickRegeneration(late + 9_000L);
            check(master.sendAttempts.get() == 0, "full resources skip notification");
        });
    }

    private static void verifyTemplateLanes() throws Exception {
        CompanionSettings.REGENERATION_TICK_SECONDS = 3;
        for (int lanes = 0; lanes < 4; lanes++) {
            final int hp = (lanes & 1) != 0 ? 6 : 0;
            final int mp = (lanes & 2) != 0 ? 4 : 0;
            final L1Npc template = template(hp, mp);
            verifyLaneResult(companion(template, new CountingMaster()), hp + HP_ADD, mp + 1);

            final L1MonsterInstance monster = new L1MonsterInstance(template);
            monster.setId(nextId++);
            verifyLaneResult(monster, hp, mp);
        }
    }

    private static void verifyLaneResult(L1NpcInstance npc, int hp, int mp) throws Exception {
        withRegistered(npc, () -> {
            check((npc.npcRegenerationDeadlineMs() > 0L) == (hp > 0 || mp > 0),
                    "an active lane determines whether the NPC is scheduled");
            npc.setCurrentHp(10);
            npc.setCurrentMp(10);
            npc.tickRegeneration(System.currentTimeMillis() + LONG_DELAY);
            vitals(npc, 10 + hp, 10 + mp, "each present lane applies once");
        });
    }

    private static void verifyIdentityAndLifecycle() throws Exception {
        final CountingMaster master = new CountingMaster();
        final L1CompanionInstance companion = companion(template(0, 0), master);
        final L1CompanionInstance replacement = companion(template(0, 0), master);
        replacement.setId(companion.getId());
        companion.StartRegeneration();
        check(companion.npcRegenerationDeadlineMs() == 0L, "unregistered companion stays unarmed");
        withRegistered(companion, () -> {
            final CWorld world = CWorld.getInstance();
            final long oldIdentity = world.smartIdOf(companion);
            final long oldDeadline = companion.npcRegenerationDeadlineMs();
            companion.setCurrentHp(10);
            companion.setCurrentMp(10);
            companion.tickRegeneration(oldDeadline);
            companion.setDead(true);
            check(companion.npcRegenerationDeadlineMs() == 0L, "death disarms every lane");
            companion.tickRegeneration(oldDeadline + LONG_DELAY);
            vitals(companion, 10 + HP_ADD, 11, "dead companion cannot heal");
            companion.setDead(false);
            check(companion.npcRegenerationDeadlineMs() > 0L, "new life rearms the extra lane");
            companion.setCurrentHp(0);
            companion.tickRegeneration(companion.npcRegenerationDeadlineMs());
            vitals(companion, 0, 11, "zero-HP companion cannot recover either resource");
            companion.setCurrentHp(10);
            companion.setDeathProcessing(true);
            companion.tickRegeneration(companion.npcRegenerationDeadlineMs());
            vitals(companion, 10, 11, "death settlement suppresses regeneration");
            companion.setDeathProcessing(false);

            companion.set_master(null);
            companion.tickRegeneration(System.currentTimeMillis() + LONG_DELAY);
            vitals(companion, 10, 11, "companion without a master does not recover");
            companion.set_master(master);
            master.loggingOut = true;
            companion.tickRegeneration(companion.npcRegenerationDeadlineMs());
            vitals(companion, 10, 11, "logout suppresses recovery before world removal");
            master.loggingOut = false;

            world.removeObject(companion);
            check(companion.npcRegenerationDeadlineMs() == 0L, "removal clears the world deadline");
            world.storeObject(companion);
            final long newIdentity = world.smartIdOf(companion);
            check(newIdentity != oldIdentity && companion.npcRegenerationDeadlineMs() > 0L,
                    "re-registration installs a new identity and deadline");

            world.storeObject(replacement);
            try {
                check(world.findObjectBySmartId(newIdentity) == null, "prior identity invalidated by replacement");
                check(companion.npcRegenerationDeadlineMs() == 0L, "replacement disarms old companion");
                companion.tickRegeneration(System.currentTimeMillis() + LONG_DELAY);
                vitals(companion, 10, 11, "retired identity cannot heal");
                replacement.setCurrentHp(10);
                replacement.setCurrentMp(10);
                replacement._destroyed = true;
                replacement.tickRegeneration(System.currentTimeMillis() + LONG_DELAY);
                vitals(replacement, 10, 10, "destroyed actor cannot heal");
            } finally {
                world.removeObject(replacement);
            }
        });
    }

    private static void verifyHpCallback() throws Exception {
        final L1Npc afterMorph = template(0, 2);
        final L1NpcInstance npc = new L1NpcInstance(template(6, 4)) {
            @Override
            protected void onNpcAtomicHpChanged(int hp) {
                transform(afterMorph);
                setCurrentMp(10);
            }
        };
        npc.setId(nextId++);
        withRegistered(npc, () -> {
            npc.setCurrentHp(10);
            npc.setCurrentMp(5);
            npc.tickRegeneration(System.currentTimeMillis() + LONG_DELAY);
            check(npc.getNpcTemplate() == afterMorph, "HP callback triggered the production morph");
            check(npc.getCurrentMp() == 10, "morph aborts MP recovery from the old template");
            npc.tickRegeneration(npc.npcRegenerationDeadlineMs());
            check(npc.getCurrentMp() == 12, "morph rearms its new MP lane");
        });

        final CountingMaster master = new CountingMaster();
        final L1CompanionInstance companion = companion(template(0, 0), master);
        withRegistered(companion, () -> {
            companion.setCurrentHp(10);
            companion.setCurrentMp(10);
            master.onSend = () -> {
                companion.StopRegeneration();
                companion.StartRegeneration();
            };
            companion.tickRegeneration(companion.npcRegenerationDeadlineMs());
            vitals(companion, 10 + HP_ADD, 10, "old companion tick cannot apply MP after an HP callback rearms it");
            check(companion.npcRegenerationDeadlineMs() > 0L, "callback leaves a new companion deadline");
        });
    }

    private static void verifyCombatCompetition() throws Exception {
        final L1CompanionInstance companion = companion(template(0, 0), new CountingMaster());
        final L1EffectInstance attacker = new L1EffectInstance(null);
        try (var executor = Executors.newSingleThreadExecutor()) {
            withRegistered(companion, () -> {
                for (int attempt = 0; attempt < 200; attempt++) {
                    companion.setCurrentHp(30);
                    companion.setCurrentMp(30);
                    final var start = new CountDownLatch(1);
                    final var damage = executor.submit(() -> {
                        start.await();
                        companion.receiveDamage(attacker, 2);
                        companion.changeNpcMp(-2);
                        return null;
                    });
                    start.countDown();
                    companion.tickRegeneration(companion.npcRegenerationDeadlineMs());
                    damage.get(5, TimeUnit.SECONDS);
                    vitals(companion, 30 + HP_ADD - 2, 29, "concurrent attack and drain compose with recovery");
                }
            });
        }
    }

    private static void verifyConfigurationBounds() throws Exception {
        for (int seconds : new int[] {0, -22, Integer.MAX_VALUE}) {
            CompanionSettings.REGENERATION_TICK_SECONDS = seconds;
            final long interval = Math.max(1, seconds) * 1_000L;
            final L1CompanionInstance companion = companion(template(0, 0), new CountingMaster());
            withRegistered(companion, () -> {
                final long first = companion.npcRegenerationDeadlineMs();
                check(first > 0L && first <= System.currentTimeMillis() + interval, "configuration has finite first deadline");
                companion.setCurrentHp(10);
                companion.setCurrentMp(10);
                companion.tickRegeneration(first);
                vitals(companion, 10 + HP_ADD, 11, "configuration boundary ticks once");
                check(companion.npcRegenerationDeadlineMs() == first + interval,
                        "invalid interval falls back to one second and large interval does not overflow");
            });
        }
    }

    private static void verifyWheel() throws Exception {
        CompanionSettings.REGENERATION_TICK_SECONDS = 1;
        final CWorld world = CWorld.getInstance();
        final CountingMaster master = new CountingMaster();
        final L1Npc companionTemplate = template(0, 0);
        final L1Npc monsterTemplate = template(6, 4);
        final var actors = new ArrayList<L1NpcInstance>();
        try {
            for (int i = 0; i < 256; i++) {
                final L1NpcInstance actor = i % 2 == 0 ? companion(companionTemplate, master)
                        : new L1MonsterInstance(monsterTemplate);
                if (actor.getId() == 0) actor.setId(nextId++);
                actor.setCurrentHp(10);
                actor.setCurrentMp(10);
                actors.add(actor);
                world.storeObject(actor);
            }
            await(() -> actors.stream().allMatch(actor -> actor.getCurrentHp() > 10 && actor.getCurrentMp() > 10),
                    "wheel delivers template and extra-only healing with combat AI off");
        } finally {
            for (L1NpcInstance actor : actors) world.removeObject(actor);
        }
    }

    private static void withRegistered(L1NpcInstance npc, CheckedRunnable test) throws Exception {
        final var completion = new CompletableFuture<Void>();
        final CNPCServer owner = CNPCServer.getInstance();
        check(owner.postNpcWheelTask(npc, new CIOThreadCallback.WheelTask() {
            @Override public boolean isCancelled() { return false; }
            @Override public void run() {
                final CWorld world = CWorld.getInstance();
                try {
                    check(owner.isOwnerThread(npc), "fixture task runs on the actual NPC owner");
                    try {
                        world.storeObject(npc);
                        test.run();
                    } finally {
                        world.removeObject(npc);
                    }
                    completion.complete(null);
                } catch (Throwable failure) {
                    completion.completeExceptionally(failure);
                }
            }
        }), "owner accepted fixture task");
        completion.get(5, TimeUnit.SECONDS);
    }

    private static L1CompanionInstance companion(L1Npc template, L1PcInstance master) throws Exception {
        final L1CompanionInstance companion = constructor(L1CompanionInstance.class).newInstance();
        final Method copy = L1NpcInstance.class.getDeclaredMethod("CopyFrom", L1Npc.class);
        copy.setAccessible(true);
        copy.invoke(companion, template);
        companion.setId(nextId++);
        field(L1CompanionInstance.class, "m_skill_effect").set(companion, CompanionSkillEffect.newInstance().add_regen_hp(4));
        field(L1CompanionInstance.class, "m_stat_effect").set(companion, constructor(CompanionStatEffect.class).newInstance().set_hpr(3));
        companion.set_master(master);
        return companion;
    }

    private static L1Npc template(int hp, int mp) {
        final L1Npc template = new L1Npc();
        template.set_npcId(nextId++);
        template.set_name("Regeneration fixture");
        template.set_nameid("Regeneration fixture");
        template.set_level(1);
        template.set_hp(100);
        template.set_mp(80);
        template.set_hprinterval(120);
        template.set_mprinterval(180);
        template.set_hpr(hp);
        template.set_mpr(mp);
        return template;
    }

    private static void installDefinitions() throws Exception {
        final Unsafe unsafe = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        final MapsTable maps = (MapsTable) unsafe.allocateInstance(MapsTable.class);
        field(MapsTable.class, "_maps").set(maps, Map.of());
        field(MapsTable.class, "_instance").set(null, maps);
        field(NpcSpeedData.class, "m_npc_speed_data").set(null, new HashMap<>());
        field(CompanionBuffInfo.class, "m_buffs").set(null, new HashMap<>());
    }

    private static void await(BooleanSupplier condition, String message) throws InterruptedException {
        final long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < limit) Thread.sleep(5);
        check(condition.getAsBoolean(), message);
    }

    private static void vitals(L1NpcInstance npc, int hp, int mp, String message) {
        check(npc.getCurrentHp() == hp && npc.getCurrentMp() == mp,
                message + ": actual HP " + npc.getCurrentHp() + ", MP " + npc.getCurrentMp()
                        + "; expected HP " + hp + ", MP " + mp);
    }

    private static <T> Constructor<T> constructor(Class<T> owner) throws Exception {
        final Constructor<T> constructor = owner.getDeclaredConstructor();
        constructor.setAccessible(true);
        return constructor;
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        final Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    @FunctionalInterface
    private interface CheckedRunnable {
        void run() throws Exception;
    }

    private static final class CountingMaster extends L1PcInstance {
        final AtomicInteger sendAttempts = new AtomicInteger();
        boolean loggingOut;
        Runnable onSend;

        @Override public boolean isLogoutStarted() {
            return loggingOut || super.isLogoutStarted();
        }

        @Override public CUserSocket getNetConnection() {
            sendAttempts.incrementAndGet();
            final Runnable callback = onSend;
            onSend = null;
            if (callback != null) callback.run();
            return null;
        }
    }
}
