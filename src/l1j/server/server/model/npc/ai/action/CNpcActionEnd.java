// 현재 행동이 완료되거나 무효가 되면 보류된 NPC 행동을 재개한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.Instance.CNPC;

final class CNpcActionEnd {
    private CNpcActionEnd() {}

    static void resumePending(CNPC creature, byte result) {
        if (creature != null && (result == CNpcController.RESULT_DONE || result == CNpcController.RESULT_INVALID)) {
            CNpcController.doPendingAction(creature);
        }
    }
}
