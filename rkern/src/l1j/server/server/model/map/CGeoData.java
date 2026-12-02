package l1j.server.server.model.map;

/** Attack line of sight on the map's projectile edges. */
public final class CGeoData {
    private CGeoData() {}

    /** The attack must be visible in both directions. A door target may occupy a closed destination. */
    public static boolean CanSee(L1Map map, int startX, int startY, int targetX, int targetY, boolean targetIsDoor) {
        if (!targetIsDoor && map.isClosedDoorCached(targetX, targetY)) return false;
        if (startX == targetX && startY == targetY) return map.isInMap(startX, startY);
        return map.isRayTraceable(startX, startY, targetX, targetY)
                && map.isRayTraceable(targetX, targetY, startX, startY);
    }
}
