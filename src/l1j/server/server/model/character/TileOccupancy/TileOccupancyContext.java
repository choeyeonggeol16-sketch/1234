package l1j.server.server.model.character.TileOccupancy;

import java.util.concurrent.locks.StampedLock;
import org.agrona.collections.Long2LongHashMap;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;

/** One independent set of occupied and reserved tiles for one map generation. */
abstract class TileOccupancyContext {
    final CMap terrain;
    final Long2LongHashMap cells;
    final StampedLock lock = new StampedLock();
    private final Long2LongHashMap reserves;

    // Keep full starting tables for maps of 512 x 512 tiles or larger.
    // Smaller maps start at a fraction of that capacity. This is a sizing
    // hint only: both primitive tables grow independently as occupancy rises.
    TileOccupancyContext(CMap terrain, int tilesPerSlot, int maxInitialCapacity) {
        this.terrain = terrain;
        final long area = (long) terrain.getWidth() * terrain.getHeight();
        final int slots = Math.clamp(area / tilesPerSlot, 64, maxInitialCapacity);
        cells = new Long2LongHashMap(slots, 0.5f, 0L);
        reserves = new Long2LongHashMap(cells.capacity() / 4, 0.5f, 0L);
    }

    final long getKey(int x, int y) {
        return ((long) x << 32) | (y & 0xFFFFFFFFL);
    }

    public final int getOccupier(long key) {
        final long stamp = lock.readLock();
        try {
            return (int) cells.get(key);
        } finally {
            lock.unlockRead(stamp);
        }
    }

    final int liveOccupier(int x, int y) {
        final long key = getKey(x, y);
        final int owner = getOccupier(key);
        if (owner == 0 || !isGhostOccupier(owner)) return owner;

        // The world lookup is outside the lock. Only drop the owner just observed.
        release(key, owner);
        return 0;
    }

    // Called under the write lock after an unlocked world lookup.
    abstract boolean canClaimAfterGhostCheck(long current, int previous, int actorId);

    int reservationOwner(long key) {
        return getReservedBy(key, System.currentTimeMillis());
    }

    final boolean reservationClear(long key, int actorId) {
        final int owner = reservationOwner(key);
        return owner == 0 || owner == actorId;
    }

    // The caller holds both coordinate gates and has checked the other layer.
    final boolean teleportGuarded(TileOccupancyContext source, int oldX, int oldY,
                                  int newX, int newY, int actorId) {
        final long key = getKey(newX, newY);
        if (!reservationClear(key, actorId) || !tryOccupy(key, actorId)) return false;
        if (source != null) source.release(source.getKey(oldX, oldY), actorId);
        return true;
    }

    public final boolean tryOccupy(long key, int objectId) {
        long stamp = lock.writeLock();
        int cur;
        try {
            cur = (int) cells.get(key);
            if (cur == 0 || cur == objectId) {
                cells.put(key, objectId);
                return true;
            }
        } finally {
            lock.unlockWrite(stamp);
        }

        if (isGhostOccupier(cur)) {
            stamp = lock.writeLock();
            try {
                long reCheck = cells.get(key);
                if (canClaimAfterGhostCheck(reCheck, cur, objectId)) {
                    cells.put(key, objectId);
                    return true;
                }
                return reCheck == objectId;
            } finally {
                lock.unlockWrite(stamp);
            }
        }
        return false;
    }

    public final void release(long key, int objectId) {
        long stamp = lock.writeLock();
        try {
            if (cells.get(key) == objectId) {
                cells.remove(key);
            }
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    private boolean reservedForOther(long key, int objectId) {
        final long reservation = reserves.get(key);
        return reservation != 0L
                && (int) (reservation >>> 32) != objectId
                && (int) reservation - (int) System.currentTimeMillis() > 0;
    }

    public final boolean move(long srcKey, long dstKey, int objectId) {
        long stamp = lock.writeLock();
        int curDst;
        try {
            curDst = (int) cells.get(dstKey);
            if ((curDst == 0 || curDst == objectId)
                    && !reservedForOther(dstKey, objectId)) {
                cells.put(dstKey, objectId);
                long curSrc = cells.get(srcKey);
                if (curSrc == objectId && srcKey != dstKey) {  // ← 내 것만 제거
                    cells.remove(srcKey);
                }
                return true;
            }
        } finally {
            lock.unlockWrite(stamp);
        }

        if (isGhostOccupier(curDst)) {
            stamp = lock.writeLock();
            try {
                long reCheck = cells.get(dstKey);
                if (canClaimAfterGhostCheck(reCheck, curDst, objectId)
                        && !reservedForOther(dstKey, objectId)) {
                    cells.put(dstKey, objectId);
                    long curSrc = cells.get(srcKey);
                    if (curSrc == objectId && srcKey != dstKey) {  // ← 내 것만 제거
                        cells.remove(srcKey);
                    }
                    return true;
                }
            } finally {
                lock.unlockWrite(stamp);
            }
        }
        return false;
    }

    public final boolean tryReserve(long key, int objectId, long ttlMs, long nowMs) {
        long stamp = lock.writeLock();
        int curOcc;
        try {
            curOcc = (int) cells.get(key);
            if (curOcc == 0 || curOcc == objectId) {
                return reserveInternal(key, objectId, ttlMs, nowMs);
            }
        } finally {
            lock.unlockWrite(stamp);
        }

        if (isGhostOccupier(curOcc)) {
            stamp = lock.writeLock();
            try {
                long reCheck = cells.get(key);
                if (canClaimAfterGhostCheck(reCheck, curOcc, objectId)) {
                    return reserveInternal(key, objectId, ttlMs, nowMs);
                }
            } finally {
                lock.unlockWrite(stamp);
            }
        }
        return false;
    }

    // Caller holds the write lock. Signed subtraction handles wrap of the low 32 bits.
    private boolean reserveInternal(long key, int objectId, long ttlMs, long nowMs) {
        long resVal = reserves.get(key);
        if (resVal != 0) {
            int owner = (int) (resVal >>> 32);
            int expLow = (int) resVal;
            int nowLow = (int) nowMs;

            if ((expLow - nowLow) > 0 && owner != objectId) {
                return false;
            }
        }

        long expMs = nowMs + Math.max(140L, ttlMs);
        long packed = (((long) objectId & 0xFFFFFFFFL) << 32) | (expMs & 0xFFFFFFFFL);
        reserves.put(key, packed);
        return true;
    }

    public final void releaseReserve(long key, int objectId) {
        long stamp = lock.writeLock();
        try {
            long resVal = reserves.get(key);
            if (resVal != 0 && (int) (resVal >>> 32) == objectId) {
                reserves.remove(key);
            }
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    public final int getReservedBy(long key, long nowMs) {
        final long stamp = lock.readLock();
        final long resVal;
        try {
            resVal = reserves.get(key);
        } finally {
            lock.unlockRead(stamp);
        }

        if (resVal == 0) return 0;
        if (((int) resVal - (int) nowMs) <= 0) return 0;

        return (int) (resVal >>> 32);
    }

    public final void clear() {
        long stamp = lock.writeLock();
        try {
            cells.clear();
            reserves.clear();
        } finally {
            lock.unlockWrite(stamp);
        }
    }

    static boolean isGhostOccupier(int occupierId) {
        if (occupierId == 0) return true;

        CWorldObject obj = CWorld.getInstance().findObject(occupierId);
        if (obj == null) return true;

        if (obj instanceof User pc) {
            return pc.isDead() || pc.isGhost() || pc.isGmInvis();
        } else if (obj instanceof CNPC npc) {
            return npc.isDead() || npc.getHiddenStatus() != 0 || npc.isPassableNpc();
        }
        return false;
    }
}
