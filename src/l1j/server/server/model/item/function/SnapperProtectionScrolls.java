// 스냅퍼 반지의 보호 주문서 강화를 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;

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
