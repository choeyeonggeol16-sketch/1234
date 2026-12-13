// NPC의 아이템 획득 요청과 획득 완료 처리를 연결한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;

public final class dGetItem {
    private static final long FINISHED_MS = 1_000L;
    private static final long FAILED_MS = 500L;

    private dGetItem() {
    }

    public static byte dGetItem(
            final CNPC creature,
            final CItem capturedItem) {
        if (creature == null) {
            return CNpcController.RESULT_INVALID;
        }
        if (capturedItem == null
                || CNpcGetItemAction.targetItem(creature) != capturedItem) {
            return CNpcController.RESULT_DONE;
        }
        if (creature.isDead() || creature.getCurrentHp() <= 0) {
            CNpcGetItemAction.retireItem(creature, capturedItem);
            return CNpcController.RESULT_INVALID;
        }
        if (!CNpcGetItemAction.isValidTargetItem(creature, capturedItem)) {
            GetItemFinished(creature, capturedItem, null);
            return CNpcController.RESULT_DONE;
        }

        creature.onTargetItem();

        return CNpcGetItemAction.targetItem(creature) == capturedItem
                ? CNpcController.RESULT_RUNNING
                : CNpcController.RESULT_DONE;
    }

    public static void GetItemFinished(
            final CNPC creature,
            final CItem requested,
            final CItem transferred) {
        GetItemFinished(creature, requested, transferred,
                transferred != null ? transferred.getCount() : 0);
    }

    public static void GetItemFinished(
            final CNPC creature,
            final CItem requested,
            final CItem transferred,
            final int acquiredCount) {
        if (creature == null) return;
        try {
            if (transferred != null) {
                creature.onGetItem(transferred, acquiredCount);
            }
        } finally {
            if (requested != null) CNpcGetItemAction.retireItem(creature, requested);
            CNpcController.sleep(creature,
                    transferred == null ? FAILED_MS : FINISHED_MS);
        }
    }
}
