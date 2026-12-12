package l1j.server.server.model.character.TileOccupancy;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;

public final class TileOccupancyNpc {

    private static final TileOccupancyNpc INSTANCE = new TileOccupancyNpc();
    public static TileOccupancyNpc getInstance() { return INSTANCE; }

    private TileOccupancyNpc() {}

    private boolean peerClear(short mapId, int x, int y, int actorId) {
        final TileOccupancy other = TileOccupancy.getInstance();
        final int occupied = other.getOccupier(mapId, x, y);
        if (occupied != 0 && occupied != actorId) return false;
        final int reserved = other.getReservedBy(mapId, x, y);
        return reserved == 0 || reserved == actorId;
    }

    private boolean moveGuarded(MapContext ctx, short mapId,
                                int sx, int sy, int dx, int dy, int actorId) {
        return peerClear(mapId, dx, dy, actorId)
                && ctx.reservationClear(ctx.getKey(dx, dy), actorId)
                && ctx.move(ctx.getKey(sx, sy), ctx.getKey(dx, dy), actorId);
    }

    private static final class MapContext extends TileOccupancyContext {
        MapContext(CMap terrain) {
            super(terrain, initialCapacity(terrain), 1024);
        }

        private static int initialCapacity(CMap terrain) {
            final long area = (long) terrain.getWidth() * terrain.getHeight();
            return Math.min(4096, Math.max(256, (int) Math.min(Integer.MAX_VALUE, area / 8)));
        }

        @Override
        int reservationOwner(long key) {
            final int owner = super.reservationOwner(key);
            if (owner != 0 && isGhostOccupier(owner)) {
                releaseReserve(key, owner);
                // A different owner may have claimed between the read and release.
                return super.reservationOwner(key);
            }
            return owner;
        }

        @Override
        boolean canClaimAfterGhostCheck(long current, int previous, int actorId) {
            return current == 0 || current == previous;
        }

        private void releaseDeadNpc(long key, long smartId) {
            final long stamp = lock.writeLock();
            try {
                if (cells.get(key) == (int) smartId
                        && CWorld.getInstance().findObjectBySmartId(smartId) instanceof CNPC npc
                        && npc.isDead()) {
                    cells.remove(key);
                }
            } finally {
                lock.unlockWrite(stamp);
            }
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

    public int getOccupier(short mapId, int x, int y) {
        final MapContext ctx = peekContext(mapId);
        return ctx == null ? 0 : ctx.liveOccupier(x, y);
    }

    public boolean tryOccupyNow(short mapId, int x, int y, int occupierId) {
        return tryOccupyNow(getContext(mapId), mapId, x, y, occupierId);
    }

    public boolean tryOccupyNow(CMap terrain, int x, int y, int occupierId) {
        if (terrain == null) return false;
        final short mapId = (short) terrain.getId();
        final MapContext ctx = getContext(mapId);
        if (ctx == null || ctx.terrain != terrain) return false;
        return tryOccupyNow(ctx, mapId, x, y, occupierId);
    }

    private boolean tryOccupyNow(MapContext ctx, short mapId, int x, int y, int occupierId) {
        if (occupierId == 0) return false;
        if (ctx == null) return false;
        synchronized (TileOccupancy.gate(TileOccupancy.gateIndex(mapId, x, y))) {
            return peerClear(mapId, x, y, occupierId)
                    && ctx.reservationClear(ctx.getKey(x, y), occupierId)
                    && ctx.tryOccupy(ctx.getKey(x, y), occupierId);
        }
    }

    /** Rind may share a tile only with the player selected for its landing. */
    public boolean claimLandingTile(CNPC npc, User target, CMap terrain, int x, int y) {
        final short mapId = npc.getMapId();
        final MapContext ctx = getContext(mapId);
        if (ctx == null || ctx.terrain != terrain) return false;
        synchronized (TileOccupancy.gate(TileOccupancy.gateIndex(mapId, x, y))) {
            final CWorld world = CWorld.getInstance();
            if (npc.getMap() != terrain || target.getMap() != terrain || target.getX() != x || target.getY() != y
                    || target.isDead() || target.isLogoutStarted() || world.findObject(target.getId()) != target
                    || world.findObject(npc.getId()) != npc) return false;
            final TileOccupancy players = TileOccupancy.getInstance();
            final int occupier = players.getOccupier(mapId, x, y);
            final int reserved = players.getReservedBy(mapId, x, y);
            if (occupier == target.getId()) {
                if (reserved != 0 && reserved != target.getId()) return false;
            } else if (occupier != 0 || reserved != 0 || target.isGhost() || target.isGmInvis()
                    || !target.isPlaySupportHuntingOnMap(mapId)) {
                return false;
            }
            final long key = ctx.getKey(x, y);
            return ctx.reservationClear(key, npc.getId()) && ctx.tryOccupy(key, npc.getId());
        }
    }

    public void releaseNow(short mapId, int x, int y, int occupierId) {
        releaseNow(peekContext(mapId), mapId, x, y, occupierId);
    }

    public void releaseNow(CMap terrain, int x, int y, int occupierId) {
        if (terrain == null) return;
        final short mapId = (short) terrain.getId();
        final MapContext ctx = peekContext(mapId);
        if (ctx == null || ctx.terrain != terrain) return;
        releaseNow(ctx, mapId, x, y, occupierId);
    }

    /** Deferred corpse release checks the exact registration under the cell write lock. */
    public void releaseDeadNpcTile(CMap terrain, int x, int y, long smartId) {
        if (terrain == null || smartId == 0L) return;
        final MapContext ctx = peekContext(terrain.getId());
        if (ctx != null && ctx.terrain == terrain) ctx.releaseDeadNpc(ctx.getKey(x, y), smartId);
    }

    private void releaseNow(MapContext ctx, short mapId, int x, int y, int occupierId) {
        if (occupierId == 0) return;
        if (ctx == null) return;
        synchronized (TileOccupancy.gate(TileOccupancy.gateIndex(mapId, x, y))) {
            ctx.release(ctx.getKey(x, y), occupierId);
        }
    }

    public boolean moveRelaxed(short mapId, int sx, int sy,
                               int dx, int dy, int occupierId) {
        if (occupierId == 0) return false;
        final MapContext ctx = getContext(mapId);
        if (ctx == null) return false;
        final int a = TileOccupancy.gateIndex(mapId, sx, sy);
        final int b = TileOccupancy.gateIndex(mapId, dx, dy);
        synchronized (TileOccupancy.gate(Math.min(a, b))) {
            synchronized (TileOccupancy.gate(Math.max(a, b))) {
                return moveGuarded(ctx, mapId, sx, sy, dx, dy, occupierId);
            }
        }
    }

    public boolean teleportRelaxed(short oldMapId, int oldX, int oldY,
                                   short newMapId, int newX, int newY, int occupierId) {
        if (occupierId == 0) return false;
        final MapContext dst = getContext(newMapId);
        if (dst == null) return false;
        final MapContext src = peekContext(oldMapId);
        final int a = TileOccupancy.gateIndex(oldMapId, oldX, oldY);
        final int b = TileOccupancy.gateIndex(newMapId, newX, newY);
        synchronized (TileOccupancy.gate(Math.min(a, b))) {
            synchronized (TileOccupancy.gate(Math.max(a, b))) {
                return peerClear(newMapId, newX, newY, occupierId)
                        && dst.teleportGuarded(src, oldX, oldY, newX, newY, occupierId);
            }
        }
    }

    public boolean canMoveTo(short mapId, int x, int y, int occupierId, long reserveTtlMs) {
        return canMoveTo(getContext(mapId), mapId, x, y, occupierId, reserveTtlMs);
    }

    public boolean canMoveTo(CMap terrain, int x, int y, int occupierId, long reserveTtlMs) {
        if (terrain == null) return false;
        final short mapId = (short) terrain.getId();
        final MapContext ctx = getContext(mapId);
        return ctx != null && ctx.terrain == terrain && canMoveTo(ctx, mapId, x, y, occupierId, reserveTtlMs);
    }

    private boolean canMoveTo(MapContext ctx, short mapId, int x, int y, int occupierId, long reserveTtlMs) {
        if (occupierId == 0 || ctx == null) return false;
        synchronized (TileOccupancy.gate(TileOccupancy.gateIndex(mapId, x, y))) {
            if (!peerClear(mapId, x, y, occupierId)) return false;
            final int occ = ctx.getOccupier(ctx.getKey(x, y));
            if (occ != 0 && occ != occupierId && !isGhostOccupier(occ)) return false;
            if (!ctx.reservationClear(ctx.getKey(x, y), occupierId)) return false;
            return ctx.tryReserve(ctx.getKey(x, y), occupierId,
                    reserveTtlMs, System.currentTimeMillis());
        }
    }

    public boolean commitMove(short mapId, int sx, int sy,
                              int dx, int dy, int occupierId) {
        if (occupierId == 0) return false;
        final MapContext ctx = getContext(mapId);
        if (ctx == null) return false;
        final int a = TileOccupancy.gateIndex(mapId, sx, sy);
        final int b = TileOccupancy.gateIndex(mapId, dx, dy);
        final long dstKey = ctx.getKey(dx, dy);
        synchronized (TileOccupancy.gate(Math.min(a, b))) {
            synchronized (TileOccupancy.gate(Math.max(a, b))) {
                try {
                    return moveGuarded(ctx, mapId, sx, sy, dx, dy, occupierId);
                } finally {
                    ctx.releaseReserve(dstKey, occupierId);
                }
            }
        }
    }

    public void cancelMove(short mapId, int dx, int dy, int occupierId) {
        cancelMove(peekContext(mapId), mapId, dx, dy, occupierId);
    }

    public void cancelMove(CMap terrain, int dx, int dy, int occupierId) {
        if (terrain == null) return;
        final short mapId = (short) terrain.getId();
        final MapContext ctx = peekContext(mapId);
        if (ctx == null || ctx.terrain != terrain) return;
        cancelMove(ctx, mapId, dx, dy, occupierId);
    }

    private void cancelMove(MapContext ctx, short mapId, int dx, int dy, int occupierId) {
        if (ctx == null) return;
        synchronized (TileOccupancy.gate(TileOccupancy.gateIndex(mapId, dx, dy))) {
            ctx.releaseReserve(ctx.getKey(dx, dy), occupierId);
        }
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
    
    public int getReservedBy(short mapId, int x, int y) {
        final MapContext ctx = peekContext(mapId);
        return ctx == null ? 0 : ctx.reservationOwner(ctx.getKey(x, y));
    }
    
}
