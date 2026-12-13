import java.lang.instrument.Instrumentation;
import java.lang.reflect.Modifier;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.templates.CNPCClassConst;

import static l1j.server.server.model.npc.ai.CDesirePQ.*;

public final class DesireLifetimeCheck {
    static final boolean AFTER = Boolean.getBoolean("rkern.lifetime2");
    static final long NOW = 200000;
    static Instrumentation inst;
    public static void premain(String ignored, Instrumentation agent) { inst = agent; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static CMonster actor(int id) {
        var t = new CNPCClassConst();
        t.set_hp(100); t.set_level(10); t.set_name("Probe"); t.set_nameid("Probe");
        t.setImpl("CMonster");
        var npc = new CMonster(t);
        npc.setId(id);
        return npc;
    }
    static long bytes(CMonster npc) throws Exception {
        long bytes = 0;
        for (var f : CDesirePQ.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || !f.getType().isArray()) continue;
            f.setAccessible(true);
            var a = f.get(npc._desirePQ);
            if (a != null) bytes += inst.getObjectSize(a);
        }
        return bytes;
    }
    static void skill(CMonster npc, int target, int skill, float score) {
        check(addUseSkillDesire(npc, target, skill, 0, DF_ONE_TIME_METHOD, score, 18, 0, NOW));
    }
    static void replacement(CMonster npc, CMonster target) {
        skill(npc, 0, 771, -1);
        check(topState(npc, NOW) == PS_USE_SKILL && activeSkillId(npc) == 771);
        // An immediate state with no skill ID must behave like a fresh one.
        addImmediateDesire(npc, PS_USE_SKILL, target.getId(), NOW);
        check(topState(npc, NOW) == PS_USE_SKILL && activeSkillTarget(npc) == target);
        int inherited = activeSkillId(npc);
        check(inherited == (AFTER ? 0 : 771));
        System.out.println("OBSERVATION immediateReplacement skillId=" + inherited);
        check(removeUseSkillDesire(npc, target.getId(), inherited));
        check(isMoveAroundTop(npc, NOW));
        addImmediateDesire(npc, PS_USE_SKILL, target.getId(), NOW);
        check(topState(npc, NOW) == PS_USE_SKILL && activeSkillId(npc) == 0);
        clear(npc);
    }
    static void drain(CMonster npc, CMonster target) throws Exception {
        for (int i = 1; i <= 97; i++) skill(npc, 0, i, 100 + i);
        check(topState(npc, NOW) == PS_USE_SKILL && activeSkillId(npc) == 97);
        var queue = npc._desirePQ;
        long peak = bytes(npc);
        check(peak > 0);
        // A large heap must retain the last ordinary skill and the immediate attack separately.
        check(addAttackDesire(npc, target, 27, true, -1, -12.5f, -7, NOW));
        check(topAttackTarget(npc, NOW) == target);
        for (int i = 97; i >= 2; i--) check(UseSkillFinished(npc, 0, i, true));
        check(bytes(npc) == peak);
        check(UseSkillFinished(npc, 0, 1, false));
        long retained = bytes(npc);
        check(retained == (AFTER ? 0 : peak));
        System.out.printf("OBSERVATION completedSkills peakArrays=%d retainedArrays=%d%n", peak, retained);
        check(npc._desirePQ == queue && topAttackTarget(npc, NOW) == target);
        check(activeAttackFlag(npc) && activeAttackMoveType(npc) == 27);
        check(activeAttackAuxInt(npc) == -7 && activeAttackAuxFloat(npc) == -12.5f);
        check(removeAttack(npc, target) && isMoveAroundTop(npc, NOW));

        // Re-promotion must preserve the previous decay clock and custom payload.
        check(addAttackDesire(npc, target, 21, true, 6, 52, 42, NOW + 4999));
        check(topAttackTarget(npc, NOW + 4999) == target && activeAttackFlag(npc));
        check(activeAttackMoveType(npc) == 21 && activeAttackAuxFloat(npc) == 52);
        check(isMoveAroundTop(npc, NOW + 5000));
        check(bytes(npc) > 0);
        clear(npc);
    }
    static void release(CMonster npc, CMonster target) throws Exception {
        for (int mode = 0; mode < 3; mode++) {
            for (int i = 1; i <= 97; i++) {
                if (mode == 2) check(addAttackDesire(npc, actor(810000+i), 300, NOW));
                else skill(npc, mode == 0 ? 0 : target.getId(), i, 100 + i);
            }
            long peak = bytes(npc);
            if (mode == 1) target.setCurrentHp(0);
            if (mode == 2) removeAllAttack(npc);
            check(isMoveAroundTop(npc, NOW + (mode == 0 ? 5000 : 0)));
            check(bytes(npc) == (AFTER ? 0 : peak));
            target.setCurrentHp(100);
            clear(npc);
        }
        // A small repeatedly reused queue should not reallocate on every cast.
        skill(npc, 0, 1, 80);
        long small = bytes(npc);
        check(small > 0);
        for (int i = 1; i <= 30; i++) {
            check(removeUseSkillDesire(npc, 0, i));
            check(bytes(npc) == small);
            skill(npc, 0, i + 1, 80);
        }
        clear(npc);
    }
    public static void main(String[] args) {
        try {
            var npc = actor(800001);
            var target = actor(800002);
            npc._target = target;
            replacement(npc, target);
            drain(npc, target);
            release(npc, target);
            System.out.println("PASS immediate replacement, 97-skill drain, priority and payload reuse, decay, invalidation, attack purge, small-queue reuse");
        } catch (Throwable err) { err.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
