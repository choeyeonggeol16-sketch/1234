package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;

public final class CEscapeAction {

    private CEscapeAction() {
    }

    /**
     * action 진입.
     * current action을 ESCAPE로 바꾸고 시작 hook을 한 번 실행한다.
     */
    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_ESCAPE);

        onStart(creature);
    }

    /**
     * action 시작 시 한 번만 호출된다.
     *
     * 이전 추격에서 남은 blocked 상태는 도망 action과 무관하므로 제거한다.
     */
    public static void onStart(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcMoveToTargetAction.clearBlocked(creature);
    }

    /**
     * 한 번의 도망 action tick.
     *
     * RUNNING : 도망 이동을 수행함
     * DONE    : 충분히 멀어져 action 종료
     * INVALID : target/action 전제가 깨짐
     */
    public static byte onTick(
            final CNPC creature,
            final CCreature target) {
        return dFlee.dFlee(creature, target);
    }

    /** Native dFleeEx variant for distance-constrained NPC actions. */
    public static byte onTickEx(
            final CNPC creature,
            final CCreature target,
            final int fleeDistanceTiles) {
        return dFlee.dFleeEx(creature, target, fleeDistanceTiles);
    }

    /**
     * action 종료 처리.
     *
     * DONE/INVALID 모두 현재 타겟을 정리하고 다음 판단으로 넘긴다.
     */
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
