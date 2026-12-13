package l1j.server.server.model;

import java.util.concurrent.locks.StampedLock;

import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import l1j.server.server.shared.CObjectHash;

/**
 * Player occupancy only. One word covers 64 consecutive cell Y values
 * at a fixed (map, cell X). No actor, terrain or session references.
 * Writers already own the corresponding canonical cell. Readers drop the
 * column lock before accessing any cell, never holding both locks at once.
 */
final class CUserMapDensity {
    private static final long OFFSET = Long.SIZE - 1L;
    private static final class Stripe {
        final StampedLock lock = new StampedLock();
        final Long2LongOpenHashMap bits = new Long2LongOpenHashMap(4);
    }

    private final Stripe[] stripes = new Stripe[32];
    CUserMapDensity() {
        for (int i = 0; i < stripes.length; i++) stripes[i] = new Stripe();
    }

    private Stripe stripe(long base) {
        return stripes[CObjectHash.mix32(Long.hashCode(base)) & (stripes.length - 1)];
    }

    void set(long cell) { update(cell, true); }
    void clear(long cell) { update(cell, false); }

    private void update(long cell, boolean present) {
        final long base = cell & ~OFFSET;
        final long bit = 1L << (int) (cell & OFFSET);
        final Stripe stripe = stripe(base);
        final long stamp = stripe.lock.writeLock();
        try {
            final long old = stripe.bits.get(base);
            final long mask = present ? old | bit : old & ~bit;
            if (mask == 0) stripe.bits.remove(base);
            else stripe.bits.put(base, mask);
        } finally {
            stripe.lock.unlockWrite(stamp);
        }
    }

    // Wide scans enumerate player-cell keys rather than every NPC cell.
    // Reject that shortcut if a first arrival or last departure intervened.
    long[] beginScan() {
        final long[] stamps = new long[stripes.length];
        for (int i = 0; i < stripes.length; i++) stamps[i] = stripes[i].lock.tryOptimisticRead();
        return stamps;
    }

    boolean unchanged(long[] stamps) {
        for (int i = 0; i < stripes.length; i++)
            if (!stripes[i].lock.validate(stamps[i])) return false;
        return true;
    }

    /** First populated cell at or above the requested Y, or beyond maxY. */
    int nextY(long cell, int maxY) {
        int y = (int) cell & 0xffff;
        for (long base = cell & ~OFFSET; y <= maxY; base += Long.SIZE) {
            final Stripe stripe = stripe(base);
            final long stamp = stripe.lock.readLock();
            final long mask;
            try {
                mask = stripe.bits.get(base) & (-1L << (y & 63));
            } finally {
                stripe.lock.unlockRead(stamp);
            }
            final int first = y & ~63;
            if (mask != 0) return first + Long.numberOfTrailingZeros(mask);
            y = first + Long.SIZE;
        }
        return y;
    }
}
