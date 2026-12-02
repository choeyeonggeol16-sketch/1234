package l1j.server.server.model.npc.ai;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

import com.sun.management.ThreadMXBean;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.templates.L1Npc;
import sun.misc.Unsafe;

/** Run with --baseline on the old classes and without arguments on the inline implementation. */
public final class DesireQueueStorageRegression {
    private static final long NOW = 10_000L;
    private static final int FIRST_ID = 921000;
    private static volatile L1MonsterInstance[] retained;
    private static volatile long result;

    public static void main(String[] args) throws Exception {
        boolean baseline = args.length == 1 && "--baseline".equals(args[0]);
        check(args.length == 0 || baseline, "expected --baseline");
        Unsafe allocator = (Unsafe) field(Unsafe.class, "theUnsafe").get(null);
        var tables = (MapsTable) allocator.allocateInstance(MapsTable.class);
        field(MapsTable.class, "_maps").set(tables, Map.of());
        field(MapsTable.class, "_instance").set(null, tables);
        L1PcInstance[] targets = targets(64);
        var template = template();
        try {
            storageAndPriority(template, targets, baseline);
            emptyAndSingle(template, targets, baseline);
            growthAndPayload(template, targets);
            exactGetItem(template);
            measure(allocator, template, targets);
            System.out.println("PASS inline/heap desire storage, immediate/ordinary selection, priority, retained payload and capacity growth");
        } finally {
            for (var target : targets) CWorld.getInstance().removeObject(target);
        }
    }

    private static void storageAndPriority(L1Npc template, L1PcInstance[] targets, boolean baseline) throws Exception {
        var monster = new L1MonsterInstance(template);
        var target = targets[0];
        check(CDesirePQ.topState(monster, NOW) == -1 && monster._desirePQ == null, "unseen NPC has no queue");
        CDesirePQ.onNoDesire(monster, NOW);
        var queue = monster._desirePQ;
        assertBacking(queue, baseline ? 4 : 0);
        check(size(queue) == 1 && CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_MOVE_AROUND,
                "default movement is a single ordinary desire");

        check(CDesirePQ.addAttackDesire(monster, target, 7, true, -1.0f, 77.0f, 9, NOW), "immediate attack");
        check(CDesirePQ.topAttackTarget(monster, NOW) == target
                && CDesirePQ.activeAttackMoveType(monster) == 7 && CDesirePQ.activeAttackFlag(monster)
                && CDesirePQ.activeAttackAuxFloat(monster) == 77.0f && CDesirePQ.activeAttackAuxInt(monster) == 9,
                "independent immediate attack retains all payload fields");
        check(CDesirePQ.removeAttack(monster, target), "immediate removed by exact key");
        check(CDesirePQ.addUseSkillDesire(monster, 0, 401, 1, 0, -1.0f, 100.0f, 2, NOW), "immediate skill");
        check(CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_USE_SKILL
                && CDesirePQ.activeSkillId(monster) == 401 && CDesirePQ.activeSkillTarget(monster) == monster,
                "immediate skill is active without ordinary heap promotion");
        check(CDesirePQ.removeUseSkillDesire(monster, 0, 401), "immediate skill removed");
        assertBacking(queue, baseline ? 4 : 0);

        CDesirePQ.addAttacked(monster, target, 0, NOW);
        assertBacking(queue, 4);
        check(size(queue) == 2 && CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_MOVE_AROUND,
                "zero is an ordinary key without beating movement");
        CDesirePQ.addAttackDesire(monster, target, 5.0f, NOW);
        check(CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_MOVE_AROUND, "equal values preserve stable heap winner");
        CDesirePQ.addAttackDesire(monster, target, 2.0f, NOW);
        check(CDesirePQ.topAttackTarget(monster, NOW) == target, "same key accumulates without a second entry");
        CDesirePQ.blockAttackForMoveAroundRing(monster, target);
        check(CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_MOVE_AROUND, "blocked heap top keeps movement fallback");
        CDesirePQ.releaseBlockedAttackGateOnly(monster, target);
        check(CDesirePQ.topAttackTarget(monster, NOW) == target, "unblocked target keeps former priority");
        check(CDesirePQ.topState(monster, NOW + 5_000L) == CDesirePQ.PS_MOVE_AROUND,
                "first decay drops attack below movement");
        check(CDesirePQ.topState(monster, NOW + 10_000L) == CDesirePQ.PS_MOVE_AROUND && size(queue) == 1,
                "second decay removes attack and preserves movement");
        assertBacking(queue, 4);
        CDesirePQ.clear(monster);
        check(monster._desirePQ == null, "clearing NPC retires promoted container");
    }

    private static void emptyAndSingle(L1Npc template, L1PcInstance[] targets, boolean baseline) throws Exception {
        var monster = new L1MonsterInstance(template);
        CDesirePQ.onNoDesire(monster, NOW);
        var queue = monster._desirePQ;
        Method removeAt = CDesirePQ.class.getDeclaredMethod("removeAt", int.class);
        removeAt.setAccessible(true);
        removeAt.invoke(queue, 0);
        check(size(queue) == 0, "an empty ordinary queue exists before refill");
        assertBacking(queue, baseline ? 4 : 0);
        CDesirePQ.onNoDesire(monster, NOW);
        check(CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_MOVE_AROUND, "empty slot refills without promotion");
        removeAt.invoke(queue, 0);

        var target = targets[0];
        check(CDesirePQ.addAttackDesire(monster, target, 2.0f, NOW), "single ordinary attack");
        assertBacking(queue, baseline ? 4 : 0);
        check(size(queue) == 1 && CDesirePQ.topAttackTarget(monster, NOW) == target, "inline ordinary attack is runnable");
        CDesirePQ.boostExecutedAttack(monster, target);
        CDesirePQ.boostExecutedAttack(monster, target);
        check(value(queue, 0) == 302.0f, "inline execution boost applies once");
        CDesirePQ.addAttackDesire(monster, targets[1], 50.0f, NOW);
        assertBacking(queue, 4);
        CDesirePQ.boostExecutedAttack(monster, target);
        check(value(queue, 0) == 302.0f && size(queue) == 2, "promotion retains boosted marker and exact value");

        CDesirePQ.clear(monster);
        CDesirePQ.onNoDesire(monster, NOW);
        queue = monster._desirePQ;
        removeAt.invoke(queue, 0);
        check(CDesirePQ.addAttackDesire(monster, target, 7, true, 20.0f, 77.0f, 9, NOW), "single custom attack");
        assertBacking(queue, 4);
        check(CDesirePQ.topAttackTarget(monster, NOW) == target && CDesirePQ.activeAttackAuxFloat(monster) == 77.0f,
                "single custom payload promotes without losing active data");
    }

    private static void growthAndPayload(L1Npc template, L1PcInstance[] targets) throws Exception {
        var monster = new L1MonsterInstance(template);
        for (int i = 0; i < targets.length; i++) {
            check(CDesirePQ.addAttackDesire(monster, targets[i], i, i == 63, i + 10.0f, i + 200.0f, -i, NOW),
                    "all distinct attack keys admitted");
        }
        var queue = monster._desirePQ;
        check(size(queue) == 65 && CDesirePQ.topAttackTarget(monster, NOW) == targets[63], "heap exceeds old size hint");
        check(CDesirePQ.activeAttackMoveType(monster) == 63 && CDesirePQ.activeAttackFlag(monster)
                && CDesirePQ.activeAttackAuxFloat(monster) == 263.0f && CDesirePQ.activeAttackAuxInt(monster) == -63,
                "growth and heap swaps retain attack payload");
        check(CDesirePQ.addUseSkillDesire(monster, 0, 402, 3, CDesirePQ.DF_ONE_TIME_METHOD,
                100_000.0f, 50.0f, 7, NOW), "ordinary skill payload");
        check(CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_USE_SKILL && CDesirePQ.activeSkillId(monster) == 402,
                "ordinary skill selection retains exact key after promotion");
        check(CDesirePQ.UseSkillFinished(monster, 0, 402, false)
                && CDesirePQ.topAttackTarget(monster, NOW) == targets[63], "one-time skill removal leaves attack winner");
    }

    private static void exactGetItem(L1Npc template) throws Exception {
        var monster = new L1MonsterInstance(template);
        var item = new L1ItemInstance();
        item.setId(FIRST_ID + 100);
        var replacement = new L1ItemInstance();
        replacement.setId(item.getId());
        check(CDesirePQ.addGetItem(monster, item, 20.0f, NOW)
                && CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_GET_ITEM, "ordinary item desire promoted and won");
        assertBacking(monster._desirePQ, 4);
        CDesirePQ.SetAsGetItem(monster, item);
        check(CDesirePQ.addGetItem(monster, replacement, 20.0f, NOW), "reuse of numeric ID adds replacement");
        CDesirePQ.RemoveGetItem(monster, item);
        check(CDesirePQ.getItemAction(monster) == item && CDesirePQ.getItemDesire(monster) == replacement,
                "retiring old identity leaves the replacement desire intact");
        CDesirePQ.RemoveGetItem(monster, replacement);
        check(CDesirePQ.topState(monster, NOW) == CDesirePQ.PS_MOVE_AROUND, "retiring current item restores movement");
    }

    private static void measure(Unsafe allocator, L1Npc template, L1PcInstance[] targets) throws InstantiationException {
        final var bean = (ThreadMXBean) ManagementFactory.getThreadMXBean();
        bean.setThreadAllocatedMemoryEnabled(true);
        long threadId = Thread.currentThread().threadId();
        for (int pass = 0; pass < 4; pass++) {
            int count = pass < 2 ? 10_000 : 66_000;
            var population = new L1MonsterInstance[count];
            for (int i = 0; i < count; i++) population[i] = (L1MonsterInstance) allocator.allocateInstance(L1MonsterInstance.class);
            long startBytes = bean.getThreadAllocatedBytes(threadId);
            for (var monster : population) CDesirePQ.onNoDesire(monster, NOW);
            long bytes = bean.getThreadAllocatedBytes(threadId) - startBytes;
            retained = population;
            if (pass >= 2) System.out.printf("idle_queues=%d idle_queue_allocated_bytes=%d bytes_per_queue=%.1f%n",
                    count, bytes, (double) bytes / count);
        }
        var idle = new L1MonsterInstance(template);
        CDesirePQ.onNoDesire(idle, NOW);
        var promoted = new L1MonsterInstance(template);
        for (int i = 0; i < 16; i++) CDesirePQ.addAttackDesire(promoted, targets[i], (float) (i + 100), NOW);
        for (int pass = 0; pass < 12; pass++) {
            final int operations = 300_000;
            long start = System.nanoTime();
            long sum = 0;
            for (int i = 0; i < operations; i++) sum += CDesirePQ.topState(idle, NOW);
            long idleNs = System.nanoTime() - start;
            start = System.nanoTime();
            for (int i = 0; i < operations; i++) sum += CDesirePQ.topAttackTarget(promoted, NOW).getId();
            long heapNs = System.nanoTime() - start;
            long bytesBefore = bean.getThreadAllocatedBytes(threadId);
            start = System.nanoTime();
            for (int i = 0; i < operations; i++) {
                CDesirePQ.addAttackDesire(promoted, targets[i & 15], 2.0f, NOW);
                sum += CDesirePQ.topAttackTarget(promoted, NOW).getId();
            }
            long mutationNs = System.nanoTime() - start;
            long mutationBytes = bean.getThreadAllocatedBytes(threadId) - bytesBefore;
            result = sum;
            if (pass >= 6) System.out.printf("trial=%d idle_ns_per_op=%.1f heap_ns_per_op=%.1f"
                            + " update_select_ns_per_op=%.1f update_select_allocated_bytes=%d trace_checksum=%d%n",
                    pass - 5, (double) idleNs / operations, (double) heapNs / operations,
                    (double) mutationNs / operations, mutationBytes, result);
        }
    }

    private static L1PcInstance[] targets(int count) {
        var targets = new L1PcInstance[count];
        for (int i = 0; i < count; i++) {
            var target = new L1PcInstance();
            target.setId(FIRST_ID + i);
            target.setName("DesireQueueFixture" + i);
            target.setMaxHp(100);
            target.setCurrentHp(100);
            CWorld.getInstance().storeObject(target);
            targets[i] = target;
        }
        return targets;
    }

    private static L1Npc template() {
        var template = new L1Npc();
        template.set_npcId(911001);
        template.set_name("Desire queue fixture");
        template.set_nameid("Desire queue fixture");
        template.set_hp(100);
        template.set_level(1);
        return template;
    }

    private static int size(CDesirePQ queue) throws Exception { return field(CDesirePQ.class, "size").getInt(queue); }

    private static float value(CDesirePQ queue, int index) throws Exception {
        float[] values = (float[]) field(CDesirePQ.class, "values").get(queue);
        return values == null ? field(CDesirePQ.class, "inlineValue").getFloat(queue) : values[index];
    }

    private static void assertBacking(CDesirePQ queue, int capacity) throws Exception {
        byte[] states = (byte[]) field(CDesirePQ.class, "states").get(queue);
        int[] targets = (int[]) field(CDesirePQ.class, "targetIds").get(queue);
        float[] values = (float[]) field(CDesirePQ.class, "values").get(queue);
        check(capacity == 0 ? states == null && targets == null && values == null
                : states.length == capacity && targets.length == capacity && values.length == capacity,
                "ordinary storage capacity " + capacity);
    }

    private static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    private static void check(boolean accepted, String message) {
        if (!accepted) throw new AssertionError(message);
    }
}
