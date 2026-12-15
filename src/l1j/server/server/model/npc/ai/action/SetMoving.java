// 목표 지점이나 예약된 공격 위치까지의 이동을 한 단계씩 진행한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.ai.core.PathFinder;
import l1j.server.server.model.ai.core.PathNodeWorld;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.npc.ai.AstarProvider;
import l1j.server.server.utils.GameUtils;

public final class SetMoving {

    public static final byte RUNNING         = 0;
    public static final byte AT_DISTANCE     = 1;
    public static final byte INVALID         = 2;
    public static final byte PATH_FAILED     = 3;
    public static final byte DYNAMIC_BLOCKED = 4;

    private static final long REPEATED_COLLISION_MS = 300L;
    private static final int NEAR_DIRECT_TARGET_TILES = 12;
    private static final int TARGET_REPLAN_DRIFT_TILES = 4;

    private static final double CALC_MID_DISTANCE_SECONDS = 0.8d;
    private static final long CALC_MID_MIN_MS = 100L;
    private static final long CALC_MID_MAX_MS = 800L;

    private static final int[] DX =
            { 0, 1, 1, 1, 0, -1, -1, -1 };
    private static final int[] DY =
            { -1, -1, 0, 1, 1, 1, 0, -1 };

    private static final WorldCollisionHash COLLISION =
            WorldCollisionHash.getInstance();

    private static final boolean DEBUG_TRACE =
            Boolean.getBoolean("rkern.npc.chase.trace");
    private static volatile int DEBUG_TRACE_ACTOR_ID;

    static boolean debugTraceActor(final CNPC creature) {
        return DEBUG_TRACE
                && creature != null
                && DEBUG_TRACE_ACTOR_ID == creature.getId();
    }

    private static boolean claimDebugTraceActor(
            final CNPC creature) {

        if (!DEBUG_TRACE || creature == null) {
            return false;
        }

        int id = DEBUG_TRACE_ACTOR_ID;
        if (id == 0) {
            DEBUG_TRACE_ACTOR_ID = creature.getId();
            id = creature.getId();
            System.out.println(
                    "[CHASE-TRACE] claim=BODY_COLLISION actor=" + id
                    + " npcId=" + creature.getNpcId()
                    + " map=" + creature.getMapId()
                    + " pos=" + creature.getX() + "," + creature.getY());
        }

        return id == creature.getId();
    }

    public static byte tick(
            final CNPC creature,
            final CCreature target,
            final int desiredDistance) {

        if (!valid(creature, target)) {
            return INVALID;
        }

        return tickInternal(
                creature,
                target.getX(),
                target.getY(),
                Math.max(0, desiredDistance),
                target.getId(),
                false,
                true);
    }

    public static byte tickRelative(
            final CNPC creature,
            final CCreature target,
            final int desiredDistance) {

        if (!valid(creature, target)) {
            return INVALID;
        }
        final int generation = creature.npcActionGeneration();
        final int sx = creature.getX();
        final int sy = creature.getY();
        final int tx = target.getX();
        final int ty = target.getY();
        final int deltaX = tx - sx;
        final int deltaY = ty - sy;

        if (Math.max(Math.abs(deltaX), Math.abs(deltaY))
                > NEAR_DIRECT_TARGET_TILES) {
            return tick(creature, target, desiredDistance);
        }

        final long packed = CMoveToTargetRelativeAction.getDestination(
                sx, sy, tx, ty, Math.max(0, desiredDistance));
        final int goalX = (int) (packed >>> 32);
        final int goalY = (int) packed;
        final CMap map = creature.getMap();

        final boolean projectedUsable =
                (goalX != sx || goalY != sy)
                && (goalX != tx || goalY != ty)
                && map != null
                && map.isInMap(goalX, goalY)
                && map.isPassable(goalX, goalY)
                && COLLISION.canEnter(
                        (short) creature.getMapId(), goalX, goalY,
                        creature.getId())
                && PathNodeWorld.moveStraight(map, sx, sy, goalX, goalY);

        if (creature.getTarget() != target
                || creature.npcActionGeneration() != generation
                || creature._relativeTargetId != target.getId()
                || creature._relativeMapId != creature.getMapId()
                || creature.getX() != sx || creature.getY() != sy
                || creature.isDead() || creature.getCurrentHp() <= 0
                || target.isDead() || target.getCurrentHp() <= 0
                || !creature.canSeeCombatTarget(target)
                || target.getMapId() != creature.getMapId()
                || target.getX() != tx || target.getY() != ty
                || CNpcController.currentAction(creature)
                        != CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE) {
            return INVALID;
        }

        if (!projectedUsable) {
            return tick(creature, target, desiredDistance);
        }

        return tickInternal(
                creature, goalX, goalY, 0, target.getId(), false, true);
    }

    public static byte tickToPoint(
            final CNPC creature,
            final int targetX,
            final int targetY) {

        if (creature == null
                || creature.getMap() == null) {
            return INVALID;
        }

        return tickInternal(
                creature,
                targetX,
                targetY,
                0,
                pointKey(
                        creature.getMapId(),
                        targetX,
                        targetY),
                false,
                false);
    }

    public static byte tickToReservedAttackSlot(
            final CNPC creature,
            final CCreature target,
            final int targetX,
            final int targetY,
            final int slotX,
            final int slotY,
            final int generation) {

        return tickToReservedAttackSlot(creature, target, targetX, targetY,
                slotX, slotY, generation, null);
    }

    static byte tickToReservedAttackSlot(
            final CNPC creature, final CCreature target,
            final int targetX, final int targetY,
            final int slotX, final int slotY,
            final int generation, final PathFinder scannedRoute) {
        if (!reservedChaseStillCurrent(creature, target, targetX,
                targetY, slotX, slotY, generation)) {
            return INVALID;
        }
        final int sx = creature.getX();
        final int sy = creature.getY();
        if (sx == slotX && sy == slotY) {
            return AT_DISTANCE;
        }

        if (CNpcController.currentAction(creature) != CNpcController.ACTION_MOVE_AROUND_NATIVE) {
            prepareMoveKey(creature, pointKey(creature.getMapId(), slotX, slotY));
        }
        final PathFinder pathFinder = scannedRoute != null ? scannedRoute : AstarProvider.get();
        if (scannedRoute == null) pathFinder.scanBodyRoute(creature, slotX, slotY, true);
        final int heading = pathFinder.bodyRouteFirstHeadingTo(slotX, slotY);
        if (!reservedChaseStillCurrent(creature, target, targetX,
                targetY, slotX, slotY, generation)) {
            return INVALID;
        }
        if (!validHeading(heading)) {
            return DYNAMIC_BLOCKED;
        }

        final long probe = COLLISION.moveCreatureProbe(
                (short) creature.getMapId(), sx, sy, heading,
                DX[heading], DY[heading], creature.getId());
        if (!WorldCollisionHash.moveProbeCanMove(probe)) {
            CNpcController.sleep(creature, CALC_MID_MIN_MS);
            return RUNNING;
        }
        if (!reservedChaseStillCurrent(creature, target, targetX,
                targetY, slotX, slotY, generation)
                || creature.getX() != sx || creature.getY() != sy) {
            return INVALID;
        }
        if (!CNpcMoveAction.moveOneStep(creature, heading)) {
            CNpcController.sleep(creature, CALC_MID_MIN_MS);
            return RUNNING;
        }
        if (creature instanceof CMonster monster && monster.npcActionGeneration() == generation
                && !monster.isDead() && monster.getTarget() == target
                && monster.getMap() == monster._desireResumeAttackTerrain
                && monster.getX() == sx + DX[heading] && monster.getY() == sy + DY[heading]) {
            monster.onChaseStep(false);
        }
        if (!reservedChaseStillCurrent(creature, target, targetX,
                targetY, slotX, slotY, generation)) {
            return RUNNING;
        }
        creature._moveSide = (byte) heading;
        clearCollisionResponse(creature);
        return RUNNING;
    }

    private static boolean reservedChaseStillCurrent(
            final CNPC creature,
            final CCreature target,
            final int targetX,
            final int targetY,
            final int slotX,
            final int slotY,
            final int generation) {
        if (creature == null || creature.getMap() == null
                || creature.isDead() || creature.getCurrentHp() <= 0
                || target == null || target.isDead()
                || target.getCurrentHp() <= 0
                || !creature.canSeeCombatTarget(target)
                || creature.getTarget() != target
                || creature.getMapId() != target.getMapId()
                || target.getX() != targetX || target.getY() != targetY
                || creature.npcActionGeneration() != generation) {
            return false;
        }
        if (!(creature instanceof CMonster)) {
            return false;
        }
        final CMonster monster =
                (CMonster) creature;
        final byte action = CNpcController.currentAction(creature);
        if (action != CNpcController.ACTION_MOVE_TO_TARGET
                && action != CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE
                && !(action == CNpcController.ACTION_MOVE_AROUND_NATIVE
                    && monster._desireBlockedAttackTargetId == target.getId())) return false;
        return monster._desireResumeAttackPos ==
                    (((slotX & 0xffff) << 16) | (slotY & 0xffff))
                && monster._desireResumeAttackTargetId == target.getId()
                && monster._desireResumeAttackTargetPos ==
                    (((targetX & 0xffff) << 16) | (targetY & 0xffff))
                && monster._desireResumeAttackTerrain == creature.getMap();
    }

    public static byte tickToPointRaster(
            final CNPC creature,
            final int targetX,
            final int targetY) {

        if (creature == null
                || creature.getMap() == null) {
            return INVALID;
        }

        return tickInternal(
                creature,
                targetX,
                targetY,
                0,
                pointKey(
                        creature.getMapId(),
                        targetX,
                        targetY),
                true,
                false);
    }

    private static byte tickInternal(
            final CNPC creature,
            final int targetX,
            final int targetY,
            final int desiredDistance,
            final int moveKey,
            final boolean rasterSteering,
            final boolean combatTarget) {

        prepareMoveKey(creature, moveKey);

        final int sx = creature.getX();
        final int sy = creature.getY();

        if (debugTraceActor(creature)) {
            System.out.println(
                    "[CHASE-TICK] t=" + System.currentTimeMillis()
                    + " actor=" + creature.getId()
                    + " pos=" + sx + "," + sy
                    + " target=" + targetX + "," + targetY
                    + " dist=" + desiredDistance
                    + " seg=" + creature._moveSegmentX + "," + creature._moveSegmentY
                    + " segMs=" + creature._moveContactX
                    + " col=" + creature._moveCollision
                    + " resp=" + creature._moveHeading
                    + " sleep=" + creature.getSleepTime());
        }

        if (withinDistanceSquared(
                sx, sy,
                targetX, targetY,
                desiredDistance)) {

            clearSegment(creature);
            clearCollisionResponse(creature);
            return AT_DISTANCE;
        }

        if (combatTarget) {
            refreshLiveTarget(creature, sx, sy, targetX, targetY);
        }

        int segmentHeading =
                segmentHeading(
                        creature,
                        rasterSteering);

        if (!validHeading(segmentHeading)
                || segmentRemainingMs(creature) <= 0) {

            final int built =
                    buildCalcMidSegment(
                            creature,
                            targetX,
                            targetY,
                            rasterSteering,
                            combatTarget);

            if (built == SEGMENT_PATH_FAILED) {
                clearSegment(creature);
                clearCollisionResponse(creature);
                return PATH_FAILED;
            }

            if (built == SEGMENT_WAIT) {
                return RUNNING;
            }

            segmentHeading =
                    segmentHeading(
                        creature,
                        rasterSteering);

            if (!validHeading(segmentHeading)) {
                return RUNNING;
            }
        }

        if (!staticPassable(
                creature,
                segmentHeading)) {

            invalidateStaticDestination(creature);
            expireSegmentKeepHeading(creature);

            final int rebuilt =
                    buildCalcMidSegment(
                            creature,
                            targetX,
                            targetY,
                            rasterSteering,
                            combatTarget);

            if (rebuilt == SEGMENT_PATH_FAILED) {
                clearSegment(creature);
                clearCollisionResponse(creature);
                return PATH_FAILED;
            }

            if (rebuilt != SEGMENT_OK) {
                return RUNNING;
            }

            segmentHeading =
                    segmentHeading(
                        creature,
                        rasterSteering);

            if (!validHeading(segmentHeading)
                    || !staticPassable(
                            creature,
                            segmentHeading)) {

                expireSegmentKeepHeading(creature);
                CNpcController.sleep(
                        creature,
                        CALC_MID_MIN_MS);
                return RUNNING;
            }
        }

        return moveCreature(creature, segmentHeading);
    }

    private static void refreshLiveTarget(
            final CNPC creature,
            final int sx,
            final int sy,
            final int targetX,
            final int targetY) {
        final int packed = ((targetX & 0xffff) << 16)
                | (targetY & 0xffff);
        final int previous = creature._moveTargetPos;
        if (previous == packed) {
            return;
        }
        if (previous == 0) {
            creature._moveTargetPos = packed;
            return;
        }
        final int oldX = (previous >>> 16) & 0xffff;
        final int oldY = previous & 0xffff;
        final int drift = Math.max(
                Math.abs(targetX - oldX), Math.abs(targetY - oldY));
        final int distance = Math.max(
                Math.abs(targetX - sx), Math.abs(targetY - sy));
        final boolean nearbyDirect =
                distance <= NEAR_DIRECT_TARGET_TILES
                && creature.getMap() != null
                && PathNodeWorld.moveStraight(
                        creature.getMap(), sx, sy, targetX, targetY);
        if (!nearbyDirect && drift < TARGET_REPLAN_DRIFT_TILES) {
            return;
        }
        creature._moveTargetPos = packed;
        invalidateStaticDestination(creature);
        clearSegment(creature);
        clearCollisionResponse(creature);
    }

    private static final int SEGMENT_OK = 0;
    private static final int SEGMENT_WAIT = 1;
    private static final int SEGMENT_PATH_FAILED = 2;

    private static int buildCalcMidSegment(
            final CNPC creature,
            final int targetX,
            final int targetY,
            final boolean rasterSteering,
            final boolean combatTarget) {

        final int sx = creature.getX();
        final int sy = creature.getY();

        final PathFinder pathFinder =
                AstarProvider.get();

        final PathFinder.Node destination =
                pathFinder.searchTail(
                        creature,
                        targetX,
                        targetY,
                        creature.getMapId(),
                        false);

        if (debugTraceActor(creature)) {
            System.out.println(
                    "[CHASE-PATH] t=" + System.currentTimeMillis()
                    + " actor=" + creature.getId()
                    + " from=" + sx + "," + sy
                    + " target=" + targetX + "," + targetY
                    + " dest=" + (destination == null ? "null"
                            : destination.x + "," + destination.y)
                    + " result=" + pathFinder.getLastResult());
        }

        if (destination == null
                || (destination.x == sx
                        && destination.y == sy)) {

            final byte pathResult =
                    pathFinder.getLastResult();

            CNpcController.sleep(
                    creature,
                    calcMidRetryDelay(creature));

            return pathResult == PathFinder.RESULT_NO_ROUTE
                    ? SEGMENT_PATH_FAILED
                    : SEGMENT_WAIT;
        }

        final CMap map =
                creature.getMap();

        if (map == null) {
            return SEGMENT_PATH_FAILED;
        }

        final int dx = destination.x - sx;
        final int dy = destination.y - sy;

        if ((dx | dy) == 0) {
            CNpcController.sleep(
                    creature,
                    CALC_MID_MIN_MS);
            return SEGMENT_WAIT;
        }

        final long walkInterval =
                normalizedWalkInterval(creature);

        final double speedTilesPerSecond =
                1000.0d / (double) walkInterval;

        final double destinationDistance =
                Math.sqrt(
                        (double) dx * dx
                                + (double) dy * dy);

        final double maxDistance =
                speedTilesPerSecond
                        * CALC_MID_DISTANCE_SECONDS;

        final double calcDistance =
                Math.min(
                        destinationDistance,
                        maxDistance);

        if (calcDistance <= 0.0d) {
            CNpcController.sleep(
                    creature,
                    CALC_MID_MIN_MS);
            return SEGMENT_WAIT;
        }

        final long clipped =
                clipStaticSegmentVector(
                        map,
                        sx,
                        sy,
                        destination.x,
                        destination.y,
                        calcDistance);

        if (clipped == 0L) {
            if (combatTarget && creature instanceof CMonster monster) {
                final int first = PathNodeWorld.firstStraightHeading(map, sx, sy, destination.x, destination.y);
                if (validHeading(first) && staticPassable(creature, first)) {
                    storeSegment(creature, first, (int) walkInterval,
                            sx + DX[first], sy + DY[first], DX[first], DY[first]);
                    monster._moveLocalAstar = destination.localAstar;
                    return SEGMENT_OK;
                }
            }
            invalidateStaticDestination(creature);
            clearSegment(creature);
            CNpcController.sleep(
                    creature,
                    CALC_MID_MIN_MS);
            return SEGMENT_WAIT;
        }

        final int vectorX = (int) (clipped >> 32);
        final int vectorY = (int) clipped;

        int heading =
                rasterSteering
                        ? firstRasterHeading(
                                sx,
                                sy,
                                destination.x,
                                destination.y)
                        : chaseSegmentHeading(
                                creature, dx, dy);

        if (!validHeading(heading)
                || !staticPassable(
                        creature,
                        heading)) {

            heading =
                    firstRasterHeading(
                            sx,
                            sy,
                            sx + vectorX,
                            sy + vectorY);
        }

        if (!validHeading(heading)
                || !staticPassable(
                        creature,
                        heading)) {

            invalidateStaticDestination(creature);
            clearSegment(creature);
            CNpcController.sleep(
                    creature,
                    CALC_MID_MIN_MS);
            return SEGMENT_WAIT;
        }

        final double actualDistance =
                Math.sqrt(
                        (double) vectorX * vectorX
                                + (double) vectorY * vectorY);

        long segmentMs =
                Math.round(
                        (actualDistance
                                / speedTilesPerSecond)
                                * 1000.0d);

        if (segmentMs < CALC_MID_MIN_MS) {
            segmentMs = CALC_MID_MIN_MS;
        } else if (segmentMs > CALC_MID_MAX_MS) {
            segmentMs = CALC_MID_MAX_MS;
        }

        if (debugTraceActor(creature)) {
            System.out.println(
                    "[CHASE-MID] t=" + System.currentTimeMillis()
                    + " actor=" + creature.getId()
                    + " pathDest=" + destination.x + "," + destination.y
                    + " clip=" + vectorX + "," + vectorY
                    + " anchor=" + destination.x + "," + destination.y
                    + " moveVec=" + dx + "," + dy
                    + " firstDir=" + heading
                    + " segMs=" + segmentMs
                    + " walk=" + walkInterval);
        }

        storeSegment(
                creature,
                heading,
                (int) segmentMs,
                destination.x,
                destination.y,
                dx,
                dy);

        if (creature instanceof CMonster monster) {
            monster._moveLocalAstar = combatTarget && destination.localAstar;
        }
        return SEGMENT_OK;
    }

    private static long clipStaticSegmentVector(
            final CMap map,
            final int sx,
            final int sy,
            final int destX,
            final int destY,
            final double maxDistance) {

        if (map == null || maxDistance <= 0.0d) {
            return 0L;
        }

        final int dx = destX - sx;
        final int dy = destY - sy;

        final double length =
                Math.sqrt(
                        (double) dx * dx
                                + (double) dy * dy);

        if (length <= 0.0d) {
            return 0L;
        }

        final double scale =
                Math.min(1.0d, maxDistance / length);

        int px =
                (int) Math.round(
                        sx + dx * scale);
        int py =
                (int) Math.round(
                        sy + dy * scale);

        if (px == sx && py == sy) {
            px = sx + Integer.compare(dx, 0);
            py = sy + Integer.compare(dy, 0);
        }

        if (map.isInMap(px, py)
                && PathNodeWorld.moveStraight(
                        map,
                        sx,
                        sy,
                        px,
                        py)) {
            return packVector(
                    px - sx,
                    py - sy);
        }

        final int whole =
                Math.max(
                        1,
                        (int) Math.floor(maxDistance));

        for (int tiles = whole - 1;
                tiles >= 1;
                tiles--) {

            final double partial =
                    Math.min(
                            1.0d,
                            (double) tiles / length);

            px = (int) Math.round(
                    sx + dx * partial);
            py = (int) Math.round(
                    sy + dy * partial);

            if (px == sx && py == sy
                    || !map.isInMap(px, py)) {
                continue;
            }

            if (PathNodeWorld.moveStraight(
                    map,
                    sx,
                    sy,
                    px,
                    py)) {
                return packVector(
                        px - sx,
                        py - sy);
            }
        }

        return 0L;
    }

    private static long packVector(
            final int x,
            final int y) {

        return ((long) x << 32)
                | (y & 0xffffffffL);
    }

    private static byte moveCreature(
            final CNPC creature,
            final int movementHeading) {

        final boolean wander = CNpcController.currentAction(creature)
                == CNpcController.ACTION_MOVE_AROUND_NATIVE;
        final int generation = wander ? creature.npcActionGeneration() : 0;
        final boolean previousCollision =
                (creature._moveCollision & 0x01) != 0
                        && validHeading(creature._moveHeading);

        final boolean previousDegenerate =
                (creature._moveCollision & 0x02) != 0;

        final int previousResponse =
                creature._moveHeading;

        int vectorX = segmentVectorX(creature);
        int vectorY = segmentVectorY(creature);

        if ((vectorX | vectorY) == 0) {
            vectorX = DX[movementHeading];
            vectorY = DY[movementHeading];
        }

        long probe =
                COLLISION.moveCreatureProbe(
                        (short) creature.getMapId(),
                        creature.getX(),
                        creature.getY(),
                        movementHeading,
                        vectorX,
                        vectorY,
                        creature.getId());

        if ((WorldCollisionHash.moveProbeCollided(probe)
                || !WorldCollisionHash.moveProbeCanMove(probe))) {
            claimDebugTraceActor(creature);
        }

        if (debugTraceActor(creature)) {
            System.out.println(
                    "[CHASE-PROBE] t=" + System.currentTimeMillis()
                    + " actor=" + creature.getId()
                    + " pos=" + creature.getX() + "," + creature.getY()
                    + " dir=" + movementHeading
                    + " vec=" + vectorX + "," + vectorY
                    + " can=" + WorldCollisionHash.moveProbeCanMove(probe)
                    + " col=" + WorldCollisionHash.moveProbeCollided(probe)
                    + " block=" + WorldCollisionHash.moveProbeBlockType(probe)
                    + " blocker=" + WorldCollisionHash.moveProbeBlockerId(probe)
                    + " resp=" + WorldCollisionHash.moveProbeResponseHeading(probe)
                    + " prevCol=" + previousCollision
                    + " prevResp=" + previousResponse);
        }

        if (WorldCollisionHash.moveProbeCanMove(probe)) {
            if (CNpcMoveAction.moveOneStep(
                    creature,
                    movementHeading)) {

                if (wander && (generation != creature.npcActionGeneration()
                        || CNpcController.currentAction(creature) != CNpcController.ACTION_MOVE_AROUND_NATIVE)) {
                    return RUNNING;
                }
                consumeSegmentStep(creature);
                final boolean contacted =
                        WorldCollisionHash.moveProbeCollided(probe);

                applyMoveCreatureResult(
                        creature,
                        probe,
                        -1,
                        false);

                if (debugTraceActor(creature)) {
                    System.out.println(
                            "[CHASE-MOVE] t=" + System.currentTimeMillis()
                            + " actor=" + creature.getId()
                            + " kind=DIRECT"
                            + " after=" + creature.getX() + "," + creature.getY()
                            + " contacted=" + contacted
                            + " newCol=" + creature._moveCollision
                            + " newResp=" + creature._moveHeading
                            + " sleep=" + creature.getSleepTime());
                }
                return RUNNING;
            }

            if (wander) {
                return RUNNING;
            }

            probe = COLLISION.moveCreatureProbe(
                    (short) creature.getMapId(),
                    creature.getX(),
                    creature.getY(),
                    movementHeading,
                    vectorX,
                    vectorY,
                    creature.getId());

            if (WorldCollisionHash.moveProbeCanMove(probe)) {
                CNpcController.sleep(
                        creature,
                        CALC_MID_MIN_MS);
                return RUNNING;
            }
        }

        final byte action = CNpcController.currentAction(creature);
        final boolean monsterChase = creature instanceof CMonster
                && (action == CNpcController.ACTION_MOVE_TO_TARGET
                    || action == CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE);
        final int blockType = WorldCollisionHash.moveProbeBlockType(probe);
        if (monsterChase
                && (blockType == WorldCollisionHash.MOVE_NPC
                    || blockType == WorldCollisionHash.MOVE_RESERVED)
                && tryChaseOvertake(creature, movementHeading)) {
            return RUNNING;
        }

        if (monsterChase && blockType == WorldCollisionHash.MOVE_RESERVED) {
            clearCollisionResponse(creature);
            creature._moveSide = (byte) movementHeading;
            return DYNAMIC_BLOCKED;
        }

        if (!WorldCollisionHash.moveProbeCollided(probe)) {
            clearCollisionResponse(creature);
            if (action == CNpcController.ACTION_MOVE_AROUND_NATIVE
                    && blockType == WorldCollisionHash.MOVE_RESERVED) {
                return DYNAMIC_BLOCKED;
            }
            CNpcController.sleep(creature, CALC_MID_MIN_MS);
            return RUNNING;
        }

        if (monsterChase) {
            clearCollisionResponse(creature);
            creature._moveSide = (byte) movementHeading;
            return DYNAMIC_BLOCKED;
        }

        final int currentResponse =
                WorldCollisionHash.moveProbeResponseHeading(
                        probe);

        final int blockerId =
                WorldCollisionHash.moveProbeBlockerId(
                        probe);

        if (previousCollision
                && tryCollisionResolvedMove(
                        creature,
                        movementHeading,
                        previousResponse,
                        blockerId,
                        previousDegenerate)) {

            consumeSegmentStep(creature);

            if (debugTraceActor(creature)) {
                System.out.println(
                        "[CHASE-MOVE] t=" + System.currentTimeMillis()
                        + " actor=" + creature.getId()
                        + " kind=REPEAT_RESOLVED"
                        + " after=" + creature.getX() + "," + creature.getY()
                        + " col=" + creature._moveCollision
                        + " resp=" + creature._moveHeading
                        + " sleep=" + creature.getSleepTime());
            }
            return RUNNING;
        }

        if (validHeading(currentResponse)
                && tryCollisionResolvedMove(
                        creature,
                        movementHeading,
                        currentResponse,
                        blockerId,
                        WorldCollisionHash.moveProbeDegenerate(probe))) {

            consumeSegmentStep(creature);
            if (debugTraceActor(creature)) {
                System.out.println(
                        "[CHASE-MOVE] t=" + System.currentTimeMillis()
                        + " actor=" + creature.getId()
                        + " kind=FIRST_RESOLVED"
                        + " after=" + creature.getX() + "," + creature.getY()
                        + " col=" + creature._moveCollision
                        + " resp=" + creature._moveHeading
                        + " sleep=" + creature.getSleepTime());
            }
            return RUNNING;
        }

        if (validHeading(currentResponse)) {
            storeCollisionResponse(
                    creature,
                    currentResponse,
                    WorldCollisionHash.moveProbeDegenerate(probe));
        } else if (!previousCollision) {
            clearCollisionResponse(creature);
        }

        CNpcController.sleep(
                creature,
                repeatedCollisionDelay(creature));
        return DYNAMIC_BLOCKED;
    }

    private static boolean tryChaseOvertake(
            final CNPC creature,
            final int movementHeading) {
        final CCreature target = creature.getTarget();
        if (target == null || target.isDead() || target.getCurrentHp() <= 0
                || creature.isDead() || creature.getCurrentHp() <= 0
                || target.getMapId() != creature.getMapId()
                || !validHeading(movementHeading)) {
            return false;
        }
        final int tx = target.getX();
        final int ty = target.getY();
        final int sx = creature.getX();
        final int sy = creature.getY();
        final long dx = (long) tx - sx;
        final long dy = (long) ty - sy;
        final long before = dx * dx + dy * dy;
        final int generation = creature.npcActionGeneration();
        final int side = (creature.getId() & 1) == 0 ? -1 : 1;
        for (int attempt = 0; attempt < 2; attempt++) {
            final int heading = (movementHeading + (attempt == 0 ? side : -side) + 8) & 7;
            final long nx = dx - DX[heading];
            final long ny = dy - DY[heading];
            if (nx * nx + ny * ny >= before
                    || !staticPassable(creature, heading)) {
                continue;
            }
            final long probe = COLLISION.moveCreatureProbe(
                    (short) creature.getMapId(), sx, sy, heading,
                    DX[heading], DY[heading], creature.getId());
            if (!WorldCollisionHash.moveProbeCanMove(probe)) {
                continue;
            }
            if (creature.isDead() || creature.getCurrentHp() <= 0
                    || creature.getTarget() != target
                    || creature.npcActionGeneration() != generation
                    || creature.getX() != sx || creature.getY() != sy
                    || target.isDead() || target.getCurrentHp() <= 0
                    || target.getMapId() != creature.getMapId()
                    || target.getX() != tx || target.getY() != ty) {
                return false;
            }
            if (!CNpcMoveAction.moveOneStep(creature, heading)) {
                continue;
            }
            if (!creature.isDead() && creature.getTarget() == target
                    && creature.npcActionGeneration() == generation) {
                consumeSegmentStep(creature);
                applyMoveCreatureResult(creature, probe, -1, false);
                if (debugTraceActor(creature)) {
                    System.out.println("[CHASE-PASS-V3] actor=" + creature.getId()
                            + " from=" + sx + "," + sy
                            + " to=" + creature.getX() + "," + creature.getY()
                            + " heading=" + heading
                            + " sleep=" + creature.getSleepTime());
                }
            }
            return true;
        }
        return false;
    }

    private static boolean tryCollisionResolvedMove(
            final CNPC creature,
            final int movementHeading,
            final int responseHeading,
            final int blockerId,
            final boolean responseDegenerate) {

        if (!validHeading(movementHeading)
                || !validHeading(responseHeading)) {
            return false;
        }

        if (tryCollisionResponseSide(
                creature,
                movementHeading,
                responseHeading,
                responseDegenerate)) {
            return true;
        }

        return tryCrowdForwardFan(
                creature,
                movementHeading,
                responseHeading,
                responseDegenerate,
                blockerId);
    }

    private static boolean tryCollisionResponseSide(
            final CNPC creature,
            final int movementHeading,
            final int responseHeading,
            final boolean responseDegenerate) {

        final int combinedHeading =
                combineHeading(
                        movementHeading,
                        responseHeading);

        if (validHeading(combinedHeading)
                && isForwardOrLateral(
                        movementHeading,
                        combinedHeading)
                && tryMoveCreatureHeading(
                        creature,
                        combinedHeading,
                        DX[movementHeading]
                                + DX[responseHeading],
                        DY[movementHeading]
                                + DY[responseHeading],
                        responseHeading,
                        responseDegenerate)) {
            return true;
        }

        return responseHeading != combinedHeading
                && isForwardOrLateral(
                        movementHeading,
                        responseHeading)
                && tryMoveCreatureHeading(
                        creature,
                        responseHeading,
                        DX[responseHeading],
                        DY[responseHeading],
                        responseHeading,
                        responseDegenerate);
    }

    private static boolean tryCrowdForwardFan(
            final CNPC creature,
            final int movementHeading,
            final int responseHeading,
            final boolean responseDegenerate,
            final int blockerId) {

        int side =
                responseSide(
                        movementHeading,
                        responseHeading);

        if (side == 0) {
            side = (((creature.getId() ^ blockerId) & 1) == 0)
                    ? -1
                    : 1;
        }

        if (tryForwardFanHeading(
                creature,
                movementHeading,
                responseHeading,
                responseDegenerate,
                side)) {
            return true;
        }

        return tryForwardFanHeading(
                creature,
                movementHeading,
                responseHeading,
                responseDegenerate,
                -side);
    }

    private static boolean tryForwardFanHeading(
            final CNPC creature,
            final int movementHeading,
            final int responseHeading,
            final boolean responseDegenerate,
            final int side) {

        final int diagonal =
                (movementHeading + side + 8) & 7;

        if (isForwardOrLateral(
                movementHeading,
                diagonal)
                && diagonal != responseHeading
                && tryMoveCreatureHeading(
                        creature,
                        diagonal,
                        DX[diagonal],
                        DY[diagonal],
                        responseHeading,
                        responseDegenerate)) {
            return true;
        }

        final int lateral =
                (movementHeading + (side << 1) + 8) & 7;

        return isForwardOrLateral(
                        movementHeading,
                        lateral)
                && lateral != responseHeading
                && lateral != diagonal
                && tryMoveCreatureHeading(
                        creature,
                        lateral,
                        DX[lateral],
                        DY[lateral],
                        responseHeading,
                        responseDegenerate);
    }

    private static int responseSide(
            final int movementHeading,
            final int responseHeading) {

        int delta =
                (responseHeading - movementHeading) & 7;

        if (delta > 4) {
            delta -= 8;
        }

        if (delta > 0 && delta < 4) {
            return 1;
        }

        if (delta < 0 && delta > -4) {
            return -1;
        }

        return 0;
    }

    private static boolean isForwardOrLateral(
            final int movementHeading,
            final int candidateHeading) {

        if (!validHeading(movementHeading)
                || !validHeading(candidateHeading)) {
            return false;
        }

        return DX[movementHeading] * DX[candidateHeading]
                + DY[movementHeading] * DY[candidateHeading] >= 0;
    }

    private static boolean tryMoveCreatureHeading(
            final CNPC creature,
            final int heading,
            final int vectorX,
            final int vectorY,
            final int fallbackResponse,
            final boolean fallbackDegenerate) {

        if (!validHeading(heading)
                || !staticPassable(
                        creature,
                        heading)) {
            return false;
        }

        final long probe =
                COLLISION.moveCreatureProbe(
                        (short) creature.getMapId(),
                        creature.getX(),
                        creature.getY(),
                        heading,
                        vectorX,
                        vectorY,
                        creature.getId());

        if (!WorldCollisionHash.moveProbeCanMove(probe)) {
            return false;
        }

        if (!CNpcMoveAction.moveOneStep(
                creature,
                heading)) {
            return false;
        }

        applyMoveCreatureResult(
                creature,
                probe,
                fallbackResponse,
                fallbackDegenerate);
        return true;
    }

    private static void applyMoveCreatureResult(
            final CNPC creature,
            final long probe,
            final int fallbackResponse,
            final boolean fallbackDegenerate) {

        if (!WorldCollisionHash.moveProbeCollided(probe)) {
            clearCollisionResponse(creature);
            return;
        }

        int response =
                WorldCollisionHash.moveProbeResponseHeading(
                        probe);

        boolean degenerate =
                WorldCollisionHash.moveProbeDegenerate(
                        probe);

        if (degenerate
                && validHeading(fallbackResponse)) {
            response = fallbackResponse;
            degenerate = true;
        } else if (!validHeading(response)) {
            response = fallbackResponse;
            degenerate = fallbackDegenerate;
        }

        if (validHeading(response)) {
            storeCollisionResponse(
                    creature,
                    response,
                    degenerate);
        } else {
            clearCollisionResponse(creature);
        }
    }

    private static int combineHeading(
            final int movementHeading,
            final int responseHeading) {

        if (!validHeading(movementHeading)) {
            return responseHeading;
        }

        if (!validHeading(responseHeading)) {
            return movementHeading;
        }

        final int vx =
                DX[movementHeading]
                        + DX[responseHeading];

        final int vy =
                DY[movementHeading]
                        + DY[responseHeading];

        if ((vx | vy) == 0) {
            return -1;
        }

        final int heading =
                nearestVectorHeading8(
                        vx,
                        vy);

        return isForwardOrLateral(
                movementHeading,
                heading)
                        ? heading
                        : -1;
    }

    private static long repeatedCollisionDelay(
            final CNPC creature) {

        return REPEATED_COLLISION_MS;
    }

    private static int segmentHeading(
            final CNPC creature,
            final boolean rasterSteering) {

        if (creature._moveSide < 0
                || creature._moveContactX <= 0) {
            return -1;
        }

        final int currentX = creature.getX();
        final int currentY = creature.getY();
        final int endX = creature._moveSegmentX;
        final int endY = creature._moveSegmentY;

        if (currentX == endX && currentY == endY) {
            expireSegmentKeepHeading(creature);
            return -1;
        }

        final int remainingX = endX - currentX;
        final int remainingY = endY - currentY;
        final int previous = creature._moveSide;

        int heading =
                rasterSteering
                        ? firstRasterHeading(
                                currentX,
                                currentY,
                                endX,
                                endY)
                        : chaseSegmentHeading(
                                creature, remainingX, remainingY);

        if (!validHeading(heading)
                || !staticPassable(
                        creature,
                        heading)) {

            final int raster =
                    firstRasterHeading(
                            currentX,
                            currentY,
                            endX,
                            endY);

            if (validHeading(raster)
                    && staticPassable(
                            creature,
                            raster)) {
                heading = raster;
            }
        }

        if (!validHeading(heading)) {
            expireSegmentKeepHeading(creature);
            return -1;
        }

        if (debugTraceActor(creature)
                && previous != heading) {
            System.out.println(
                    "[CHASE-SEGMENT] t=" + System.currentTimeMillis()
                    + " actor=" + creature.getId()
                    + " result=TURN"
                    + " fromDir=" + previous
                    + " toDir=" + heading
                    + " remain=" + remainingX + "," + remainingY
                    + " end=" + endX + "," + endY);
        }

        creature._moveSide =
                (byte) heading;

        return heading;
    }

    private static int chaseSegmentHeading(
            final CNPC creature,
            final int dx,
            final int dy) {
        final byte action = CNpcController.currentAction(creature);
        if (!(creature instanceof CMonster)
                || (action != CNpcController.ACTION_MOVE_TO_TARGET
                    && action != CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE)) {
            return coalescedSegmentHeading(dx, dy);
        }
        if ((dx | dy) == 0) {
            return -1;
        }
        final long ax = Math.abs((long) dx);
        final long ay = Math.abs((long) dy);
        if (ax == 0L || ax * 10000L <= ay * 4142L) {
            return dy < 0 ? 0 : 4;
        }
        if (ay == 0L || ay * 10000L <= ax * 4142L) {
            return dx > 0 ? 2 : 6;
        }
        return dx > 0 ? (dy < 0 ? 1 : 3) : (dy < 0 ? 7 : 5);
    }

    private static int coalescedSegmentHeading(
            final int remainingX,
            final int remainingY) {

        if ((remainingX | remainingY) == 0) {
            return -1;
        }

        final int sx = Integer.compare(remainingX, 0);
        final int sy = Integer.compare(remainingY, 0);
        final long ax = Math.abs((long) remainingX);
        final long ay = Math.abs((long) remainingY);

        if (ay == 0L || ax > ay) {
            return sx > 0 ? 2 : 6;
        }

        if (ax == 0L || ay > ax) {
            return sy < 0 ? 0 : 4;
        }

        if (sx > 0) {
            return sy < 0 ? 1 : 3;
        }

        return sy < 0 ? 7 : 5;
    }

    private static int firstRasterHeading(
            final int startX,
            final int startY,
            final int endX,
            final int endY) {

        if (startX == endX && startY == endY) {
            return -1;
        }

        final int dx = Math.abs(endX - startX);
        final int dy = Math.abs(endY - startY);
        final int stepX = Integer.compare(endX, startX);
        final int stepY = Integer.compare(endY, startY);
        final int err = dx - dy;
        final int e2 = err << 1;

        int nx = startX;
        int ny = startY;

        if (e2 > -dy) {
            nx += stepX;
        }
        if (e2 < dx) {
            ny += stepY;
        }

        return GameUtils.headingFromDelta(
                nx - startX,
                ny - startY);
    }

    private static int segmentRemainingMs(
            final CNPC creature) {

        return creature._moveContactX;
    }

    private static void storeSegment(
            final CNPC creature,
            final int heading,
            final int remainingMs,
            final int destinationX,
            final int destinationY,
            final int movementVectorX,
            final int movementVectorY) {

        creature._moveSide =
                (byte) heading;

        creature._moveContactX =
                remainingMs;

        creature._moveContactY =
                packSegmentVector(
                        movementVectorX,
                        movementVectorY);

        creature._moveSegmentX = destinationX;
        creature._moveSegmentY = destinationY;
    }

    private static int segmentVectorX(
            final CNPC creature) {

        final int packed =
                (short) (creature._moveContactY >>> 16);

        if (packed != 0
                || ((short) creature._moveContactY) != 0) {
            return packed;
        }

        return creature._moveSegmentX - creature.getX();
    }

    private static int segmentVectorY(
            final CNPC creature) {

        final int packed =
                (short) creature._moveContactY;

        if (packed != 0
                || ((short) (creature._moveContactY >>> 16)) != 0) {
            return packed;
        }

        return creature._moveSegmentY - creature.getY();
    }

    private static int packSegmentVector(
            final int x,
            final int y) {

        if ((x | y) == 0) {
            return 0;
        }

        long ax = Math.abs((long) x);
        long ay = Math.abs((long) y);
        final long max = Math.max(ax, ay);

        int px = x;
        int py = y;

        if (max > 32767L) {
            px = (int) (((long) x * 32767L) / max);
            py = (int) (((long) y * 32767L) / max);

            if (px == 0 && x != 0) {
                px = x > 0 ? 1 : -1;
            }
            if (py == 0 && y != 0) {
                py = y > 0 ? 1 : -1;
            }
        }

        return ((px & 0xffff) << 16)
                | (py & 0xffff);
    }

    private static void consumeSegmentStep(
            final CNPC creature) {

        if (creature.getX() == creature._moveSegmentX
                && creature.getY() == creature._moveSegmentY) {
            expireSegmentKeepHeading(creature);
            return;
        }

        int remainingMs =
                creature._moveContactX;

        remainingMs -=
                (int) normalizedWalkInterval(
                        creature);

        if (remainingMs <= 0) {
            expireSegmentKeepHeading(creature);
            return;
        }

        creature._moveContactX =
                remainingMs;
    }

    private static void expireSegmentKeepHeading(
            final CNPC creature) {

        creature._moveContactX = 0;
        creature._moveContactY = 0;
    }

    private static void clearSegment(
            final CNPC creature) {

        creature._moveSide = -1;
        creature._moveContactX = 0;
        creature._moveContactY = 0;
        creature._moveSegmentX = 0;
        creature._moveSegmentY = 0;
        if (creature instanceof CMonster monster) monster._moveLocalAstar = false;
    }

    private static void storeCollisionResponse(
            final CNPC creature,
            final int responseHeading,
            final boolean degenerate) {

        creature._moveCollision =
                (byte) (degenerate ? 0x03 : 0x01);
        creature._moveHeading =
                (byte) responseHeading;
    }

    private static void clearCollisionResponse(
            final CNPC creature) {

        creature._moveCollision = 0;
        creature._moveHeading = -1;
    }

    private static void prepareMoveKey(
            final CNPC creature,
            final int moveKey) {

        if (creature._moveTargetId
                == moveKey) {
            return;
        }

        invalidateStaticDestination(creature);
        clearSegment(creature);
        clearCollisionResponse(creature);

        creature._pathFindFailCount = 0;
        creature._moveTargetId = moveKey;
        creature._moveTargetPos = 0;
    }

    private static void invalidateStaticDestination(
            final CNPC creature) {

        try {
            AstarProvider.get().invalidate(
                    creature,
                    creature.getMapId());
        } catch (Throwable ignore) {
        }
    }

    public static void clear(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        invalidateStaticDestination(creature);
        clearSegment(creature);
        clearCollisionResponse(creature);

        creature._moveTargetId = 0;
        creature._moveTargetPos = 0;
        creature._pathFindFailCount = 0;
    }

    private static long normalizedWalkInterval(
            final CNPC creature) {

        long interval =
                creature.getCurrentSpriteInterval(
                        EActionCodes.walk);

        if (interval < CALC_MID_MIN_MS) {
            interval = CALC_MID_MIN_MS;
        } else if (interval > CALC_MID_MAX_MS) {
            interval = CALC_MID_MAX_MS;
        }

        return interval;
    }

    private static long calcMidRetryDelay(
            final CNPC creature) {

        return normalizedWalkInterval(
                creature);
    }

    private static int nearestVectorHeading8(
            final int dx,
            final int dy) {

        if ((dx | dy) == 0) {
            return -1;
        }

        final int sx =
                Integer.compare(dx, 0);

        final int sy =
                Integer.compare(dy, 0);

        final long ax =
                Math.abs((long) dx);

        final long ay =
                Math.abs((long) dy);

        if (ax == 0L) {
            return sy < 0 ? 0 : 4;
        }

        if (ay == 0L) {
            return sx > 0 ? 2 : 6;
        }

        if (ax * 10000L
                <= ay * 4142L) {

            return sy < 0 ? 0 : 4;
        }

        if (ay * 10000L
                <= ax * 4142L) {

            return sx > 0 ? 2 : 6;
        }

        if (sx > 0) {
            return sy < 0 ? 1 : 3;
        }

        return sy < 0 ? 7 : 5;
    }

    private static boolean validHeading(
            final int heading) {

        return heading >= 0
                && heading <= 7;
    }

    private static boolean staticPassable(
            final CNPC creature,
            final int heading) {

        return staticPassable(
                creature.getMap(),
                creature.getX(),
                creature.getY(),
                heading);
    }

    private static boolean staticPassable(
            final CMap map,
            final int x,
            final int y,
            final int heading) {

        return map != null
                && validHeading(heading)
                && map.isMovePassableGeoNpc(
                        x,
                        y,
                        heading);
    }

    private static int pointKey(
            final int mapId,
            final int x,
            final int y) {

        int key = 0x80000000;

        key ^= mapId * 0x1f1f1f1f;
        key ^= x * 0x045d9f3b;
        key ^= y * 0x119de1f3;

        return key == 0
                ? 0x80000001
                : key;
    }

    private static boolean valid(
            final CNPC creature,
            final CCreature target) {

        return creature != null
                && target != null
                && !target.isDead()
                && target.getCurrentHp() > 0
                && target.getMapId()
                        == creature.getMapId();
    }

    private static boolean withinDistanceSquared(
            final int x0,
            final int y0,
            final int x1,
            final int y1,
            final int distance) {

        final long dx = (long) x1 - x0;
        final long dy = (long) y1 - y0;
        final long d = Math.max(0, distance);

        return dx * dx + dy * dy
                <= d * d;
    }

    static final long NO_POS = Long.MIN_VALUE;
    static final byte KIND_NONE = 0;
    static final byte KIND_COMBAT = 1;
    static final byte KIND_FOLLOW = 2;
    static final byte KIND_FORMATION = 3;

    private static long actionMoveKey(final CNPC npc) {
        return ((long) npc.getId() << 32) ^ (npc.getMapId() & 0xffffffffL);
    }

    static boolean hasActionMoveState(final CNPC npc) {
        return npc != null && npc.getId() != 0
                && npc._actionMoveKey == actionMoveKey(npc);
    }

    static void initActionMoveState(final CNPC npc) {
        if (hasActionMoveState(npc)) return;
        clearActionMoveState(npc);
        npc._actionMoveKey = actionMoveKey(npc);
    }

    public static void clearActionMoveState(final CNPC npc) {
        if (npc == null) return;
        npc._actionMoveKey = 0L;
        npc._actionMoveKind = KIND_NONE;
        npc._actionMoveAnchorId = 0;
        npc._actionMoveAnchorPos = NO_POS;
        npc._actionMoveGoalPos = NO_POS;
        npc._actionMovePassingUntil = 0L;
        npc._actionMovePreviousOrigin = NO_POS;
        npc._actionMoveNoProgress = 0;
        npc._actionMoveRejectedMeleeMask = 0;
        npc._actionMoveWaitUntil = 0L;
        npc._actionMoveWaitReason = 0;
    }

    static long pack(final int x, final int y) {
        return ((long) x << 32) ^ (y & 0xffffffffL);
    }

    static int unpackX(final long packed) {
        return (int) (packed >> 32);
    }

    static int unpackY(final long packed) {
        return (int) packed;
    }

    static boolean reportChaseStep(final CNPC npc,
            final CCreature target, final int beforeX, final int beforeY,
            final int afterX, final int afterY) {
        if (npc == null || target == null || npc.getId() == 0
                || (beforeX == afterX && beforeY == afterY)) {
            return false;
        }
        SetMoving.initActionMoveState(npc);
        final long targetPos = SetMoving.pack(target.getX(), target.getY());
        if (npc._actionMoveKind != SetMoving.KIND_COMBAT
                || npc._actionMoveAnchorId != target.getId()
                || npc._actionMoveAnchorPos != targetPos) {
            npc._actionMoveKind = SetMoving.KIND_COMBAT;
            npc._actionMoveAnchorId = target.getId();
            npc._actionMoveAnchorPos = targetPos;
            npc._actionMoveGoalPos = SetMoving.NO_POS;
            npc._actionMovePassingUntil = 0L;
            npc._actionMoveRejectedMeleeMask = 0;
            npc._actionMoveWaitUntil = 0L;
            npc._actionMoveWaitReason = 0;
            npc._actionMovePreviousOrigin = SetMoving.NO_POS;
            npc._actionMoveNoProgress = 0;
        }
        final boolean reversed = npc._actionMovePreviousOrigin != SetMoving.NO_POS
                && npc._actionMovePreviousOrigin == SetMoving.pack(afterX, afterY);
        final int reversals = reversed
                ? Math.min(2, (npc._actionMoveNoProgress & 0xff) + 1) : 0;
        npc._actionMovePreviousOrigin = SetMoving.pack(beforeX, beforeY);
        npc._actionMoveNoProgress = (byte) reversals;
        if (reversals < 2) return false;
        npc._actionMovePreviousOrigin = SetMoving.NO_POS;
        npc._actionMoveNoProgress = 0;
        return true;
    }

    static void setPassingDestination(final CNPC npc,
            final CCreature target, final int x, final int y,
            final long untilMs) {
        if (npc == null || target == null || npc.getId() == 0) return;
        SetMoving.initActionMoveState(npc);
        npc._actionMoveKind = SetMoving.KIND_COMBAT;
        npc._actionMoveAnchorId = target.getId();
        npc._actionMoveAnchorPos = SetMoving.pack(target.getX(), target.getY());
        npc._actionMoveGoalPos = SetMoving.pack(x, y);
        npc._actionMovePassingUntil = untilMs;
    }

    static long getPassingDestination(final CNPC npc,
            final CCreature target, final long nowMs) {
        if (npc == null || target == null || npc.getId() == 0) return SetMoving.NO_POS;
        if (!SetMoving.hasActionMoveState(npc)
                || npc._actionMoveKind != SetMoving.KIND_COMBAT
                || npc._actionMoveAnchorId != target.getId()
                || npc._actionMoveAnchorPos != SetMoving.pack(target.getX(), target.getY())
                || nowMs >= npc._actionMovePassingUntil) {
            if (SetMoving.hasActionMoveState(npc)
                    && npc._actionMoveKind == KIND_COMBAT) {
                npc._actionMoveGoalPos = NO_POS;
                npc._actionMovePassingUntil = 0L;
            }
            return SetMoving.NO_POS;
        }
        return npc._actionMoveGoalPos;
    }

    static void clearPassingDestination(final CNPC npc) {
        if (npc == null || npc.getId() == 0) return;
        if (SetMoving.hasActionMoveState(npc) && npc._actionMoveKind == SetMoving.KIND_COMBAT) {
            npc._actionMoveGoalPos = SetMoving.NO_POS;
            npc._actionMovePassingUntil = 0L;
        }
    }

    static void clearProgress(final CNPC npc) {
        if (npc == null || npc.getId() == 0) {
            return;
        }

        if (SetMoving.hasActionMoveState(npc)) {
            npc._actionMoveNoProgress = 0;
            npc._actionMovePreviousOrigin = SetMoving.NO_POS;
        }
    }
}
