package l1j.server.server.model.npc.ai;

import java.util.concurrent.atomic.AtomicLongArray;

/**
 * L1 uses one-based family IDs and a helper flag. A single bit per family
 * answers whether any template can help. Keep the bits across reloads:
 * live monsters can still refer to older templates. A stale positive only
 * costs a search, whose actual candidates are always checked again.
 */
public final class CClanHelpTable {
    // 256 dense family IDs cover the stock definitions. Unindexed IDs use
    // the normal query so an arbitrary dynamic ID cannot grow this table.
    private static final AtomicLongArray HELPERS = new AtomicLongArray(4);
    private static volatile int catalogLimit;

    private CClanHelpTable() {}

    public static void publishCatalog(int familyCount) {
        catalogLimit = Math.min(familyCount, HELPERS.length() * Long.SIZE);
    }

    public static void registerHelper(int family) {
        if (family <= 0) return;
        int index = (family - 1) >>> 6;
        if (index >= HELPERS.length()) return;
        long mask = 1L << ((family - 1) & 63);
        long bits = HELPERS.get(index);
        while ((bits & mask) == 0 && !HELPERS.compareAndSet(index, bits, bits | mask)) {
            bits = HELPERS.get(index);
        }
    }

    public static boolean mayHaveHelper(int family) {
        if (family <= 0) return false;
        if (family > catalogLimit) return true;
        int bit = family - 1;
        return (HELPERS.get(bit >>> 6) & (1L << (bit & 63))) != 0;
    }
}
