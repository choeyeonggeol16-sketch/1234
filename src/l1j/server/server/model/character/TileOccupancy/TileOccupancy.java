package l1j.server.server.model.character.TileOccupancy;

import l1j.server.server.model.map.CMap;

public final class TileOccupancy {

    private static final TileOccupancy INSTANCE = new TileOccupancy();
    public static TileOccupancy getInstance() { return INSTANCE; }

    private TileOccupancy() {}

    // Both creature types MUST use the same coordinate gate for a final tile claim.
    // Fixed-size stripes limit contention without a map-wide lock or hot-path allocation.
    private static final int CROSS_MASK = 4095;
    private static final Object[] CROSS_GATES = createCrossGates();

    private static Object[] createCrossGates() {
        final Object[] gates = new Object[CROSS_MASK + 1];
        for (int i = 0; i < gates.length; i++) {
            gates[i] = new Object();
        }
        return gates;
    }

    static int gateIndex(int mapId, int x, int y) {
        int h = mapId * 0x9e3779b9;
        h ^= x * 0x85ebca6b;
        h ^= y * 0xc2b2ae35;
        h ^= h >>> 16;
        return h & CROSS_MASK;
    }

    static Object gate(int index) { return CROSS_GATES[index]; }

    private boolean peerClear(int mapId, int x, int y, int actorId) {
        final TileOccupancyNpc other = TileOccupancyNpc.getInstance();
        final short map = (short) mapId;
        final int occupied = other.getOccupier(map, x, y);
        if (occupied != 0 && occupied != actorId) return false;
        final int reserved = other.getReservedBy(map, x, y);
        return reserved == 0 || reserved == actorId;
    }

    // Call only with BOTH source and destination coordinate gates held.
    private boolean moveGuarded(MapContext ctx, int mapId,
                                int sx, int sy, int dx, int dy, int actorId) {
        return peerClear(mapId, dx, dy, actorId)
                && ctx.move(ctx.getKey(sx, sy), ctx.getKey(dx, dy), actorId);
    }

    private static final class MapContext extends TileOccupancyContext {
        MapContext(CMap terrain) {
            super(terrain, 128, 2048);
        }

        @Override
        boolean canClaimAfterGhostCheck(long current, int previous, int actorId) {
            return current == 0 || current == previous || current == actorId;
        }
    }

    private final TileContextRegistry<MapContext> registry =
            new TileContextRegistry<>(MapContext[]::new, MapContext::new);

    private MapContext peekContext(int id) {
        return registry.peekContext(id);
    }

    private MapContext getContext(int id) {
        return registry.getContext(id);
    }

    public void retireMap(CMap terrain) {
        registry.retireMap(terrain);
    }

    // =========================================================
    // Public APIs
    // =========================================================

    public int getOccupier(int mapId, int x, int y) {
        final MapContext ctx = peekContext(mapId);
        return ctx == null ? 0 : ctx.liveOccupier(x, y);
    }

    public boolean tryOccupyNow(int mapId, int x, int y, int objectId) {
        return tryOccupyNow(getContext(mapId), mapId, x, y, objectId);
    }

    public boolean tryOccupyNow(CMap terrain, int x, int y, int objectId) {
        if (terrain == null) return false;
        final int mapId = terrain.getId();
        final MapContext ctx = getContext(mapId);
        if (ctx == null || ctx.terrain != terrain) return false;
        return tryOccupyNow(ctx, mapId, x, y, objectId);
    }

    private boolean tryOccupyNow(MapContext ctx, int mapId, int x, int y, int objectId) {
        if (objectId == 0) return false;
        if (ctx == null) return false;
        synchronized (gate(gateIndex(mapId, x, y))) {
            return peerClear(mapId, x, y, objectId)
                    && ctx.reservationClear(ctx.getKey(x, y), objectId)
                    && ctx.tryOccupy(ctx.getKey(x, y), objectId);
        }
    }

    public void releaseNow(int mapId, int x, int y, int objectId) {
        releaseNow(peekContext(mapId), mapId, x, y, objectId);
    }

    public void releaseNow(CMap terrain, int x, int y, int objectId) {
        if (terrain == null) return;
        final int mapId = terrain.getId();
        final MapContext ctx = peekContext(mapId);
        if (ctx == null || ctx.terrain != terrain) return;
        releaseNow(ctx, mapId, x, y, objectId);
    }

    private void releaseNow(MapContext ctx, int mapId, int x, int y, int objectId) {
        if (objectId == 0) return;
        if (ctx == null) return;
        synchronized (gate(gateIndex(mapId, x, y))) {
            ctx.release(ctx.getKey(x, y), objectId);
        }
    }

    public boolean moveRelaxed(int mapId, int oldX, int oldY,
                               int newX, int newY, int objectId) {
        if (objectId == 0) return false;
        final MapContext ctx = getContext(mapId);
        if (ctx == null) return false;
        final int a = gateIndex(mapId, oldX, oldY);
        final int b = gateIndex(mapId, newX, newY);
        synchronized (gate(Math.min(a, b))) {
            synchronized (gate(Math.max(a, b))) {
                return moveGuarded(ctx, mapId, oldX, oldY, newX, newY, objectId);
            }
        }
    }

    public boolean teleportRelaxed(int oldMapId, int oldX, int oldY,
                                   int newMapId, int newX, int newY, int objectId) {
        if (objectId == 0) return false;
        final MapContext dst = getContext(newMapId);
        if (dst == null) return false;
        final MapContext src = peekContext(oldMapId);
        final int a = gateIndex(oldMapId, oldX, oldY);
        final int b = gateIndex(newMapId, newX, newY);
        synchronized (gate(Math.min(a, b))) {
            synchronized (gate(Math.max(a, b))) {
                return peerClear(newMapId, newX, newY, objectId)
                        && dst.teleportGuarded(src, oldX, oldY, newX, newY, objectId);
            }
        }
    }

    public boolean canMoveTo(int mapId, int x, int y, int objectId, long reserveTtlMs) {
        if (objectId == 0) return false;
        final MapContext ctx = getContext(mapId);
        if (ctx == null) return false;
        synchronized (gate(gateIndex(mapId, x, y))) {
            if (!peerClear(mapId, x, y, objectId)) return false;
            final int occ = ctx.getOccupier(ctx.getKey(x, y));
            if (occ != 0 && occ != objectId && !isGhostOccupier(occ)) return false;
            return ctx.tryReserve(ctx.getKey(x, y), objectId,
                    reserveTtlMs, System.currentTimeMillis());
        }
    }

    public boolean commitMove(int mapId, int oldX, int oldY,
                              int newX, int newY, int objectId) {
        if (objectId == 0) return false;
        final MapContext ctx = getContext(mapId);
        if (ctx == null) return false;
        final int a = gateIndex(mapId, oldX, oldY);
        final int b = gateIndex(mapId, newX, newY);
        final long dstKey = ctx.getKey(newX, newY);
        synchronized (gate(Math.min(a, b))) {
            synchronized (gate(Math.max(a, b))) {
                try {
                    return moveGuarded(ctx, mapId, oldX, oldY, newX, newY, objectId);
                } finally {
                    ctx.releaseReserve(dstKey, objectId);
                }
            }
        }
    }

    public void cancelMove(int mapId, int newX, int newY, int objectId) {
        cancelMove(peekContext(mapId), mapId, newX, newY, objectId);
    }

    public void cancelMove(CMap terrain, int newX, int newY, int objectId) {
        if (terrain == null) return;
        final int mapId = terrain.getId();
        final MapContext ctx = peekContext(mapId);
        if (ctx == null || ctx.terrain != terrain) return;
        cancelMove(ctx, mapId, newX, newY, objectId);
    }

    private void cancelMove(MapContext ctx, int mapId, int newX, int newY, int objectId) {
        if (ctx == null) return;
        synchronized (gate(gateIndex(mapId, newX, newY))) {
            ctx.releaseReserve(ctx.getKey(newX, newY), objectId);
        }
    }

    public int getReservedBy(int mapId, int x, int y) {
        final MapContext ctx = peekContext(mapId);
        return ctx == null ? 0 : ctx.reservationOwner(ctx.getKey(x, y));
    }

    public void resetAll() {
        registry.resetAll();
    }

    public void destroy() {
        resetAll();
    }

    // =========================================================
    // Ghost Detection & Safe Cleanup
    // =========================================================

    public boolean isGhostOccupier(int occupierId) {
        return TileOccupancyContext.isGhostOccupier(occupierId);
    }

}
