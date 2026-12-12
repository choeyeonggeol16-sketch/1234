package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

final class ShoulderProtectionScrolls {
    private ShoulderProtectionScrolls() {}

	public static void enchant_should(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyLegacyProtection(pc, scroll, target, options,
                "Should_Level", "Should", "빛나는 아덴 용사 방어구 +",
                " 이상 보호주문서로 인챈트할 수 없습니다.", false, false);
    }
}
