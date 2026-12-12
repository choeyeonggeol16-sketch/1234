package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;

public final class dFollow {
    private dFollow() {
    }

    /**
     * @return true only when following cannot continue (the previous
     *         noTarget() contract); false when following/standing normally.
     */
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

        // Preserve L1's 2-tile follow distance. A completed follow must
        // retire the cached goal so old positions cannot survive a teleport,
        // map switch, target replacement, or combat-to-follow transition.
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
        // close-range noTarget() runs repeatedly on every follower.
        // Once the previous route is retired, do not invalidate A* state
        // again on every idle tick. Only live movement needs this cleanup.
        if (hadFollowGoal
                || follower._moveTargetId != 0
                || follower._moveSide != -1
                || follower._moveCollision != 0
                || follower._pathFindFailCount != 0) {
            SetMoving.clear(follower);
        }
    }
}
