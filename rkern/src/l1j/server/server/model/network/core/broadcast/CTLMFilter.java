package l1j.server.server.model.network.core.broadcast;

import l1j.server.server.model.CWorldObject;

/** L1 adaptation of the original recipient-filter role; keeps L1 tile/screen geometry. */
public final class CTLMFilter {
    private CTLMFilter() {}
    public static boolean sameWorldOther(CWorldObject origin, CWorldObject candidate) {
        return candidate != null && origin != null && candidate.getId() != origin.getId()
                && candidate.getMap() == origin.getMap();
    }
    public static boolean nearby(CWorldObject origin, CWorldObject candidate, int radius, boolean screen) {
        if (!sameWorldOther(origin, candidate)) return false;
        if (screen) return origin.isInScreen(candidate);
        if (radius == 0) return origin.isSamePoint(candidate);
        return origin.getTileLineDistance(candidate) <= radius;
    }
    /** Empty/inverted rectangles remain empty, as required by AOI delta scans. */
    public static boolean insideRectangle(int x, int y, int minX, int maxX, int minY, int maxY) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY;
    }
}
