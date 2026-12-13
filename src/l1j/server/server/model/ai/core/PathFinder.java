// 이동 중 장애물을 확인하며 목적지나 근접 공격 위치까지의 경로를 찾는다.
package l1j.server.server.model.ai.core;

import java.util.Arrays;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.utils.GameUtils;

public final class PathFinder {

    private final long[] targetPassingPositions = new long[15];
    private final long[] leaderPassingPositions = new long[15];

    public long[] targetPassingPositions() {
        return targetPassingPositions;
    }

    public long[] leaderPassingPositions() {
        return leaderPassingPositions;
    }

    private static final boolean DEBUG_FLOW = false;

    private static final int TRACE_RAW    = 0;
    private static final int TRACE_DIRECT = 1;
    private static final int TRACE_CACHE  = 2;
    private static final int TRACE_ASTAR  = 3;

    public static final byte RESULT_NONE       = 0;
    public static final byte RESULT_STEP       = 1;
    public static final byte RESULT_SOFT_BLOCK = 2;
    public static final byte RESULT_NO_ROUTE   = 3;

    private byte lastResult = RESULT_NONE;
    private int lastBlockType = WorldCollisionHash.MOVE_CLEAR;

    public byte getLastResult() {
        return lastResult;
    }

    public int getLastBlockType() {
        return lastBlockType;
    }

    public static final class Node {

        public int x, y, g, h, f;
        public Node prev;

        public void reuse(int x, int y, int g, int h, Node prev) {
            this.x = x;
            this.y = y;
            this.g = g;
            this.h = h;
            this.f = g + h;
            this.prev = prev;
        }
    }

    private static final int BODY_ROUTE_RADIUS = 20;
    private static final int BODY_ROUTE_LOCAL_RADIUS = 12;
    private static final int BODY_ROUTE_SIDE = BODY_ROUTE_RADIUS * 2 + 1;
    private static final int BODY_ROUTE_CELLS = BODY_ROUTE_SIDE * BODY_ROUTE_SIDE;
    private static final int[] BODY_ROUTE_ORDER = { 0, 1, 7, 2, 6, 3, 5, 4 };
    private static final int HEADING_BITS = 4;
    private static final int NO_HEADING = (1 << HEADING_BITS) - 1;
    private static final int DISTANCE_BITS = Integer.SIZE - Integer.numberOfLeadingZeros(BODY_ROUTE_CELLS - 1);
    private static final int EPOCH_STEP = 1 << (DISTANCE_BITS + HEADING_BITS);
    private static final int ROUTE_DATA_MASK = EPOCH_STEP - 1;
    private final int[] bodyRouteCells = new int[BODY_ROUTE_CELLS];
    private final short[] bodyRouteQueue = new short[BODY_ROUTE_CELLS];
    private int bodyRouteEpoch;
    private int bodyRouteOriginX;
    private int bodyRouteOriginY;

    public void scanBodyRoute(
            final CWorldObject actor,
            final int goalX,
            final int goalY,
            final boolean stopAtGoal) {
        scanBodyRouteInternal(actor, goalX, goalY, stopAtGoal, 0);
    }

    public void scanBodyRouteToMeleeRing(
            final CWorldObject actor,
            final int targetX,
            final int targetY,
            final int candidateMask) {
        scanBodyRouteInternal(actor, targetX, targetY,
                false, candidateMask & 0xff);
    }

    private void scanBodyRouteInternal(
            final CWorldObject actor,
            final int goalX,
            final int goalY,
            final boolean stopAtGoal,
            final int candidateMask) {
        if (actor == null) {
            scanBodyRouteWindow(null, goalX, goalY, stopAtGoal, 0,
                    0, 0, BODY_ROUTE_LOCAL_RADIUS);
            return;
        }

        final int sx = actor.getX();
        final int sy = actor.getY();
        final int localRing = stopAtGoal ? 0 : localBodyRouteRing(sx, sy, goalX, goalY, candidateMask);
        if (stopAtGoal ? inBodyRouteWindow(sx, sy, goalX, goalY, BODY_ROUTE_LOCAL_RADIUS) : localRing != 0) {
            scanBodyRouteWindow(actor, goalX, goalY, stopAtGoal, localRing,
                    sx, sy, BODY_ROUTE_LOCAL_RADIUS);
            if (stopAtGoal && bodyRouteDistanceTo(goalX, goalY) >= 0) return;
            for (int heading = 0; heading < 8; heading++) {
                if ((localRing & (1 << heading)) != 0
                        && bodyRouteDistanceTo(goalX + DX[heading], goalY + DY[heading]) >= 0) {
                    return;
                }
            }
        }
        scanBodyRouteWindow(actor, goalX, goalY, stopAtGoal, candidateMask,
                (int) (((long) sx + goalX) / 2L),
                (int) (((long) sy + goalY) / 2L), BODY_ROUTE_RADIUS);
    }

    private static int localBodyRouteRing(
            final int sx, final int sy, final int x, final int y, final int candidateMask) {
        if (inBodyRouteWindow(sx, sy, x, y, BODY_ROUTE_LOCAL_RADIUS - 1)) return candidateMask;
        if (!inBodyRouteWindow(sx, sy, x, y, BODY_ROUTE_LOCAL_RADIUS + 1)) return 0;
        int local = 0;
        for (int heading = 0; heading < 8; heading++) {
            final int bit = 1 << heading;
            if ((candidateMask & bit) != 0
                    && inBodyRouteWindow(sx, sy, x + DX[heading], y + DY[heading], BODY_ROUTE_LOCAL_RADIUS)) {
                local |= bit;
            }
        }
        return local;
    }

    private static boolean inBodyRouteWindow(
            final int sx, final int sy, final int x, final int y, final int radius) {
        return Math.abs((long) x - sx) <= radius && Math.abs((long) y - sy) <= radius;
    }

    private void scanBodyRouteWindow(
            final CWorldObject actor,
            final int goalX,
            final int goalY,
            final boolean stopAtGoal,
            int remainingRingMask,
            final int centerX,
            final int centerY,
            final int radius) {
        int epoch = bodyRouteEpoch + EPOCH_STEP;
        if (epoch == 0) {
            Arrays.fill(bodyRouteCells, 0);
            epoch = EPOCH_STEP;
        }
        bodyRouteEpoch = epoch;

        bodyRouteOriginX = centerX;
        bodyRouteOriginY = centerY;
        if (actor == null) {
            return;
        }

        final short mapId = (short) actor.getMapId();
        final CMap map = CWorldMap.getInstance().getMap(mapId);
        if (map == null || map.isNull()) {
            return;
        }

        final int actorId = actor.getId();
        final WorldCollisionHash collision = WorldCollisionHash.getInstance();
        final int rootX = actor.getX() - centerX + BODY_ROUTE_RADIUS;
        final int rootY = actor.getY() - centerY + BODY_ROUTE_RADIUS;
        final int minCell = BODY_ROUTE_RADIUS - radius;
        final int maxCell = BODY_ROUTE_RADIUS + radius;
        if (rootX < minCell || rootX > maxCell
                || rootY < minCell || rootY > maxCell) return;
        final int root = rootY * BODY_ROUTE_SIDE + rootX;
        bodyRouteCells[root] = epoch | NO_HEADING;
        int read = 0;
        int write = 1;
        bodyRouteQueue[0] = (short) root;

        final int favored = GameUtils.headingFromDelta(
                Integer.compare(goalX, actor.getX()),
                Integer.compare(goalY, actor.getY()));
        final int preferred = favored < 0 ? 0 : favored;

        while (read < write) {
            final int at = bodyRouteQueue[read++];
            final int cx = at % BODY_ROUTE_SIDE;
            final int cy = at / BODY_ROUTE_SIDE;
            final int x = bodyRouteOriginX + cx - BODY_ROUTE_RADIUS;
            final int y = bodyRouteOriginY + cy - BODY_ROUTE_RADIUS;
            final int cell = bodyRouteCells[at];
            final int nextStep = (cell & ~NO_HEADING) + (1 << HEADING_BITS);
            final int firstHeading = cell & NO_HEADING;

            for (int i = 0; i < 8; i++) {
                final int heading = (preferred + BODY_ROUTE_ORDER[i]) & 7;
                final int nx = cx + DX[heading];
                final int ny = cy + DY[heading];
                if (nx < minCell || ny < minCell
                        || nx > maxCell || ny > maxCell) {
                    continue;
                }
                final int index = ny * BODY_ROUTE_SIDE + nx;
                if ((bodyRouteCells[index] & ~ROUTE_DATA_MASK) == epoch) {
                    continue;
                }
                final int worldX = x + DX[heading];
                final int worldY = y + DY[heading];
                if (!PathNodeWorld.isStepPassableStrict(map, x, y, heading)
                        || !collision.canEnter(mapId, worldX, worldY, actorId)) {
                    continue;
                }
                if (DX[heading] != 0 && DY[heading] != 0
                        && !collision.canEnter(mapId, x + DX[heading], y, actorId)
                        && !collision.canEnter(mapId, x, y + DY[heading], actorId)) {
                    continue;
                }
                bodyRouteCells[index] = nextStep | (at == root ? heading : firstHeading);
                if (stopAtGoal && worldX == goalX && worldY == goalY) {
                    return;
                }
                if (remainingRingMask != 0) {
                    final int ox = worldX - goalX;
                    final int oy = worldY - goalY;
                    if (ox >= -1 && ox <= 1
                            && oy >= -1 && oy <= 1
                            && (ox | oy) != 0) {
                        final int ringHeading = GameUtils.headingFromDelta(ox, oy);
                        if (ringHeading >= 0) {
                            remainingRingMask &= ~(1 << ringHeading);
                            if (remainingRingMask == 0) {
                                return;
                            }
                        }
                    }
                }
                bodyRouteQueue[write++] = (short) index;
            }
        }
    }

    public int bodyRouteDistanceTo(final int x, final int y) {
        final int dx = x - bodyRouteOriginX + BODY_ROUTE_RADIUS;
        final int dy = y - bodyRouteOriginY + BODY_ROUTE_RADIUS;
        if (dx < 0 || dx >= BODY_ROUTE_SIDE
                || dy < 0 || dy >= BODY_ROUTE_SIDE) {
            return -1;
        }
        final int index = dy * BODY_ROUTE_SIDE + dx;
        final int cell = bodyRouteCells[index];
        return (cell & ~ROUTE_DATA_MASK) == bodyRouteEpoch
                ? (cell & ROUTE_DATA_MASK) >>> HEADING_BITS : -1;
    }

    public int bodyRouteFirstHeadingTo(final int x, final int y) {
        final int dx = x - bodyRouteOriginX + BODY_ROUTE_RADIUS;
        final int dy = y - bodyRouteOriginY + BODY_ROUTE_RADIUS;
        if (dx < 0 || dx >= BODY_ROUTE_SIDE
                || dy < 0 || dy >= BODY_ROUTE_SIDE) {
            return -1;
        }
        final int index = dy * BODY_ROUTE_SIDE + dx;
        final int cell = bodyRouteCells[index];
        final int heading = cell & NO_HEADING;
        return (cell & ~ROUTE_DATA_MASK) == bodyRouteEpoch && heading != NO_HEADING
                ? heading : -1;
    }

    public static boolean DEBUG_PATH = false;
    public static boolean DEBUG_DIAG_REJECT = false;

    public static int diagAllowCount;
    public static int diagRejectCount;

    private static final int ROUTE_CACHE_SIZE = 4096;
    private static final int ROUTE_CACHE_MASK = ROUTE_CACHE_SIZE - 1;

    private static final int NATIVE_ASTAR_MAX_DISTANCE = 40;

    private static final int ROUTE_TARGET_DRIFT = 4;
    private static final int ROUTE_ACTOR_DRIFT = 4;

    private static final class FollowRoutes {
        final long[] key = new long[ROUTE_CACHE_SIZE];
        final long[] target = new long[ROUTE_CACHE_SIZE];
        final long[] waypoint = new long[ROUTE_CACHE_SIZE];
        final long[] last = new long[ROUTE_CACHE_SIZE];
    }
    private FollowRoutes followRoutes;

    private static final class NativeRoutes {
        final long[] key = new long[ROUTE_CACHE_SIZE];
        final long[] waypoint = new long[ROUTE_CACHE_SIZE];
    }
    private NativeRoutes nativeRoutes;

    private static final int CHASE_ARMED = 1;
    private static final int CHASE_CONSUMED = 2;
    private static final int CHASE_PRESENT = 4;
    private final int[] initialChase = new int[ROUTE_CACHE_SIZE];

    private boolean lastNativeAstarBuilt;

    private static final int[] DX =
            { 0, 1, 1, 1, 0, -1, -1, -1 };
    private static final int[] DY =
            { -1, -1, 0, 1, 1, 1, 0, -1 };

    private final Node source = new Node();
    private final Node next = new Node();
    private final Node nativeDestination = new Node();

    public Node searchTail(
            final CWorldObject actor,
            final int targetX,
            final int targetY,
            final int mapId,
            final boolean useObjects) {

        if (!useObjects) {
            lastResult = RESULT_NO_ROUTE;
            lastBlockType = WorldCollisionHash.MOVE_CLEAR;
            lastNativeAstarBuilt = false;

            observeInitialChaseActor(actor);

            if (actor == null || actor.getMapId() != mapId) {
                return null;
            }

            final int distance =
                    chebyshev(
                            actor.getX(),
                            actor.getY(),
                            targetX,
                            targetY);

            final boolean hasGraph =
                    PathNodeMaps.contains(mapId);

            if (!hasGraph) {
                return searchNativeDirectDestination(
                        actor,
                        targetX,
                        targetY,
                        mapId,
                        distance,
                        "NO_GRAPH");
            }

            if (distance > NATIVE_ASTAR_MAX_DISTANCE) {
                return searchNativeMacroDestination(
                        actor,
                        targetX,
                        targetY,
                        mapId);
            }

            return searchNativeDestination(
                    actor,
                    targetX,
                    targetY,
                    mapId,
                    PathNodeWorld.SEARCH_LIMIT_MOVE_TO_TARGET);
        }

        return searchLegacyStep(
                actor,
                targetX,
                targetY,
                mapId,
                useObjects);
    }

    private Node searchNativeDirectDestination(
            final CWorldObject actor,
            final int targetX,
            final int targetY,
            final int mapId,
            final int distance,
            final String reason) {

        lastResult = RESULT_NO_ROUTE;
        lastBlockType = WorldCollisionHash.MOVE_CLEAR;

        if (actor == null || actor.getMapId() != mapId) {
            return null;
        }

        final int sx = actor.getX();
        final int sy = actor.getY();

        if (sx == targetX && sy == targetY) {
            clearNativeWaypoint(actor, mapId);
            lastResult = RESULT_NONE;
            return null;
        }

        final CMap map =
                CWorldMap.getInstance().getMap((short) mapId);

        if (map == null) {
            clearNativeWaypoint(actor, mapId);
            return null;
        }

        clearNativeWaypoint(actor, mapId);

        nativeDestination.reuse(
                targetX,
                targetY,
                0,
                0,
                null);

        lastResult = RESULT_STEP;

        if (DEBUG_FLOW) {
            System.out.println(
                    "[NPC-PATH] mode=RAW result=DEST"
                    + " bypass=" + reason
                    + " actor=" + actor.getId()
                    + " map=" + mapId
                    + " from=" + sx + "," + sy
                    + " dest=" + targetX + "," + targetY
                    + " target=" + targetX + "," + targetY
                    + " distance=" + distance);
        }

        return nativeDestination;
    }

    private Node searchNativeMacroDestination(
            final CWorldObject actor,
            final int targetX,
            final int targetY,
            final int mapId) {

        return searchNativeDestination(
                actor,
                targetX,
                targetY,
                mapId,
                PathNodeWorld.SEARCH_LIMIT_LONG);
    }

    private Node searchNativeDestination(
            final CWorldObject actor,
            final int targetX,
            final int targetY,
            final int mapId,
            final int maxExpansions) {

        lastResult = RESULT_NO_ROUTE;
        lastBlockType = WorldCollisionHash.MOVE_CLEAR;

        if (actor == null || actor.getMapId() != mapId) {
            return null;
        }

        final int sx = actor.getX();
        final int sy = actor.getY();

        if (sx == targetX && sy == targetY) {
            lastResult = RESULT_NONE;
            return null;
        }

        final CMap map =
                CWorldMap.getInstance().getMap((short) mapId);

        if (map == null) {
            return null;
        }

        long destination =
                getNativeWaypoint(
                        actor,
                        mapId,
                        sx,
                        sy);

        int traceMode = TRACE_CACHE;

        if (destination == PathNodeWorld.NO_PATH) {
            destination =
                    PathNodeWorld.getInstance().pathFind(
                            mapId,
                            sx,
                            sy,
                            targetX,
                            targetY,
                            maxExpansions);

            if (destination == PathNodeWorld.NO_PATH) {
                clearNativeWaypoint(actor, mapId);
                lastResult = RESULT_NO_ROUTE;

                if (DEBUG_FLOW) {
                    System.out.println(
                            "[NPC-PATH] mode=ASTAR_FAIL"
                            + " actor=" + actor.getId()
                            + " map=" + mapId
                            + " from=" + sx + "," + sy
                            + " target=" + targetX + "," + targetY
                            + " distance="
                            + chebyshev(
                                    sx, sy,
                                    targetX, targetY));
                }

                return null;
            }

            final int dx =
                    PathNodeWorld.unpackX(destination);
            final int dy =
                    PathNodeWorld.unpackY(destination);

            if (dx == targetX && dy == targetY) {
                traceMode = TRACE_DIRECT;
            } else {
                traceMode = TRACE_ASTAR;
                lastNativeAstarBuilt = true;
                cacheNativeWaypoint(
                        actor,
                        mapId,
                        destination);
            }
        }

        final int destX =
                PathNodeWorld.unpackX(destination);
        final int destY =
                PathNodeWorld.unpackY(destination);

        nativeDestination.reuse(
                destX,
                destY,
                0,
                0,
                null);

        lastResult = RESULT_STEP;

        if (DEBUG_FLOW) {
            System.out.println(
                    "[NPC-PATH] mode=" + traceModeName(traceMode)
                    + " result=DEST"
                    + " actor=" + actor.getId()
                    + " map=" + mapId
                    + " from=" + sx + "," + sy
                    + " dest=" + destX + "," + destY
                    + " target=" + targetX + "," + targetY);
        }

        return nativeDestination;
    }

    private Node searchLegacyStep(CWorldObject actor, int targetX, int targetY, int mapId, boolean useObjects) {
        lastResult = RESULT_NO_ROUTE;
        lastBlockType = WorldCollisionHash.MOVE_CLEAR;

        if (actor == null || actor.getMapId() != mapId) {
            return null;
        }

        final int sx = actor.getX();
        final int sy = actor.getY();

        if (sx == targetX && sy == targetY) {
            lastResult = RESULT_NONE;
            return null;
        }

        final CMap map = CWorldMap.getInstance().getMap((short) mapId);

        if (map == null) {
            return null;
        }

        final int targetDistance =
                chebyshev(sx, sy, targetX, targetY);

        int localTargetX = targetX;
        int localTargetY = targetY;
        int traceMode = TRACE_RAW;

        if (PathNodeMaps.contains(mapId)) {
            if (PathNodeWorld.moveStraight(map, sx, sy, targetX, targetY)) {
                traceMode = TRACE_DIRECT;
                clearCachedWaypoint(actor, mapId);

                if (DEBUG_FLOW) {
                    System.out.println(
                            "[NPC-PATH] mode=DIRECT"
                            + " actor=" + actor.getId()
                            + " map=" + mapId
                            + " from=" + sx + "," + sy
                            + " target=" + targetX + "," + targetY
                            + " distance=" + targetDistance);
                }
            } else {
                long waypoint = getCachedWaypoint(
                        actor, mapId,
                        sx, sy,
                        targetX, targetY);

                if (waypoint != PathNodeWorld.NO_PATH) {
                    traceMode = TRACE_CACHE;
                    if (DEBUG_FLOW) {
                        System.out.println(
                                "[NPC-PATH] mode=CACHE_HIT"
                                + " actor=" + actor.getId()
                                + " map=" + mapId
                                + " from=" + sx + "," + sy
                                + " target=" + targetX + "," + targetY
                                + " waypoint="
                                + PathNodeWorld.unpackX(waypoint) + ","
                                + PathNodeWorld.unpackY(waypoint));
                    }
                } else {
                    if (DEBUG_FLOW) {
                        System.out.println(
                                "[NPC-PATH] mode=ASTAR_REQ"
                                + " actor=" + actor.getId()
                                + " map=" + mapId
                                + " from=" + sx + "," + sy
                                + " target=" + targetX + "," + targetY
                                + " distance=" + targetDistance);
                    }

                    waypoint = PathNodeWorld.getInstance().pathFindBlocked(
                            mapId, map, sx, sy, targetX, targetY);

                    if (waypoint != PathNodeWorld.NO_PATH) {
                        traceMode = TRACE_ASTAR;
                        cacheWaypoint(actor, mapId, sx, sy, targetX, targetY, waypoint);

                        if (DEBUG_FLOW) {
                            System.out.println(
                                    "[NPC-PATH] mode=ASTAR_OK"
                                    + " actor=" + actor.getId()
                                    + " map=" + mapId
                                    + " from=" + sx + "," + sy
                                    + " target=" + targetX + "," + targetY
                                    + " waypoint="
                                    + PathNodeWorld.unpackX(waypoint) + ","
                                    + PathNodeWorld.unpackY(waypoint));
                        }
                    }
                }

                if (waypoint == PathNodeWorld.NO_PATH) {
                    clearCachedWaypoint(actor, mapId);
                    lastResult = RESULT_NO_ROUTE;

                    if (DEBUG_FLOW) {
                        System.out.println(
                                "[NPC-PATH] mode=ASTAR_FAIL"
                                + " actor=" + actor.getId()
                                + " map=" + mapId
                                + " from=" + sx + "," + sy
                                + " target=" + targetX + "," + targetY
                                + " distance=" + targetDistance);
                    }
                    return null;
                } else {
                    localTargetX = PathNodeWorld.unpackX(waypoint);
                    localTargetY = PathNodeWorld.unpackY(waypoint);
                }
            }
        }

        final int stepTargetX = localTargetX;
        final int stepTargetY = localTargetY;

        final int heading = projectedStraightHeading(
                map,
                sx, sy,
                stepTargetX, stepTargetY);

        if (heading < 0) {
            clearCachedWaypoint(actor, mapId);
            lastResult = RESULT_NO_ROUTE;

            if (DEBUG_FLOW) {
                System.out.println(
                        "[NPC-PATH] mode=" + traceModeName(traceMode)
                        + " result=STATIC_SEGMENT_BROKEN"
                        + " actor=" + actor.getId()
                        + " from=" + sx + "," + sy
                        + " target=" + targetX + "," + targetY
                        + " stepTarget=" + stepTargetX + "," + stepTargetY);
            }
            return null;
        }

        final int nx = sx + DX[heading];
        final int ny = sy + DY[heading];
        final int stepCost =
                (DX[heading] != 0 && DY[heading] != 0)
                        ? 14
                        : 10;

        source.reuse(sx, sy, 0, 0, null);
        next.reuse(nx, ny, stepCost, 0, source);

        if (DEBUG_FLOW) {
            System.out.println(
                    "[NPC-PATH] mode=" + traceModeName(traceMode)
                    + " result=STEP"
                    + " actor=" + actor.getId()
                    + " from=" + sx + "," + sy
                    + " to=" + nx + "," + ny
                    + " target=" + targetX + "," + targetY
                    + " stepTarget=" + stepTargetX + "," + stepTargetY
                    + " distance=" + targetDistance);
        }

        lastResult = RESULT_STEP;
        return next;
    }

    public int getXY(int heading, boolean xAxis) {
        return xAxis ? DX[heading] : DY[heading];
    }

    public int calcheading(int myX, int myY, int targetX, int targetY) {
        return GameUtils.headingFromDelta(
                Integer.compare(targetX, myX),
                Integer.compare(targetY, myY));
    }

    public void armInitialChaseAstarTransition(
            final CWorldObject actor) {

        if (!lastNativeAstarBuilt
                || actor == null
                || actor.getId() == 0) {
            return;
        }

        final int actorId = actor.getId();
        final int slot = routeSlot(actorId);

        final int owner = chaseOwner(actorId);
        if (initialChase[slot] == owner) {
            initialChase[slot] = owner | CHASE_ARMED;
        }
    }

    public boolean consumeInitialChaseAstarTransition(
            final CWorldObject actor) {

        if (actor == null || actor.getId() == 0) {
            return false;
        }

        final int actorId = actor.getId();
        final int slot = routeSlot(actorId);

        if (initialChase[slot] != (chaseOwner(actorId) | CHASE_ARMED)
                || nativeRoutes == null
                || nativeRoutes.key[slot] != routeKey(actorId, actor.getMapId())) {
            return false;
        }

        initialChase[slot] = (initialChase[slot] & ~CHASE_ARMED) | CHASE_CONSUMED;
        return true;
    }

    private static int chaseOwner(int actorId) {
        return actorId == 0 ? 0 : (actorId & ~ROUTE_CACHE_MASK) | CHASE_PRESENT;
    }

    private void observeInitialChaseActor(
            final CWorldObject actor) {

        if (actor == null || actor.getId() == 0) {
            return;
        }

        final int actorId = actor.getId();
        final int slot = routeSlot(actorId);

        final int owner = chaseOwner(actorId);
        if ((initialChase[slot] & ~(CHASE_ARMED | CHASE_CONSUMED)) != owner) {
            initialChase[slot] = owner;
        }
    }

    public void invalidate(CWorldObject actor, int mapId) {
        if (actor == null || actor.getId() == 0) {
            return;
        }

        final int actorId = actor.getId();
        final int slot = routeSlot(actorId);
        final long key = routeKey(actorId, mapId);

        if (followRoutes != null && followRoutes.key[slot] == key) {
            followRoutes.key[slot] = 0L;
        }
        if (nativeRoutes != null && nativeRoutes.key[slot] == key) {
            nativeRoutes.key[slot] = 0L;
        }
    }

    private long getNativeWaypoint(
            final CWorldObject actor,
            final int mapId,
            final int sx,
            final int sy) {

        final int actorId = actor.getId();
        if (actorId == 0) {
            return PathNodeWorld.NO_PATH;
        }

        final int slot = routeSlot(actorId);
        final long key = routeKey(actorId, mapId);

        if (nativeRoutes == null || nativeRoutes.key[slot] != key) {
            return PathNodeWorld.NO_PATH;
        }

        final long waypoint = nativeRoutes.waypoint[slot];
        final int wx = PathNodeWorld.unpackX(waypoint);
        final int wy = PathNodeWorld.unpackY(waypoint);

        if (sx == wx && sy == wy) {
            nativeRoutes.key[slot] = 0L;
            return PathNodeWorld.NO_PATH;
        }

        return waypoint;
    }

    private void cacheNativeWaypoint(
            final CWorldObject actor,
            final int mapId,
            final long waypoint) {

        final int actorId = actor.getId();
        if (actorId == 0) {
            return;
        }

        final int slot = routeSlot(actorId);

        if (nativeRoutes == null) nativeRoutes = new NativeRoutes();
        nativeRoutes.key[slot] = 0L;
        nativeRoutes.waypoint[slot] = waypoint;
        nativeRoutes.key[slot] = routeKey(actorId, mapId);
    }

    private void clearNativeWaypoint(
            final CWorldObject actor,
            final int mapId) {

        final int actorId = actor.getId();
        if (actorId == 0) {
            return;
        }

        final int slot = routeSlot(actorId);

        if (nativeRoutes != null && nativeRoutes.key[slot] == routeKey(actorId, mapId)) {
            nativeRoutes.key[slot] = 0L;
        }
    }

    private long getCachedWaypoint(
            CWorldObject actor,
            int mapId,
            int sx,
            int sy,
            int targetX,
            int targetY) {

        final int actorId = actor.getId();

        if (actorId == 0) {
            return PathNodeWorld.NO_PATH;
        }

        final int slot = routeSlot(actorId);
        final long key = routeKey(actorId, mapId);

        if (followRoutes == null || followRoutes.key[slot] != key) {
            return PathNodeWorld.NO_PATH;
        }

        final long anchor = followRoutes.target[slot];

        if (chebyshev(targetX, targetY, PathNodeWorld.unpackX(anchor), PathNodeWorld.unpackY(anchor)) > ROUTE_TARGET_DRIFT) {
            if (DEBUG_FLOW) {
                System.out.println(
                        "[NPC-PATH] mode=CACHE_DROP reason=TARGET_DRIFT"
                        + " actor=" + actorId
                        + " map=" + mapId
                        + " from=" + sx + "," + sy
                        + " target=" + targetX + "," + targetY
                        + " anchor=" + PathNodeWorld.unpackX(anchor) + "," + PathNodeWorld.unpackY(anchor));
            }
            followRoutes.key[slot] = 0L;
            return PathNodeWorld.NO_PATH;
        }

        final long last = followRoutes.last[slot];
        final int lastX = PathNodeWorld.unpackX(last);
        final int lastY = PathNodeWorld.unpackY(last);

        if (chebyshev(sx, sy, lastX, lastY) > ROUTE_ACTOR_DRIFT) {
            if (DEBUG_FLOW) {
                System.out.println(
                        "[NPC-PATH] mode=CACHE_DROP reason=ACTOR_DRIFT"
                        + " actor=" + actorId
                        + " map=" + mapId
                        + " from=" + sx + "," + sy
                        + " last=" + lastX + "," + lastY
                        + " target=" + targetX + "," + targetY);
            }
            followRoutes.key[slot] = 0L;
            return PathNodeWorld.NO_PATH;
        }

        final long waypoint = followRoutes.waypoint[slot];
        final int wx = PathNodeWorld.unpackX(waypoint);
        final int wy = PathNodeWorld.unpackY(waypoint);

        if (sx == wx && sy == wy) {
            if (DEBUG_FLOW) {
                System.out.println(
                        "[NPC-PATH] mode=CACHE_DROP reason=WAYPOINT_REACHED"
                        + " actor=" + actorId
                        + " map=" + mapId
                        + " at=" + sx + "," + sy
                        + " target=" + targetX + "," + targetY);
            }
            followRoutes.key[slot] = 0L;
            return PathNodeWorld.NO_PATH;
        }

        followRoutes.last[slot] = PathNodeWorld.pack(sx, sy);
        return waypoint;
    }

    private void cacheWaypoint(CWorldObject actor, int mapId, int sx, int sy, int targetX, int targetY, long waypoint) {
        final int actorId = actor.getId();

        if (actorId == 0) {
            return;
        }

        final int slot = routeSlot(actorId);

        if (followRoutes == null) followRoutes = new FollowRoutes();
        followRoutes.key[slot] = 0L;
        followRoutes.target[slot] = PathNodeWorld.pack(targetX, targetY);
        followRoutes.waypoint[slot] = waypoint;
        followRoutes.last[slot] = PathNodeWorld.pack(sx, sy);
        followRoutes.key[slot] = routeKey(actorId, mapId);
    }

    private void clearCachedWaypoint(CWorldObject actor, int mapId) {
        final int actorId = actor.getId();

        if (actorId == 0) {
            return;
        }

        final int slot = routeSlot(actorId);

        if (followRoutes != null && followRoutes.key[slot] == routeKey(actorId, mapId)) {
            followRoutes.key[slot] = 0L;
        }
    }

    private static int projectedStraightHeading(
            final CMap map,
            final int x,
            final int y,
            final int targetX,
            final int targetY) {

        final int projected = nearestVectorHeading8(
                x, y,
                targetX, targetY);

        if (projected >= 0) {
            final int nx = x + DX[projected];
            final int ny = y + DY[projected];

            if (map.isInMap(nx, ny)
                    && PathNodeWorld.moveStraight(
                            map,
                            x, y,
                            nx, ny)) {
                return projected;
            }
        }

        return PathNodeWorld.firstStraightHeading(
                map,
                x, y,
                targetX, targetY);
    }

    private static int nearestVectorHeading8(
            final int x,
            final int y,
            final int targetX,
            final int targetY) {

        final int dx = targetX - x;
        final int dy = targetY - y;

        if ((dx | dy) == 0) {
            return -1;
        }

        final int sx = Integer.compare(dx, 0);
        final int sy = Integer.compare(dy, 0);
        final long ax = Math.abs((long) dx);
        final long ay = Math.abs((long) dy);

        if (ax == 0L) {
            return sy < 0 ? 0 : 4;
        }
        if (ay == 0L) {
            return sx > 0 ? 2 : 6;
        }

        if (ax * 10000L <= ay * 4142L) {
            return sy < 0 ? 0 : 4;
        }

        if (ay * 10000L <= ax * 4142L) {
            return sx > 0 ? 2 : 6;
        }

        return GameUtils.headingFromDelta(sx, sy);
    }

    private static String traceModeName(final int mode) {
        switch (mode) {
        case TRACE_DIRECT: return "DIRECT";
        case TRACE_CACHE:  return "CACHE";
        case TRACE_ASTAR:  return "ASTAR";
        default:           return "RAW";
        }
    }

    private static long routeKey(int actorId, int mapId) {
        return ((long) actorId << 32) ^ (mapId & 0xFFFFFFFFL);
    }

    private static int routeSlot(int actorId) {
        return actorId & ROUTE_CACHE_MASK;
    }

    private static int chebyshev(int x0, int y0, int x1, int y1) {
        return Math.max(Math.abs(x1 - x0), Math.abs(y1 - y0));
    }

}
