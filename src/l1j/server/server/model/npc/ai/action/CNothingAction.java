// 수행할 일이 없는 NPC의 대기 상태를 처리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.Instance.CNPC;

public final class CNothingAction {

    private CNothingAction() {
    }

    public static void set(final CNPC creature) {
        if (creature == null) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_NOTHING);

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

        return CNpcController.RESULT_STOP;
    }

    public static void onEnd(
            final CNPC creature,
            final byte result) {

        if (creature == null) {
            return;
        }

        switch (result) {
        case CNpcController.RESULT_STOP:
            return;

        case CNpcController.RESULT_INVALID:
            CNpcController.think(creature);
            return;

        case CNpcController.RESULT_RUNNING:
        case CNpcController.RESULT_DONE:
        case CNpcController.RESULT_BLOCKED:
        default:
            return;
        }
    }
}
