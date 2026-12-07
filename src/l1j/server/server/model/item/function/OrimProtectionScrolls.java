package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

final class OrimProtectionScrolls {
    private OrimProtectionScrolls() {}

	public static void enchant_bless_orim(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
			CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyLegacyProtection(pc, scroll, target, options,
                "악세사리", "bless_orim", "악세사리는 +",
                " 이상은 인챈할 수 없습니다.", true, false);
    }
}
