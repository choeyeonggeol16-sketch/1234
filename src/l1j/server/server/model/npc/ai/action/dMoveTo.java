// 지정한 좌표로의 이동 요청과 출발 지점으로의 복귀를 처리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.Config;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.ai.core.PathNodeWorld;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.npc.ai.CNPCEvent;
import l1j.server.server.model.npc.ai.CNPCServer;

public final class dMoveTo {
    private static final long NEXT_MS = 1_000L;
    private static final long TELEPORT_MS = 3_000L;
    private static final long TELEPORT_DISTANCE_SQ = 82L * 82L;
    private static final int PATH_FAIL_TELEPORT = 20;
    private static final int RETURN_WALK = -1;
    private static final int RETURN_TELEPORT = -2;
    private static final int RETURN_RETRY_LIMIT = 10;

    private dMoveTo() {
    }

    public static boolean request(
            final CNPC npc,
            final int x,
            final int y) {
        if (isReturningHome(npc)) {
            return false;
        }
        return request(npc, x, y, 0);
    }

    private static boolean request(
            final CNPC npc, final int x, final int y,
            final int targetId) {
        if (npc == null
                || !CNPCServer.getInstance().isOwnerThread(npc)
                || !npc.aiEngineIsRunning()
                || !validDestination(npc, x, y)) {
            return false;
        }
        npc._scriptMoveMapId = npc.getMapId();
        npc._scriptMoveGoalXY = SetMoving.pack(x, y);
        npc._scriptMoveTargetId = targetId;
        npc._scriptMoveStopDistance = 0;
        npc._pathFindFailCount = 0;
        CNpcMoveAction.invalidatePath(npc);
        CNpcController.submit(npc, CNpcController.ACTION_MOVE_TO_POINT);
        if (targetId < 0 && isReturningHome(npc)
                && CNpcController.currentAction(npc)
                        != CNpcController.ACTION_MOVE_TO_POINT) {
            CNpcMoveAction.clearScriptMove(npc);
            return false;
        }
        return true;
    }

    public static boolean isReturningHome(final CNPC npc) {
        if (!(npc instanceof CMonster)) return false;
        final int mode = npc._scriptMoveTargetId;
        return mode == RETURN_WALK || mode == RETURN_TELEPORT;
    }

    public static boolean ReturnStartPoint(final CNPC npc) {
        if (!(npc instanceof CMonster)
                || !CNPCServer.getInstance().isOwnerThread(npc)
                || !npc.aiEngineIsRunning() || npc.isDestroyed()
                || npc.isDead() || npc.getCurrentHp() <= 0
                || isReturningHome(npc)) {
            return false;
        }

        final int configured = npc.getMovementDistance();
        final int radius = configured > 0 ? configured
                : (npc.getMaxHp() >= 100000 ? Config.Boss_Location : Config.Npc_Location);
        final int x = npc.getHomeX();
        final int y = npc.getHomeY();
        if (radius <= 0 || npc.getLineDistance(x, y) <= radius) {
            return false;
        }
        final CMap map = npc.getMap();
        if (map == null) return false;
        if (!map.isInMap(x, y)) {
            npc.setHomeX(npc.getX());
            npc.setHomeY(npc.getY());
            return false;
        }
        if (!validDestination(npc, x, y)) return false;

        final boolean reachable = npc.isMovable()
                && PathNodeWorld.moveStraight(map, npc.getX(), npc.getY(), x, y)
                && PathNodeWorld.moveStraight(map, x, y, npc.getX(), npc.getY());

        synchronized (npc) {
            if (!CNPCServer.getInstance().isRunning() || !npc.aiEngineIsRunning()
                    || npc.isDestroyed() || npc.isDead() || npc.getCurrentHp() <= 0
                    || npc.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE
                    || npc.getMap() != map || isReturningHome(npc)
                    || !validDestination(npc, x, y)) return false;
            CNpcController.think(npc);
            npc.allTargetClear();
            npc.npcChaseRetargetConsume();
            npc.setFirstAttack(false);
            CNPCEvent.ReleaseChain(npc.TakeNpcEvents());

            if (!request(npc, x, y, reachable ? RETURN_WALK : RETURN_TELEPORT)) {
                return false;
            }
            if (npc.applyNpcHpDelta(npc.getMaxHp()) <= 0
                    || npc.isDead() || npc.isDestroyed()) return true;
            npc.setCurrentMp(npc.getMaxMp());
            return true;
        }
    }

    static byte onTick(final CNPC npc) {
        if (npc == null || npc._scriptMoveMapId != npc.getMapId()) {
            return CNpcController.RESULT_INVALID;
        }
        final int x = SetMoving.unpackX(npc._scriptMoveGoalXY);
        final int y = SetMoving.unpackY(npc._scriptMoveGoalXY);
        if (npc._scriptMoveTargetId == RETURN_WALK
                && (!npc.isMovable() || !validDestination(npc, x, y))) {
            npc._scriptMoveTargetId = RETURN_TELEPORT;
            npc._pathFindFailCount = 0;
        }
        if (npc._scriptMoveTargetId == RETURN_TELEPORT) {
            if (npc.isDestroyed() || npc.isDead() || npc.getCurrentHp() <= 0) {
                return CNpcController.RESULT_INVALID;
            }
            if (npc.getX() == x && npc.getY() == y) {
                return CNpcController.RESULT_DONE;
            }
            if (teleportIfFree(npc, x, y)) {
                npc._pathFindFailCount = 0;
                return CNpcController.RESULT_DONE;
            }
            if (++npc._pathFindFailCount >= RETURN_RETRY_LIMIT) {
                npc.setHomeX(npc.getX());
                npc.setHomeY(npc.getY());
                return CNpcController.RESULT_INVALID;
            }
            CNpcController.sleep(npc, NEXT_MS);
            return CNpcController.RESULT_RUNNING;
        }
        return dMoveTo(npc, x, y);
    }

    public static byte dMoveTo(
            final CNPC npc,
            final int x,
            final int y) {
        if (npc == null || npc.isDestroyed()
                || npc.isDead() || npc.getCurrentHp() <= 0
                || !validDestination(npc, x, y)) {
            return CNpcController.RESULT_INVALID;
        }

        final long dx = (long) x - npc.getX();
        final long dy = (long) y - npc.getY();
        final long distanceSq = dx * dx + dy * dy;

        if (distanceSq == 0L) {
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

        final boolean returning = isReturningHome(npc);
        if (!returning && distanceSq >= TELEPORT_DISTANCE_SQ) {
            if (teleportIfFree(npc, x, y)) {
                CNpcController.sleep(npc, TELEPORT_MS);
                npc._pathFindFailCount = 0;
                return CNpcController.RESULT_RUNNING;
            }
            CNpcController.sleep(npc, NEXT_MS);
            return CNpcController.RESULT_RUNNING;
        }

        final int dir = CNpcMoveAction.direction(npc, x, y);
        if (dir >= 0 && dir < 8) {
            if (CNpcMoveAction.moveOneStep(npc, dir)) {
                npc._pathFindFailCount = 0;
                CNpcController.sleep(npc, Math.max(NEXT_MS, npc.getSleepTime()));
                return CNpcController.RESULT_RUNNING;
            }
            if (returning && ++npc._pathFindFailCount > PATH_FAIL_TELEPORT) {
                npc._scriptMoveTargetId = RETURN_TELEPORT;
                npc._pathFindFailCount = 0;
            }
            CNpcController.sleep(npc, NEXT_MS);
            return CNpcController.RESULT_RUNNING;
        }

        if (returning) {
            if (++npc._pathFindFailCount > PATH_FAIL_TELEPORT) {
                npc._scriptMoveTargetId = RETURN_TELEPORT;
                npc._pathFindFailCount = 0;
            }
            CNpcController.sleep(npc, NEXT_MS);
            return CNpcController.RESULT_RUNNING;
        }

        if (dir == CNpcMoveAction.DIR_HARD_BLOCK) {
            if (++npc._pathFindFailCount > PATH_FAIL_TELEPORT) {
                if (teleportIfFree(npc, x, y)) {
                    npc._pathFindFailCount = 0;
                    CNpcController.sleep(npc, TELEPORT_MS);
                    return CNpcController.RESULT_RUNNING;
                }
                npc._pathFindFailCount = PATH_FAIL_TELEPORT;
            }
        } else if (dir == CNpcMoveAction.DIR_INVALID) {
            return CNpcController.RESULT_INVALID;
        }

        CNpcController.sleep(npc, NEXT_MS);
        return CNpcController.RESULT_RUNNING;
    }

    static boolean validDestination(
            final CNPC npc, final int x, final int y) {
        final CMap map = npc != null ? npc.getMap() : null;
        return map != null && map.isInMap(x, y) && map.isPassable(x, y);
    }

    static boolean isLongMove(
            final int fromX, final int fromY, final int x, final int y) {
        final long dx = (long) x - fromX;
        final long dy = (long) y - fromY;
        return dx * dx + dy * dy >= TELEPORT_DISTANCE_SQ;
    }

    private static boolean teleportIfFree(
            final CNPC npc, final int x, final int y) {
        if (!validDestination(npc, x, y)
                || !npc.TeleportToLocation(x, y, npc.getHeading(), 0)) {
            return false;
        }
        CNpcMoveAction.invalidatePath(npc);
        return true;
    }

}
