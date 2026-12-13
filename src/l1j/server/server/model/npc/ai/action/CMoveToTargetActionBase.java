// 대상을 향해 이동할 때 거리와 대상의 유효성, 근접 공격 위치를 확인한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;

final class CMoveToTargetActionBase {
    private CMoveToTargetActionBase() {
    }

    static int computeDistance(final CNPC creature,
                               final CCreature target) {
        final int ranged = Math.max(1, creature.getAttackRange());
        final int currentDistance = creature.getTileLineDistance(target);
        return currentDistance <= ranged
                ? Math.max(1, currentDistance - 1)
                : ranged;
    }

    static boolean validTarget(
            final CNPC creature,
            final CCreature target) {

        return creature != null
                && target != null
                && !target.isDead()
                && target.getCurrentHp() > 0
                && target.getMapId() == creature.getMapId()
                && creature.canSeeCombatTarget(target);
    }

    static boolean isUsableMeleeSlot(
            final CCreature target,
            final int x,
            final int y) {

        return target != null
                && target.getMap() != null
                && target.getMap().isPassable(x, y)
                && target.glanceCheck(x, y)
                && target.getMap().isRayTraceable(x, y, target.getX(), target.getY());
    }
}
