package l1j.server.server.model.item.function;

import java.util.ArrayList;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.Instance.L1PcInstance;
import static l1j.server.server.model.item.function.PackageRewardStaging.stageReward;

/** Equipment and support package recipes; caller retains transaction ownership. */
final class EquipmentStarterPackages {
    // Each row: enchant, blessing, then eight reward IDs in legacy class-check order.
    private static final int[] REWARDS = {
        0, 129, 3000573, 3000572, 3000578, 3000579, 3000575, 3000576, 3000574, 3000577,
        0, 1, 4100188, 4100187, 4100193, 4100194, 4100190, 4100191, 4100189, 4100192,
        0, 1, 4100196, 4100195, 4100201, 4100202, 4100198, 4100199, 4100197, 4100200,
        1, 1, 4100081, 4100081, 4100081, 4100081, 4100083, 4100083, 4100082, 4100081,
        0, 129, 4200090, 4200091, 4200092, 4200093, 4200094, 4200095, 4200096, 4200097,
        0, 129, 4100087, 4100088, 4100089, 4100090, 4100091, 4100092, 4100093, 4100094
    };

    private EquipmentStarterPackages() {}

    static void stage(L1PcInstance pc, int itemId, L1InventoryTransaction tx, ArrayList<String> messages) {
        final int recipe = switch (itemId) {
            case 3000508 -> 0;
            case 7020 -> 1;
            case 7021 -> 2;
            case 4100080 -> 3;
            default -> -1;
        };
        if (recipe < 0 || !pc.getInventory().HaveItemByClassId(itemId, 1)) return;
        stageClassRewards(pc, recipe, tx, messages);
    }

    static void stageSupport(L1PcInstance pc, int itemId, L1InventoryTransaction tx, ArrayList<String> messages) {
        final int recipe = switch (itemId) {
            case 4100164 -> 0;
            case 4100165 -> 4;
            case 3000035 -> 5;
            default -> -1;
        };
        if (recipe < 0 || !pc.getInventory().HaveItemByClassId(itemId, 1)) return;
        stageClassRewards(pc, recipe, tx, messages);
    }

    private static void stageClassRewards(L1PcInstance pc, int recipe, L1InventoryTransaction tx, ArrayList<String> messages) {
        final int base = recipe * 10;
        final int enchant = REWARDS[base], bless = REWARDS[base + 1];
        if (pc.isWarrior()) stageReward(tx, messages, REWARDS[base + 2], 1, enchant, bless, 0, true);
        if (pc.isKnight()) stageReward(tx, messages, REWARDS[base + 3], 1, enchant, bless, 0, true);
        if (pc.isDragonknight()) stageReward(tx, messages, REWARDS[base + 4], 1, enchant, bless, 0, true);
        if (pc.isCrown()) stageReward(tx, messages, REWARDS[base + 5], 1, enchant, bless, 0, true);
        if (pc.isWizard()) stageReward(tx, messages, REWARDS[base + 6], 1, enchant, bless, 0, true);
        if (pc.isBlackwizard()) stageReward(tx, messages, REWARDS[base + 7], 1, enchant, bless, 0, true);
        if (pc.isElf()) stageReward(tx, messages, REWARDS[base + 8], 1, enchant, bless, 0, true);
        if (pc.isDarkelf()) stageReward(tx, messages, REWARDS[base + 9], 1, enchant, bless, 0, true);
    }
}
