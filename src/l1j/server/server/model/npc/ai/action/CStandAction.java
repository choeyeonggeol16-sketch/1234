// NPC가 제자리에 머물거나 경비 위치를 지키는 동작을 처리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CCastleGuard;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CNPC;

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

    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_STAND);

        onStart(creature);
    }

    public static void onStart(final CNPC creature) {
        if (creature == null) {
            return;
        }
    }

    public static byte onTick(final CNPC creature) {
        if (creature == null) {
            return CNpcController.RESULT_INVALID;
        }

        if (isGuard(creature)) {
            if (creature.getTarget() != null) {
                if (canInterruptGuardStand(creature)) {
                    return CNpcController.RESULT_DONE;
                }
                CNpcController.sleep(creature, GUARD_RETRY_MS);
                return CNpcController.RESULT_RUNNING;
            }
            if (creature.isMovable() && !atHome(creature)) {
                CNpcController.sleep(creature, GUARD_RETRY_MS);
                return CNpcController.RESULT_DONE;
            }
            if (!CWorld.getInstance().hasRecognizePlayerFast(creature)) {
                return CNpcController.RESULT_DONE;
            }
            CNpcController.sleep(creature, GUARD_IDLE_MS);
            return CNpcController.RESULT_RUNNING;
        }
        return CNpcController.RESULT_DONE;
    }

    public static void onEnd(
            final CNPC creature,
            final byte result) {
        CNpcActionEnd.resumePending(creature, result);
    }
}
