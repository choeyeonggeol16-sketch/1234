// 룸티스 귀걸이의 보호 주문서 강화를 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;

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
