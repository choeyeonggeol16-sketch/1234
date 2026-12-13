// 목표와의 거리 및 추적 범위를 확인하며 대상에게 접근한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.npc.ai.CNPCServer;

public final class dMoveToTarget {
    private static final long NEXT_MS = 1_000L;
    private static final int MAX_DISTANCE_TILES = 40;
    private static final int MAX_PATH_FAILURES = 15;

    private dMoveToTarget() {
    }

    public static boolean request(
            final CNPC npc,
            final int targetObjectId,
            final int stopDistanceTiles) {
        if (npc == null || targetObjectId <= 0
                || !CNPCServer.getInstance().isOwnerThread(npc)
                || !npc.aiEngineIsRunning()
                || dMoveTo.isReturningHome(npc)
                || stopDistanceTiles < 0) {
            return false;
        }
        final CWorldObject target =
                CWorld.getInstance().findObject(targetObjectId);
        if (!validTarget(npc, target)) {
            return false;
        }
        npc._scriptMoveMapId = npc.getMapId();
        npc._scriptMoveTargetId = targetObjectId;
        npc._scriptMoveStopDistance = stopDistanceTiles;
        npc._scriptMoveGoalXY = 0L;
        npc._pathFindFailCount = 0;
        CNpcMoveAction.invalidatePath(npc);
        CNpcController.submit(npc, CNpcController.ACTION_MOVE_TO_OBJECT);
        return true;
    }

    static byte onTick(final CNPC npc) {
        if (npc == null || npc._scriptMoveTargetId <= 0
                || npc._scriptMoveMapId != npc.getMapId()) {
            return CNpcController.RESULT_INVALID;
        }
        final CWorldObject target = CWorld.getInstance()
                .findObject(npc._scriptMoveTargetId);
        return dMoveToTarget(npc, target, npc._scriptMoveStopDistance);
    }

    public static byte dMoveToTarget(
            final CNPC npc,
            final CWorldObject target,
            final int stopDistanceTiles) {
        if (npc == null || npc.isDestroyed() || npc.isDead()
                || npc.getCurrentHp() <= 0
                || !validTarget(npc, target)) {
            return CNpcController.RESULT_INVALID;
        }

        final int x = npc.getX();
        final int y = npc.getY();
        final int tx = target.getX();
        final int ty = target.getY();
        final long dx = (long) tx - x;
        final long dy = (long) ty - y;
        if (outsideLeash(dx, dy)) {
            return CNpcController.RESULT_INVALID;
        }

        final int radius = target instanceof CCreature ? 1 : 0;
        final long required = Math.max(0L, (long) stopDistanceTiles) + radius;
        if (reached(dx, dy, required)) {
            npc._pathFindFailCount = 0;
            return CNpcController.RESULT_DONE;
        }
        if (!npc.isMovable()) {
            return CNpcController.RESULT_INVALID;
        }
        if (!CCreatureSkillMod.CanMoveNpc(npc)) {
            CNpcController.sleep(npc, NEXT_MS);
            return CNpcController.RESULT_RUNNING;
        }
        if (npc._pathFindFailCount > MAX_PATH_FAILURES) {
            return CNpcController.RESULT_INVALID;
        }

        int goalX = x + (int) (dx / 2L);
        int goalY = y + (int) (dy / 2L);
        if (goalX == x && goalY == y) {
            goalX = tx;
            goalY = ty;
        }

        final int dir = CNpcMoveAction.direction(npc, goalX, goalY);
        if (dir >= 0 && dir < 8) {
            if (CNpcMoveAction.moveOneStep(npc, dir)) {
                npc._pathFindFailCount = 0;
                CNpcController.sleep(npc, Math.max(NEXT_MS, npc.getSleepTime()));
                return CNpcController.RESULT_RUNNING;
            }
            CNpcController.sleep(npc, NEXT_MS);
            return CNpcController.RESULT_RUNNING;
        }

        if (dir == CNpcMoveAction.DIR_HARD_BLOCK
                && ++npc._pathFindFailCount > MAX_PATH_FAILURES) {
            return CNpcController.RESULT_INVALID;
        }
        if (dir == CNpcMoveAction.DIR_INVALID) {
            return CNpcController.RESULT_INVALID;
        }
        CNpcController.sleep(npc, NEXT_MS);
        return CNpcController.RESULT_RUNNING;
    }

    static boolean outsideLeash(final long dx, final long dy) {
        return dx * dx + dy * dy > (long) MAX_DISTANCE_TILES * MAX_DISTANCE_TILES;
    }

    static boolean reached(final long dx, final long dy, final long stop) {
        return Math.max(Math.abs(dx), Math.abs(dy)) <= stop;
    }

    static boolean validTarget(final CNPC npc, final CWorldObject target) {
        if (npc == null || target == null
                || target == npc
                || npc.getMapId() != target.getMapId()) {
            return false;
        }
        if (target instanceof CCreature) {
            final CCreature living = (CCreature) target;
            if (living.isDead() || living.getCurrentHp() <= 0
                    || (living.isInvisble()
                            && !npc.getNpcTemplate().is_agrocoi())) {
                return false;
            }
        }
        if (target instanceof CNPC
                && ((CNPC) target).isDestroyed()) {
            return false;
        }
        return true;
    }
}
