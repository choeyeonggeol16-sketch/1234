package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

final class SnapperProtectionScrolls {
    private SnapperProtectionScrolls() {}

    public static void enchant_snapper(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, false, false);
    }

    public static void enchant_snapper1(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, false, true);
    }
}
