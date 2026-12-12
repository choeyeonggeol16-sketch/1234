package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.map.CMap;

public final class dFlee {
    static final int DEFAULT_DISTANCE_TILES = 15;
    private static final long RETRY_MS = 1000L;

    private static final int[] DX = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final int[] DY = {-1, -1, 0, 1, 1, 1, 0, -1};
    private static final WorldCollisionHash COLLISION =
            WorldCollisionHash.getInstance();

    private dFlee() {
    }

    public static byte dFlee(
            final CNPC creature,
            final CCreature target) {
        if (creature == null || target == null || !validActor(creature)) {
            return CNpcController.RESULT_INVALID;
        }
        if (!validTarget(creature, target)) {
            return CNpcController.RESULT_DONE;
        }
        final int distance = creature.getTileLineDistance(target);
        if (reachedDistance(distance, DEFAULT_DISTANCE_TILES, false)) {
            return CNpcController.RESULT_DONE;
        }
        return moveAway(creature, target);
    }

    public static byte dFleeEx(
            final CNPC creature,
            final int targetObjectId,
            final int fleeDistanceTiles) {
        if (creature == null || targetObjectId <= 0) {
            return CNpcController.RESULT_INVALID;
        }
        final CWorldObject object = CWorld.getInstance().findObject(targetObjectId);
        return dFleeEx(creature,
                object instanceof CCreature ? (CCreature) object : null,
                fleeDistanceTiles);
    }

    /** Direct target form for already-resolved CIO action targets. */
    public static byte dFleeEx(
            final CNPC creature,
            final CCreature target,
            final int fleeDistanceTiles) {
        if (creature == null || target == null
                || !validActor(creature) || !validTarget(creature, target)) {
            return CNpcController.RESULT_INVALID;
        }
        final int distance = creature.getTileLineDistance(target);
        if (reachedDistance(distance, fleeDistanceTiles, true)) {
            return CNpcController.RESULT_DONE;
        }
        return moveAway(creature, target);
    }

    // Normal flee uses >=; native dFleeEx uses strictly >.
    static boolean reachedDistance(
            final int distance,
            final int fleeDistance,
            final boolean extended) {
        return extended ? distance > fleeDistance : distance >= fleeDistance;
    }

    private static boolean validActor(final CNPC creature) {
        return !creature.isDead() && creature.getCurrentHp() > 0;
    }

    private static boolean validTarget(
            final CNPC creature, final CCreature target) {
        return !target.isDead() && target.getCurrentHp() > 0
                && target.getMapId() == creature.getMapId();
    }

    private static byte moveAway(
            final CNPC creature,
            final CCreature target) {
        if (!creature.isMovable()) {
            CNpcController.sleep(creature, RETRY_MS);
            return CNpcController.RESULT_RUNNING;
        }
        final int heading = chooseEscapeHeading(creature, target);
        if (heading >= 0 && CNpcMoveAction.moveOneStep(creature, heading)) {
            CNpcController.sleep(creature,
                    Math.max(RETRY_MS, creature.getSleepTime()));
        } else {
            // A reservation can be taken after the side-effect-free probe.
            // One direction commit attempt per owner tick, as in native
            // SendMovePacket(); no repeated commit attempts after a collision.
            CNpcController.sleep(creature, RETRY_MS);
        }
        return CNpcController.RESULT_RUNNING;
    }

    /**
     * Pure heading probe using L1 map geodata and the actual shared tile
     * occupancy/reservation map. There is no move or allocation here.
     */
    static int chooseEscapeHeading(
            final CNPC creature,
            final CCreature target) {
        if (creature == null || target == null) {
            return -1;
        }
        final CMap map = creature.getMap();
        if (map == null) return -1;

        final int away = creature.getX() == target.getX()
                        && creature.getY() == target.getY()
                ? 3 // (positive x, positive y): southeast on L1 tiles.
                : creature.targetReverseDirection(target.getX(), target.getY());

        // Native shortens its ray on geometry failure. In 2D a ray shorter
        // than one tile has no destination; try adjacent outward headings.
        final int x = creature.getX();
        final int y = creature.getY();
        final int mapId = creature.getMapId();
        for (int step = 0; step < 3; step++) {
            final int heading = step == 0 ? away
                    : (away + (step == 1 ? 7 : 1)) & 7;
            final int nextX = x + DX[heading];
            final int nextY = y + DY[heading];

            if (!map.isMovePassableGeoNpc(x, y, heading)
                    || !map.isPassable(nextX, nextY)
                    || COLLISION.testStep(
                            (short) mapId, nextX, nextY, creature.getId())
                            != WorldCollisionHash.MOVE_CLEAR) {
                continue;
            }
            return heading;
        }
        return -1;
    }
}
