// NPC가 주변에서 임의의 목적지를 정하고 배회하도록 한다.
package l1j.server.server.model.npc.ai.action;

import java.util.Random;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.ai.core.PathFinder;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.npc.ai.AstarProvider;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.shared.GameRandom;

public final class CMoveAroundAction {

    private static final long REST_DELAY_MS = 6_000L;
    private static final long BLOCKED_RETRY_MS = 300L;

    private static final int MIN_MOVE_DISTANCE = 3;
    private static final int MAX_MOVE_DISTANCE = 6;
    private static final int DESTINATION_ATTEMPTS = 12;

    private static final byte WAIT_NONE  = 0;
    private static final byte WAIT_REST  = 1;
    private static final byte WAIT_RETRY = 2;

    private static final double TWO_PI =
            Math.PI * 2.0d;

    private static final int[] DX =
            { 0, 1, 1, 1, 0, -1, -1, -1 };

    private static final int[] DY =
            { -1, -1, 0, 1, 1, 1, 0, -1 };

    private static final WorldCollisionHash COLLISION =
            WorldCollisionHash.getInstance();

    private CMoveAroundAction() {
    }

    public static void set(
            final CNPC creature) {

        if (creature == null
                || CNpcController.currentAction(creature)
                        == CNpcController.ACTION_MOVE_AROUND_NATIVE) {
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_MOVE_AROUND_NATIVE);

        onStart(creature);
    }

    public static void onStart(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        SetMoving.clear(creature);
        CNpcMoveToTargetWaitAction.clear(creature);
        clearDestination(creature);

        if (creature instanceof CMonster) {
            final CMonster monster =
                    (CMonster) creature;

            monster._desireMoveAroundDecisionAtMs = 0L;
            monster._desireMoveAroundWaitKind = WAIT_NONE;
            monster._desireMoveAroundCounter = 0;
        }
    }

    public static byte onTick(
            final CNPC creature) {

        if (!(creature instanceof CMonster)) {
            return CNpcController.RESULT_DONE;
        }

        final CMonster monster =
                (CMonster) creature;

        final long now =
                System.currentTimeMillis();

        if (CNpcGetItemAction.prepareMonsterItem(monster, now)) {
            clearRuntime(monster);
            return CNpcController.RESULT_DONE;
        }

        if (!CDesirePQ.isActive(monster)
                || !CDesirePQ.isMoveAroundTop(
                        monster,
                        now)) {

            clearRuntime(monster);
            return CNpcController.RESULT_DONE;
        }

        if (CDesirePQ.hasBlockedAttack(monster)) {
            final int generation = monster.npcActionGeneration();
            final byte recovery = tryResumeBlockedAttack(monster);
            if (!ownsWander(monster, generation)) return CNpcController.RESULT_RUNNING;
            if (recovery != CNpcController.RESULT_BLOCKED) return recovery;
        }

        if (hasDestination(monster)) {
            return moveToStoredDestination(
                    monster,
                    now);
        }

        final long decisionAt =
                monster._desireMoveAroundDecisionAtMs;

        if (decisionAt > now) {
            long sleep = decisionAt - now;

            if (monster._desireMoveAroundWaitKind == WAIT_REST
                    && CDesirePQ.hasBlockedAttack(monster)
                    && sleep > BLOCKED_RETRY_MS) {

                sleep = BLOCKED_RETRY_MS;
            }

            CNpcController.sleep(
                    monster,
                    sleep);

            return CNpcController.RESULT_RUNNING;
        }

        monster._desireMoveAroundDecisionAtMs = 0L;
        monster._desireMoveAroundWaitKind = WAIT_NONE;

        return startRandomMove(
                monster,
                now);
    }

    private static byte startRandomMove(
            final CMonster monster,
            final long now) {

        final int generation = monster.npcActionGeneration();
        final var terrain = monster.getMap();
        for (int attempt = 0;
             attempt < DESTINATION_ATTEMPTS;
             attempt++) {

            if (!chooseRandomDestination(
                    monster,
                    GameRandom.current())) {

                continue;
            }

            final int beforeX = monster.getX();
            final int beforeY = monster.getY();

            final byte move =
                    SetMoving.tickToPoint(
                            monster,
                            monster._desireMoveAroundTargetX,
                            monster._desireMoveAroundTargetY);

            if (!ownsWander(monster, generation)) return CNpcController.RESULT_RUNNING;
            if (monster.getMap() != terrain) {
                clearRuntime(monster);
                return CNpcController.RESULT_RUNNING;
            }
            if (move == SetMoving.RUNNING
                    || monster.getX() != beforeX || monster.getY() != beforeY) {
                return afterRunningStep(
                        monster,
                        beforeX,
                        beforeY,
                        now);
            }

            if (move == SetMoving.AT_DISTANCE) {
                clearDestination(monster);
                return restAfterMove(
                        monster,
                        now);
            }

            clearDestination(monster);
            SetMoving.clear(monster);
        }

        scheduleDecision(
                monster,
                now,
                BLOCKED_RETRY_MS,
                WAIT_RETRY);

        return CNpcController.RESULT_RUNNING;
    }

    private static boolean chooseRandomDestination(
            final CMonster monster,
            final Random rnd) {

        final int distance =
                rnd.nextInt(
                        MIN_MOVE_DISTANCE,
                        MAX_MOVE_DISTANCE + 1);

        final double angle = rnd.nextDouble(TWO_PI);

        final double vx =
                Math.cos(angle);

        final double vy =
                Math.sin(angle);

        final double norm =
                Math.max(
                        Math.abs(vx),
                        Math.abs(vy));

        if (norm <= 0.0d) {
            return false;
        }

        final int dx =
                (int) Math.round(
                        (vx / norm) * distance);

        final int dy =
                (int) Math.round(
                        (vy / norm) * distance);

        if (dx == 0 && dy == 0) {
            return false;
        }

        final int stepX =
                Integer.compare(dx, 0);

        final int stepY =
                Integer.compare(dy, 0);

        final int heading =
                vectorToHeading(
                        stepX,
                        stepY);

        if (heading < 0
                || monster.getMap() == null
                || !monster.getMap()
                        .isMovePassableGeoNpc(
                                monster.getX(),
                                monster.getY(),
                                heading)) {

            return false;
        }

        final int firstX =
                monster.getX() + DX[heading];

        final int firstY =
                monster.getY() + DY[heading];

        if (!COLLISION.canEnter(
                (short) monster.getMapId(),
                firstX,
                firstY,
                monster.getId())) {

            return false;
        }

        final int destX = monster.getX() + dx;
        final int destY = monster.getY() + dy;

        final int homeRadius = monster.getMovementDistance();
        if (homeRadius > 0) {
            final int homeX = monster.getHomeX();
            final int homeY = monster.getHomeY();
            if (homeX != 0 || homeY != 0) {
                final long hx = (long) destX - homeX;
                final long hy = (long) destY - homeY;
                final long radius = homeRadius;
                if (hx * hx + hy * hy > radius * radius) {
                    return false;
                }
            }
        }

        monster._desireMoveAroundTargetX = destX;
        monster._desireMoveAroundTargetY = destY;

        monster._randomMoveDirection = heading;
        monster._randomMoveDistance = distance;

        SetMoving.clear(monster);

        return true;
    }

    private static byte moveToStoredDestination(
            final CMonster monster,
            final long now) {

        final int tx =
                monster._desireMoveAroundTargetX;

        final int ty =
                monster._desireMoveAroundTargetY;

        if (monster.getX() == tx
                && monster.getY() == ty) {

            clearDestination(monster);
            return restAfterMove(
                    monster,
                    now);
        }

        final int generation = monster.npcActionGeneration();
        final var terrain = monster.getMap();
        final int beforeX = monster.getX();
        final int beforeY = monster.getY();

        final byte move =
                SetMoving.tickToPoint(
                        monster,
                        tx,
                        ty);

        if (!ownsWander(monster, generation)) return CNpcController.RESULT_RUNNING;
        if (monster.getMap() != terrain) {
            clearRuntime(monster);
            return CNpcController.RESULT_RUNNING;
        }
        if (move == SetMoving.RUNNING
                || monster.getX() != beforeX || monster.getY() != beforeY) {
            return afterRunningStep(
                    monster,
                    beforeX,
                    beforeY,
                    now);
        }

        if (move == SetMoving.AT_DISTANCE) {
            clearDestination(monster);
            return restAfterMove(
                    monster,
                    now);
        }

        clearDestination(monster);
        SetMoving.clear(monster);
        monster._desireMoveAroundDecisionAtMs = 0L;

        return startRandomMove(
                monster,
                now);
    }

    private static byte afterRunningStep(
            final CMonster monster,
            final int beforeX,
            final int beforeY,
            final long now) {

        final int afterX = monster.getX();
        final int afterY = monster.getY();
        if (afterX == beforeX && afterY == beforeY) {
            clearDestination(monster);
            SetMoving.clear(monster);
            scheduleDecision(monster, now,
                    Math.max(BLOCKED_RETRY_MS, monster.getSleepTime()), WAIT_RETRY);
            return CNpcController.RESULT_RUNNING;
        }

        if (Math.abs(afterX - beforeX) > 1
                || Math.abs(afterY - beforeY) > 1) {
            clearDestination(monster);
            SetMoving.clear(monster);
            monster._desireMoveAroundDecisionAtMs = 0L;
            monster._desireMoveAroundWaitKind = WAIT_NONE;
            return CNpcController.RESULT_RUNNING;
        }

        final int remaining = monster._randomMoveDistance - 1;
        monster._randomMoveDistance = remaining;
        if (remaining <= 0) {
            clearDestination(monster);
            return restAfterMove(monster, now);
        }

        return CNpcController.RESULT_RUNNING;
    }

    private static boolean ownsWander(final CMonster monster, final int generation) {
        return monster.npcActionGeneration() == generation
                && CNpcController.currentAction(monster) == CNpcController.ACTION_MOVE_AROUND_NATIVE
                && !monster.isDead() && !monster.isDestroyed() && monster.getCurrentHp() > 0;
    }

    private static byte restAfterMove(
            final CMonster monster,
            final long now) {

        SetMoving.clear(monster);

        scheduleDecision(
                monster,
                now,
                REST_DELAY_MS,
                WAIT_REST);

        return CNpcController.RESULT_RUNNING;
    }

    private static void scheduleDecision(
            final CMonster monster,
            final long now,
            final long delay,
            final byte waitKind) {

        monster._desireMoveAroundDecisionAtMs =
                now + delay;
        monster._desireMoveAroundWaitKind =
                waitKind;

        final long firstSleep =
                waitKind == WAIT_REST
                        && CDesirePQ.hasBlockedAttack(monster)
                        ? Math.min(delay, BLOCKED_RETRY_MS)
                        : delay;

        CNpcController.sleep(
                monster,
                firstSleep);
    }

    private static boolean hasDestination(
            final CNPC creature) {

        return creature._desireMoveAroundTargetX != 0
                || creature._desireMoveAroundTargetY != 0;
    }

    private static void clearDestination(
            final CNPC creature) {

        creature._desireMoveAroundTargetX = 0;
        creature._desireMoveAroundTargetY = 0;
        creature._randomMoveDistance = 0;
        creature._randomMoveDirection = 0;
    }

    private static void clearRuntime(
            final CMonster monster) {

        clearDestination(monster);
        SetMoving.clear(monster);
        monster._desireMoveAroundDecisionAtMs = 0L;
        monster._desireMoveAroundWaitKind = WAIT_NONE;
    }

    private static byte tryResumeBlockedAttack(final CMonster monster) {
        final CCreature target = CDesirePQ.blockedAttackTarget(monster);
        if (!validDirectionTarget(monster, target)) {
            CDesirePQ.removeAttack(monster, monster._desireBlockedAttackTargetId);
            return CNpcController.RESULT_BLOCKED;
        }

        final int ranged = Math.max(1, monster.getAttackRange());
        if (monster.isAttackPosition(target, ranged)) {
            CDesirePQ.releaseBlockedAttack(monster);
            return CNpcController.RESULT_DONE;
        }

        if (ranged > 1 && CDesirePQ.blockedAttackMode(monster)
                    == CDesirePQ.BLOCKED_ATTACK_LANE
                && isBlockedAttackLaneOpen(monster)) {
            CDesirePQ.releaseBlockedAttack(monster);
            return CNpcController.RESULT_DONE;
        }

        final int generation = monster.npcActionGeneration();
        final int sx = monster.getX(), sy = monster.getY(), oldHeading = monster.getHeading();
        if (!CMoveToTargetRelativeAction.GetMeleeAttackPosition(monster, target))
            return CNpcController.RESULT_BLOCKED;

        final int packed = monster._desireResumeAttackPos;
        final int targetPos = monster._desireResumeAttackTargetPos;
        final var terrain = monster._desireResumeAttackTerrain;
        final int tx = (targetPos >>> 16) & 0xffff, ty = targetPos & 0xffff;
        final int x = (packed >>> 16) & 0xffff, y = packed & 0xffff;
        final byte move = SetMoving.tickToReservedAttackSlot(monster, target, tx, ty, x, y, generation);
        final boolean moved = monster.getX() != sx || monster.getY() != sy || monster.getMap() != terrain;

        if (monster.npcActionGeneration() != generation || monster.isDead()
                || monster.isDestroyed()
                || CNpcController.currentAction(monster) != CNpcController.ACTION_MOVE_AROUND_NATIVE)
            return CNpcController.RESULT_RUNNING;

        final boolean ownsClaim = packed != 0
                && monster._desireResumeAttackPos == packed
                && monster._desireResumeAttackTargetId == target.getId()
                && monster._desireResumeAttackTargetPos == targetPos
                && monster._desireResumeAttackTerrain == terrain;
        if (ownsClaim && monster.getTarget() == target
                && monster._desireBlockedAttackTargetId == target.getId()
                && monster.getMap() == terrain && validDirectionTarget(monster, target)
                && target.getX() == tx && target.getY() == ty
                && ((move == SetMoving.RUNNING && moved
                        && Math.max(Math.abs(monster.getX() - sx), Math.abs(monster.getY() - sy)) == 1)
                    || (move == SetMoving.AT_DISTANCE && monster.isAttackPosition(target, ranged)))) {
            CDesirePQ.releaseBlockedAttackGateOnly(monster, target);
            CNpcController.think(monster);
            return CNpcController.RESULT_RUNNING;
        }

        if (ownsClaim) CNpcMoveToTargetAction.clearReservedAttackSlot(monster);
        if (moved) {
            if (monster.getMap() != terrain || chebyshev(sx, sy, monster.getX(), monster.getY()) != 1) {
                clearRuntime(monster);
            } else {
                SetMoving.clear(monster);
            }
            return CNpcController.RESULT_RUNNING;
        }
        if (monster.getTarget() == target && monster.getMap() == terrain)
            monster.setHeading(oldHeading);
        return CNpcController.RESULT_BLOCKED;
    }

    private static int chebyshev(
            final int x0,
            final int y0,
            final int x1,
            final int y1) {

        return Math.max(
                Math.abs(x1 - x0),
                Math.abs(y1 - y0));
    }

    private static boolean isBlockedAttackLaneOpen(
            final CMonster monster) {

        final CCreature target =
                CDesirePQ.blockedAttackTarget(monster);

        if (!validDirectionTarget(
                monster,
                target)) {
            return true;
        }

        final int ranged =
                Math.max(
                        1,
                        monster.getAttackRange());

        if (monster.isAttackPosition(
                target,
                ranged)) {
            return true;
        }

        if (monster.getMap() == null) {
            return false;
        }

        final PathFinder pathFinder =
                AstarProvider.get();

        final PathFinder.Node next =
                pathFinder.searchTail(
                        monster,
                        target.getX(),
                        target.getY(),
                        monster.getMapId(),
                        true);

        if (next == null
                || (next.x == monster.getX()
                        && next.y == monster.getY())) {
            return false;
        }

        final int heading =
                pathFinder.calcheading(
                        monster.getX(),
                        monster.getY(),
                        next.x,
                        next.y);

        if (heading < 0
                || heading >= 8
                || !monster.getMap()
                        .isMovePassableGeoNpc(
                                monster.getX(),
                                monster.getY(),
                                heading)) {
            return false;
        }

        final int nextX =
                monster.getX() + DX[heading];
        final int nextY =
                monster.getY() + DY[heading];

        return COLLISION.canEnter(
                (short) monster.getMapId(),
                nextX,
                nextY,
                monster.getId());
    }

    private static boolean validDirectionTarget(
            final CMonster monster,
            final CCreature target) {

        return monster != null
                && target != null
                && !target.isDead()
                && target.getCurrentHp() > 0
                && target.getMapId()
                        == monster.getMapId()
                && (!target.isInvisble()
                        || monster.getNpcTemplate().is_agrocoi());
    }

    private static int vectorToHeading(
            final int x,
            final int y) {

        for (int heading = 0;
             heading < 8;
             heading++) {

            if (DX[heading] == x
                    && DY[heading] == y) {

                return heading;
            }
        }

        return -1;
    }

    public static void onInterrupted(
            final CNPC creature) {

        if (creature instanceof CMonster) {
            clearRuntime((CMonster) creature);
        } else if (creature != null) {
            clearDestination(creature);
            SetMoving.clear(creature);
        }
    }

    public static void onEnd(
            final CNPC creature,
            final byte result) {

        if (creature == null
                || CNpcController.currentAction(creature)
                        != CNpcController.ACTION_MOVE_AROUND_NATIVE) {
            return;
        }

        if (creature instanceof CMonster) {
            clearRuntime(
                    (CMonster) creature);
        } else {
            clearDestination(creature);
            SetMoving.clear(creature);
        }

        if (result
                == CNpcController.RESULT_DONE) {

            CNpcController.rethinkNow(creature);
        }
    }
}
