import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.ai.CDesireFactory;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.CDesirePQ.*;

public final class DesireAiCheck {
    private static final long NOW = 123456L;
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation instrumentation) { inst = instrumentation; }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    private static CMonster actor(int id) {
        var template = new CNPCClassConst();
        template.set_hp(100);
        template.set_level(10);
        template.set_name("Desire probe");
        template.set_nameid("Desire probe");
        template.setImpl("CMonster");
        var actor = new CMonster(template);
        actor.setId(id);
        return actor;
    }

    private static void measure(String name, CMonster actor, int expectedArrays) throws Exception {
        var queue = actor._desirePQ;
        long bytes = inst.getObjectSize(queue);
        int arrays = 0;
        for (var field : CDesirePQ.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || !field.getType().isArray()) continue;
            field.setAccessible(true);
            var array = field.get(queue);
            if (array != null) {
                check(field.getType().componentType().isPrimitive());
                bytes += inst.getObjectSize(array);
                arrays++;
            }
        }
        if (Boolean.getBoolean("rkern.npcai")) check(arrays == expectedArrays);
        System.out.printf("OBSERVATION %s bytes=%d arrays=%d%n", name, bytes, arrays);
    }

    private static void verify(CMonster actor, CMonster target, int move, int level, float boost, boolean force) {
        check(topAttackTarget(actor, NOW) == target);
        check(activeAttackMoveType(actor) == move && activeAttackAuxInt(actor) == level);
        check(Float.floatToRawIntBits(activeAttackAuxFloat(actor)) == Float.floatToRawIntBits(boost));
        check(activeAttackFlag(actor) == force);
    }

    private static void cast(CMonster actor, CMonster target, int id, int flags, float priority) {
        check(addUseSkillDesire(actor, target.getId(), id, 18, flags, priority, 12.5f, -16, NOW));
    }

    private static void interleave(CMonster actor, CMonster target) throws Exception {
        check(CDesireFactory.MakeAttack(actor, target, 0, true, 100, 300, 0, NOW));
        verify(actor, target, 0, 0, 300, true);
        measure("forceOnly", actor, 3);
        // A duplicate updates force and value only. The existing boost survives
        // the first skill allocation even if this attack is already boosted.
        boostExecutedAttack(actor, target);
        check(CDesireFactory.MakeAttack(actor, target, 9, false, 1, -57, 19, NOW));
        cast(actor, target, Integer.MAX_VALUE, DF_ONE_TIME_METHOD, 400);
        verify(actor, target, 0, 0, 300, false);
        boostExecutedAttack(actor, target);
        cast(actor, target, Integer.MAX_VALUE, 0, 2);
        check(topState(actor, NOW) == PS_USE_SKILL && activeSkillId(actor) == Integer.MAX_VALUE);
        check(UseSkillFinished(actor, target.getId(), Integer.MAX_VALUE, false));
        check(!removeUseSkillDesire(actor, target.getId(), Integer.MAX_VALUE));
        verify(actor, target, 0, 0, 300, false);
        check(CDesireFactory.MakeAttack(actor, target, Integer.MIN_VALUE, true, -1, -0.0f, Integer.MAX_VALUE, NOW));
        verify(actor, target, Integer.MIN_VALUE, Integer.MAX_VALUE, -0.0f, true);
        check(removeAttack(actor, target));
        verify(actor, target, 0, 0, 300, false);
        check(removeAttack(actor, target));
        check(isMoveAroundTop(actor, NOW));
        clear(actor);
    }

    private static void growAndDrain(CMonster actor, CMonster[] targets, boolean skillsFirst) throws Exception {
        for (int i = 0; i < targets.length; i++) {
            var target = targets[i];
            int flags = (i & 1) == 0 ? -1 : DF_NOT_INTERRUPTABLE;
            if (skillsFirst) cast(actor, target, 500 + i, flags, 1001 + i * 2);
            check(CDesireFactory.MakeAttack(actor, target, Integer.MAX_VALUE - i, (i & 1) == 0,
                    1000 + i * 2, i == 0 ? -0.0f : -i * 1.25f, Integer.MIN_VALUE + i, NOW));
            if (!skillsFirst) cast(actor, target, 500 + i, flags, 1001 + i * 2);
        }
        measure(skillsFirst ? "skillFirst" : "attackFirst", actor, 4);
        for (int i = targets.length - 1; i >= 0; i--) {
            var target = targets[i];
            check(topState(actor, NOW) == PS_USE_SKILL);
            check(activeSkillTarget(actor) == target && activeSkillId(actor) == 500 + i);
            check(UseSkillFinished(actor, target.getId(), 500 + i, false));
            check(removeUseSkillDesire(actor, target.getId(), 500 + i) == ((i & 1) != 0));
            verify(actor, target, Integer.MAX_VALUE - i, Integer.MIN_VALUE + i,
                    i == 0 ? -0.0f : -i * 1.25f, (i & 1) == 0);
            check(removeAttack(actor, target));
        }
        check(isMoveAroundTop(actor, NOW));
        // Reuse a slot that held both variants. Decay remains a single 5-second pass.
        check(CDesireFactory.MakeAttack(actor, targets[0], 6.0f, NOW));
        verify(actor, targets[0], 0, 0, 300, false);
        cast(actor, targets[0], 8, 0, 65000);
        check(topState(actor, NOW + 4999) == PS_USE_SKILL);
        check(topState(actor, NOW + 5000) == PS_MOVE_AROUND);
        clear(actor);
    }

    private static void allocations(CMonster actor, CMonster target) {
        var mx = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples = new long[5];
        for (int run = -3; run < samples.length; run++) {
            long first = mx.getCurrentThreadAllocatedBytes();
            for (int i = 0; i < 10000; i++) {
                clear(actor);
                check(CDesireFactory.MakeAttack(actor, target, 7, true, 30, 14.5f, -1, NOW));
                cast(actor, target, 91, DF_ONE_TIME_METHOD, 48);
                check(topState(actor, NOW) == PS_USE_SKILL);
            }
            if (run >= 0) samples[run] = mx.getCurrentThreadAllocatedBytes() - first;
        }
        Arrays.sort(samples);
        System.out.printf("OBSERVATION mixedQueues bytes=%d cycles=10000 samples=%s%n", samples[2], Arrays.toString(samples));
        clear(actor);
    }

    private static void exercise() throws Exception {
        var actor = actor(780000);
        var targets = new CMonster[65];
        var world = CWorld.getInstance();
        for (int i = 0; i < targets.length; i++) {
            targets[i] = actor(780001 + i);
            world.storeObject(targets[i]);
        }
        actor._target = targets[0];
        try {
            interleave(actor, targets[0]);
            growAndDrain(actor, targets, true);
            growAndDrain(actor, targets, false);
            allocations(actor, targets[0]);
        } finally {
            clear(actor);
            for (var target : targets) world.removeObject(target);
        }
        System.out.println("PASS duplicate force, default boost, immediate override, 65 attack/skill pairs in both orders, slot reuse and decay");
    }

    public static void main(String[] args) {
        try { exercise(); } catch (Throwable error) { error.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
