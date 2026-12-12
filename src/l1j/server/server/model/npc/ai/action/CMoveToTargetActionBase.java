package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.CCreature;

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
}
