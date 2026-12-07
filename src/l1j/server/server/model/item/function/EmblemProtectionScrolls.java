package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

final class EmblemProtectionScrolls {
    private EmblemProtectionScrolls() {}

	public static void enchant_sentence(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
			CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyLegacyProtection(pc, scroll, target, options,
                "SentenceLevel", "Sentence", "문장은 +",
                " 이상 보호주문서로 인챈트할 수 없습니다.", false, false);
    }

	public static void enchant_sentence1(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
			CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyLegacyProtection(pc, scroll, target, options,
                "SentenceLevel", "Sentence", "문장은 +",
                " 이상 인챈트할 수 없습니다.", false, true);
    }
}
