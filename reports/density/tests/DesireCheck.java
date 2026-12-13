import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.templates.CNPCClassConst;

import static l1j.server.server.model.npc.ai.CDesirePQ.*;

public final class DesireCheck {
    private static Instrumentation inst;
    private static int assertions;
    public static void premain(String args, Instrumentation in) { inst = in; }
    private static void check(boolean ok) {
        assertions++;
        if (!ok) throw new AssertionError("assertion " + assertions);
    }

    // Count only this monster's queue and its private primitive arrays.
    private static void size(String name, CMonster npc) throws Exception {
        CDesirePQ queue = npc._desirePQ;
        long bytes = inst.getObjectSize(queue);
        int arrays = 0;
        for (Field field : CDesirePQ.class.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers()) || !field.getType().isArray()) continue;
            check(field.getType().componentType().isPrimitive());
            field.setAccessible(true);
            Object array = field.get(queue);
            if (array != null) {
                bytes += inst.getObjectSize(array);
                arrays++;
            }
        }
        System.out.printf("SIZE %s bytes=%d arrays=%d%n", name, bytes, arrays);
    }

    private static CMonster actor(int id) {
        var template = new CNPCClassConst();
        template.set_hp(100);
        template.set_level(10);
        template.set_name("AI test");
        template.set_nameid("AI test");
        template.setImpl("CMonster");
        var actor = new CMonster(template);
        actor.setId(id);
        return actor;
    }

    private static final long NOW = 100_000L;
    private static void add(CMonster actor, int target, int id, float priority, int flags) {
        check(addUseSkillDesire(actor, target, id, Integer.MAX_VALUE - id, flags,
                priority, id * 2.75f, Integer.MIN_VALUE + id, NOW));
    }
    private static void selected(CMonster actor, int target, int id) {
        check(topState(actor, NOW) == PS_USE_SKILL);
        check(activeSkillId(actor) == id && activeSkillTargetId(actor) == target);
    }

    public static void main(String[] args) throws Exception {
        var actor = actor(41);
        var target = actor(42);
        actor._target = target;
        check(!addUseSkillDesire(actor, 0, 0, 0, 0, 1, 1, 1, NOW));
        check(!addUseSkillDesire(actor, -1, 1, 0, 0, 1, 1, 1, NOW));
        check(!addUseSkillDesire(actor, 0, 1, 0, 0, Float.NaN, 1, 1, NOW));
        check(!addUseSkillDesire(actor, 0, 1, 0, 0, -1, Float.POSITIVE_INFINITY, 1, NOW));
        check(!isActive(actor));
        onNoDesire(actor, NOW);
        check(isMoveAroundTop(actor, NOW));
        size("roaming", actor);
        add(actor, 0, 5, -1, DF_ONE_TIME_METHOD);
        selected(actor, 0, 5);
        size("immediate", actor);
        check(UseSkillFinished(actor, 0, 5, true));
        check(isMoveAroundTop(actor, NOW));
        add(actor, 42, 6, 30, DF_ONE_TIME_METHOD);
        selected(actor, 42, 6);
        check(activeSkillTarget(actor) == target);
        size("oneSkill", actor);
        add(actor, 0, 6, 25, 0);
        add(actor, 0, 6, 8, DF_ONE_TIME_METHOD);
        selected(actor, 0, 6);
        check(activeSkillTarget(actor) == actor);
        check(UseSkillFinished(actor, 0, 6, false));
        selected(actor, 0, 6);
        add(actor, 42, 9, -1, 0);
        selected(actor, 42, 9);
        check(removeUseSkillDesire(actor, 42, 9));
        selected(actor, 0, 6);
        check(UseSkillFinished(actor, 0, 6, true));
        selected(actor, 42, 6);
        check(UseSkillFinished(actor, 42, 6, false));
        check(!removeUseSkillDesire(actor, 42, 6));
        check(isMoveAroundTop(actor, NOW));

        // Rebuild and drain a heap above 50 entries, retaining the attack payload.
        check(addAttackDesire(actor, target, 3, true, 12, 9.5f, -6, NOW));
        for (int i = 1; i <= 97; i++) add(actor, 0, i, 100 + i, (i & 1) == 0 ? DF_ONE_TIME_METHOD : 0);
        size("mixed97", actor);
        for (int i = 97; i > 0; i--) {
            selected(actor, 0, i);
            check(UseSkillFinished(actor, 0, i, false));
            check(removeUseSkillDesire(actor, 0, i) == ((i & 1) != 0));
        }
        check(topState(actor, NOW) == PS_ATTACK && activeAttackMoveType(actor) == 3);
        check(activeAttackFlag(actor) && activeAttackAuxInt(actor) == -6 && activeAttackAuxFloat(actor) == 9.5f);
        clear(actor);
        check(!isActive(actor));
        add(actor, 0, 1, 60000, 0);
        selected(actor, 0, 1);
        check(topState(actor, NOW + 4999) == PS_USE_SKILL);
        check(topState(actor, NOW + 5000) == PS_MOVE_AROUND);
        clear(actor);

        var rng = new Random(0x3517);
        var hash = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), hash));
        for (int i = 0; i < 5000; i++) {
            int id = 1 + rng.nextInt(110);
            int dest = rng.nextBoolean() ? 0 : 42;
            long now = NOW + i * 17L;
            out.writeBoolean(switch (rng.nextInt(5)) {
                case 0 -> removeUseSkillDesire(actor, dest, id);
                case 1 -> UseSkillFinished(actor, dest, id, rng.nextBoolean());
                default -> addUseSkillDesire(actor, dest, id, rng.nextInt(), rng.nextInt(),
                        i % 17 == 0 ? -1 : rng.nextInt(300000), rng.nextFloat(), rng.nextInt(), now);
            });
            out.writeByte(topState(actor, now));
            out.writeInt(activeSkillId(actor));
            out.writeInt(activeSkillTargetId(actor));
        }
        System.out.println("PASS roaming, immediate, validation, merge, finish, attack, decay, 97 skills, 5000 events SHA256="
                + HexFormat.of().formatHex(hash.digest()));
    }
}
