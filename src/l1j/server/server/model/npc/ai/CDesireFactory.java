package l1j.server.server.model.npc.ai;

import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.CCreature;

public final class CDesireFactory {
    private CDesireFactory() { }

    public static byte MakeMoveSuperPoint(CNPC npc) {
        return CSuperPointManager.Active() && CSuperPointManager.Find(npc) != null
                && CDesirePQ.canMoveSuperPoint(npc) ? CDesirePQ.PS_MOVE_SUPER_PT : CDesirePQ.PS_IDLE;
    }

    /**
     * CDesireFactory::MakeAttack (0x0041B520), represented by primitive
     * CDesirePQ slots rather than allocating a CDesire object per event.
     * This is the verified state/target/value registration path only.
     */
    public static boolean MakeAttack(
            final CMonster npc,
            final CCreature target,
            final float desireValue,
            final long nowMs) {
        return CDesirePQ.addAttackDesire(
                npc, target, desireValue, nowMs);
    }

    public static boolean MakeAttack(
            final CMonster npc,
            final CCreature target,
            final int moveType,
            final boolean flag,
            final float desireValue,
            final float boost,
            final int levelDifference,
            final long nowMs) {
        return CDesirePQ.addAttackDesire(npc, target, moveType,
                flag, desireValue, boost, levelDifference, nowMs);
    }

    public static boolean MakeGetItem(final CMonster npc,
            final CItem item, final float value, final long nowMs) {
        return CDesirePQ.addGetItem(npc, item, value, nowMs);
    }

    public static boolean MakeUseSkill(
            final CMonster npc,
            final int targetId,
            final int skillId,
            final int moveType,
            final int flags,
            final float desireValue,
            final float boost,
            final int extra) {

        if (npc == null || skillId <= 0 || targetId < 0
                || npc.isDead() || npc.getCurrentHp() <= 0) {
            return false;
        }
        if (targetId != 0) {
            final CCreature target = npc.getTarget() != null
                    && npc.getTarget().getId() == targetId
                    ? npc.getTarget() : null;
            // An unrelated target is resolved and checked on dispatch.
            if (target != null && (target.isDead()
                    || target.getMapId() != npc.getMapId()
                    || (target.isInvisble()
                            && !npc.getNpcTemplate().is_agrocoi()))) {
                return false;
            }
        }
        final boolean added = CDesirePQ.addUseSkillDesire(
                npc, targetId, skillId, moveType, flags,
                desireValue, boost, extra,
                System.currentTimeMillis());
        if (added) {
            CNPCServer.getInstance().wake(npc);
        }
        return added;
    }
}
