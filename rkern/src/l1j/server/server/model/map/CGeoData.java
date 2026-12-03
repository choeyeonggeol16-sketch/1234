package l1j.server.server.model.map;

import java.lang.foreign.Arena;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;

/** Owns one immutable terrain image and the shared projectile geometry rules. */
@SuppressWarnings("preview")
public final class CGeoData {
    private final Arena arena = Arena.ofAuto();
    final MemorySegment tiles;
    final int x, y, width, height;

    CGeoData(byte[][] map, int x, int y) {
        if (map == null || map.length == 0 || map[0] == null || map[0].length == 0)
            throw new IllegalArgumentException("map is null or empty");

        this.x = x;
        this.y = y;
        width = map.length;
        height = map[0].length;
        MemorySegment writable = arena.allocate((long) width * height, 1);
        for (int ix = 0; ix < width; ix++) {
            byte[] column = map[ix];
            if (column == null || column.length != height)
                throw new IllegalArgumentException("map is not rectangular: x=" + ix);
            MemorySegment.copy(column, 0, writable, ValueLayout.JAVA_BYTE, (long) ix * height, height);
        }
        tiles = writable.asReadOnly();
    }

    CGeoData(byte[] flat, int width, int height, int x, int y) {
        if (flat == null || width <= 0 || height <= 0)
            throw new IllegalArgumentException("flatMap/size invalid");
        long size = (long) width * height;
        if (size != flat.length)
            throw new IllegalArgumentException(
                    "flatMap size mismatch: expected=" + size + ", actual=" + flat.length);

        this.x = x;
        this.y = y;
        this.width = width;
        this.height = height;
        MemorySegment writable = arena.allocate(size, 1);
        MemorySegment.copy(flat, 0, writable, ValueLayout.JAVA_BYTE, 0, flat.length);
        tiles = writable.asReadOnly();
    }

    /** The attack must be visible in both directions. A door target may occupy a closed destination. */
    public static boolean CanSee(L1Map map, int startX, int startY, int targetX, int targetY, boolean targetIsDoor) {
        if (!targetIsDoor && map.isClosedDoorCached(targetX, targetY)) return false;
        if (startX == targetX && startY == targetY) return map.isInMap(startX, startY);
        return map.isRayTraceable(startX, startY, targetX, targetY)
                && map.isRayTraceable(targetX, targetY, startX, startY);
    }
}
