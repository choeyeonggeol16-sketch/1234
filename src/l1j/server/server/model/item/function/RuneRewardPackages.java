package l1j.server.server.model.item.function;

import java.util.ArrayList;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.Instance.L1PcInstance;
import static l1j.server.server.model.item.function.PackageRewardStaging.stageSealedReward;

/** Sealed rune packages. The caller retains inventory transaction ownership. */
final class RuneRewardPackages {
    private static final int[] BOOK_IDS = {60033, 68093, 68094, 68095, 68096};
    // In package ID order, grouped by 55 / 70 / 80 / 85 / 90 level.
    private static final int[] RUNE_IDS = {
        222299, 222295, 222296, 222297, 222298,
        222316, 222312, 222313, 222314, 222315,
        900135, 900136, 900137, 900138, 900139,
        900140, 900141, 900142, 900143, 900144,
        900145, 900146, 900147, 900148, 900149
    };

    private RuneRewardPackages() {}

    static void stage(L1PcInstance pc, int itemId, L1InventoryTransaction tx, ArrayList<String> messages) {
        final int index;
        if (itemId >= 60036 && itemId <= 60045) index = itemId - 60036;
        else if (itemId >= 68078 && itemId <= 68092) index = itemId - 68078 + 10;
        else return;
        if (!pc.getInventory().HaveItemByClassId(itemId, 1)) return;

        stageSealedReward(tx, messages, BOOK_IDS[index / 5], 1, 0, 1, 0, true);
        final int rune = RUNE_IDS[index];
        // Preserve the independent legacy class checks and reward order.
        if (pc.isWarrior()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
        if (pc.isKnight()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
        if (pc.isDragonknight()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
        if (pc.isCrown()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
        if (pc.isWizard()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
        if (pc.isBlackwizard()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
        if (pc.isElf()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
        if (pc.isDarkelf()) stageSealedReward(tx, messages, rune, 1, 0, 1, 0, true);
    }
}
