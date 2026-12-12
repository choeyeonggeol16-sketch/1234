package l1j.server.server.model.item;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.templates.L1Item;

/** Shared template checks. Callers retain their admission order and failure replies. */
public final class ItemCondition {
    public static final int LEVEL_ALLOWED = 0;
    public static final int LEVEL_TOO_LOW = 1;
    public static final int LEVEL_TOO_HIGH = 2;

    private ItemCondition() {}

    public static int levelRejection(int level, int minimum, int maximum) {
        if (minimum != 0 && level < minimum) return LEVEL_TOO_LOW;
        if (maximum != 0 && level > maximum) return LEVEL_TOO_HIGH;
        return LEVEL_ALLOWED;
    }

    public static boolean canEquipByClass(L1PcInstance pc, L1Item item) {
        if (pc == null || item == null) return false;
        if (pc.isGm()) return true;
        return (pc.isCrown() && item.isUseRoyal())
                || (pc.isKnight() && item.isUseKnight())
                || (pc.isElf() && item.isUseElf())
                || (pc.isWizard() && item.isUseMage())
                || (pc.isDarkelf() && item.isUseDarkelf())
                || (pc.isDragonknight() && item.isUseDragonKnight())
                || (pc.isBlackwizard() && item.isUseBlackwizard())
                || (pc.isWarrior() && item.isUse전사());
    }

    /** These consumables keep their class restriction even for a GM. */
    public static boolean canUseEtcByClass(L1PcInstance pc, int itemId) {
        return switch (itemId) {
            case 40576 -> pc.isElf();
            case 40577 -> pc.isWizard();
            case 40578 -> pc.isKnight();
            default -> true;
        };
    }
}
