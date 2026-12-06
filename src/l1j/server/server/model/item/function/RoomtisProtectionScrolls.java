package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

final class RoomtisProtectionScrolls {
    private RoomtisProtectionScrolls() {}

    public static void enchant_roomtis(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, true, false);
    }

    public static void enchant_roomtis1(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, true, true);
    }
}
