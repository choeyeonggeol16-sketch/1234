package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

final class SnapperProtectionScrolls {
    private SnapperProtectionScrolls() {}

    public static void enchant_snapper(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, false, false);
    }

    public static void enchant_snapper1(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, false, true);
    }
}
