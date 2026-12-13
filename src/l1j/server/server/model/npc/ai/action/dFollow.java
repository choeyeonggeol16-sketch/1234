// NPC가 지정된 대상을 따라가도록 하고 추종이 끝나면 상태를 정리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;

public final class dFollow {
    private dFollow() {
    }

    public static boolean follow(
            final CNPC follower,
            final CCreature master) {

        if (follower == null) {
            return true;
        }
        if (master == null) {
            clear(follower);
            return true;
        }

        if (follower.getMapId() != master.getMapId()
                || follower.getMap() == null) {
            clear(follower);
            return true;
        }

        if (follower.getTileLineDistance(master)
                <= CNpcMoveAction.FOLLOW_RADIUS) {
            clear(follower);
            return false;
        }

        return CNpcMoveAction.followPosition(follower, master);
    }

    public static void clear(final CNPC follower) {
        if (follower == null) return;
        final boolean hadFollowGoal =
                CNpcMoveAction.clearGoalAndReport(follower);
        SetMoving.clearProgress(follower);
        if (hadFollowGoal
                || follower._moveTargetId != 0
                || follower._moveSide != -1
                || follower._moveCollision != 0
                || follower._pathFindFailCount != 0) {
            SetMoving.clear(follower);
        }
    }
}
