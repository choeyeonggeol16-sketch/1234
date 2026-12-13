// 캐릭터의 레벨과 직업에 따라 장비 착용과 아이템 사용을 제한한다.
package l1j.server.server.model.item;

import l1j.server.server.model.Instance.User;
import l1j.server.server.templates.CItemConstInfo;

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

    public static boolean canEquipByClass(User pc, CItemConstInfo item) {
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

    public static boolean canUseEtcByClass(User pc, int itemId) {
        return switch (itemId) {
            case 40576 -> pc.isElf();
            case 40577 -> pc.isWizard();
            case 40578 -> pc.isKnight();
            default -> true;
        };
    }
}
