// NPC가 위험한 상황에서 벗어나는 행동의 시작과 종료를 처리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;

public final class CEscapeAction {

    private CEscapeAction() {
    }

    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_ESCAPE);

        onStart(creature);
    }

    public static void onStart(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcMoveToTargetAction.clearBlocked(creature);
    }

    public static byte onTick(
            final CNPC creature,
            final CCreature target) {
        return dFlee.dFlee(creature, target);
    }

    public static byte onTickEx(
            final CNPC creature,
            final CCreature target,
            final int fleeDistanceTiles) {
        return dFlee.dFleeEx(creature, target, fleeDistanceTiles);
    }

    public static void onEnd(
            final CNPC creature,
            final CCreature target,
            final byte result) {

        if (creature == null) {
            return;
        }

        switch (result) {
        case CNpcController.RESULT_DONE:
        case CNpcController.RESULT_INVALID:
            if (target != null) {
                creature.targetRemove(target);
            }
            if (CNpcController.currentAction(creature)
                    == CNpcController.ACTION_ESCAPE) {
                CNpcController.think(creature);
            }
            return;

        case CNpcController.RESULT_RUNNING:
        case CNpcController.RESULT_BLOCKED:
        case CNpcController.RESULT_STOP:
        default:
            return;
        }
    }
}
