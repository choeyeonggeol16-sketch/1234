package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CCastleGuard;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;

/**
 * 정지 상태 action.
 *
 * 객체를 생성하지 않는 stateless 구현이다.
 */
public final class CStandAction {

    private static final long GUARD_IDLE_MS = 40_000L;
    private static final long GUARD_RETRY_MS = 1_000L;

    private CStandAction() {
    }

    static boolean isGuard(final CNPC npc) {
        return npc instanceof CGuard || npc instanceof CCastleGuard;
    }

    static boolean atHome(final CNPC npc) {
        return npc.getX() == npc.getHomeX() && npc.getY() == npc.getHomeY();
    }

    static boolean canInterruptGuardStand(final CNPC npc) {
        final CCreature target = npc.getTarget();
        return target != null && (npc.isMovable() || npc.isAttackPosition(
                target, npc.getAttackRange()));
    }

    /**
     * action 진입.
     */
    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_STAND);

        onStart(creature);
    }

    /**
     * action 시작 시 한 번만 호출된다.
     * 현재는 별도 시작 상태가 없어 no-op이다.
     */
    public static void onStart(final CNPC creature) {
        if (creature == null) {
            return;
        }
    }

    /**
     * 한 번의 정지 tick.
     * 현재 서버 semantics에서는 한 tick 후 다시 상태를 평가한다.
     */
    public static byte onTick(final CNPC creature) {
        if (creature == null) {
            return CNpcController.RESULT_INVALID;
        }

        if (isGuard(creature)) {
            // guard_fixed: keep the admitted target, but never chase it.
            if (creature.getTarget() != null) {
                if (canInterruptGuardStand(creature)) {
                    return CNpcController.RESULT_DONE;
                }
                CNpcController.sleep(creature, GUARD_RETRY_MS);
                return CNpcController.RESULT_RUNNING;
            }
            if (creature.isMovable() && !atHome(creature)) {
                // A failed home request or external relocation must be retried.
                CNpcController.sleep(creature, GUARD_RETRY_MS);
                return CNpcController.RESULT_DONE;
            }
            if (!CWorld.getInstance().hasRecognizePlayerFast(creature)) {
                return CNpcController.RESULT_DONE;
            }
            // guard_stand MOVE_TO_FINISHED -> AddDoNothingDesire(40, 30).
            // Existing owner wheel provides the timed hold. An admitted combat
            // event interrupts it through CNpcAI; no extra timer is needed.
            CNpcController.sleep(creature, GUARD_IDLE_MS);
            return CNpcController.RESULT_RUNNING;
        }
        return CNpcController.RESULT_DONE;
    }

    /**
     * action 종료 처리.
     * DONE/INVALID이면 pending action 또는 THINK로 복귀한다.
     */
    public static void onEnd(
            final CNPC creature,
            final byte result) {

        if (creature == null) {
            return;
        }

        switch (result) {
        case CNpcController.RESULT_DONE:
        case CNpcController.RESULT_INVALID:
            CNpcController.doPendingAction(creature);
            return;

        case CNpcController.RESULT_RUNNING:
        case CNpcController.RESULT_BLOCKED:
        case CNpcController.RESULT_STOP:
        default:
            return;
        }
    }
}
