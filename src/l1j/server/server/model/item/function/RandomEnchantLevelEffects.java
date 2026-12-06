package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.shared.GameRandom;

/** Conditional equipment gain for legacy scrolls whose primary outcome has already succeeded. */
final class RandomEnchantLevelEffects {
    private RandomEnchantLevelEffects() {}


    static int RandomELevel(L1ItemInstance item, int itemId, CEnchantOptionDB options) {
        final int roll = GameRandom.nextInt(100) + 1;
        if (itemId == L1ItemId.B_SCROLL_OF_ENCHANT_ARMOR || itemId == L1ItemId.B_SCROLL_OF_ENCHANT_WEAPON
                || itemId == L1ItemId.Inadril_T_ScrollB || itemId == L1ItemId.Inadril_T_ScrollB2
                || itemId == L1ItemId.C_SCROLL_OF_ENCHANT_ARMOR6) {
            final int level = item.getEnchantLevel();
            if (level < 0) return 1;
            if (level <= 2) return lowLevelGain(options, "legacyBlessedLevelGain", roll, 0);
            if (level <= 5) return roll <= options.legacyRate("legacyBlessedLevelGain", 2) ? 2 : 1;
        } else if (itemId == 140129 || itemId == 140130) {
            final int level = item.getEnchantLevel();
            final String rates = "legacyBlessedAccessoryLevelGain";
            if (level < 0) return roll <= options.legacyRate(rates, 0) ? 2 : 1;
            if (level <= 2) return lowLevelGain(options, rates, roll, 1);
            if (level <= 5) return roll <= options.legacyRate(rates, 3) ? 2 : 1;
        }
        return 1;
    }

    private static int lowLevelGain(CEnchantOptionDB options, String rates, int roll, int first) {
        if (roll <= options.legacyRate(rates, first)) return 1;
        return roll <= options.legacyRate(rates, first + 1) ? 2 : 3;
    }
}
