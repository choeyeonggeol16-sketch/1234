// 동료 NPC가 공격받을 때 지원할 수 있는 NPC의 관계를 등록하고 조회한다.
package l1j.server.server.model.npc.ai;

import java.util.concurrent.atomic.AtomicLongArray;

public final class CClanHelpTable {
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
