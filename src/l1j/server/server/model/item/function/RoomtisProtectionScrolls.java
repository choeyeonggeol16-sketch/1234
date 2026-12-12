package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

final class RoomtisProtectionScrolls {
    private RoomtisProtectionScrolls() {}

    public static void enchant_roomtis(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, true, false);
    }

    public static void enchant_roomtis1(User pc, CItem scroll, CItem target,
            CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyAccessoryProtection(pc, scroll, target, options, true, true);
    }
}
