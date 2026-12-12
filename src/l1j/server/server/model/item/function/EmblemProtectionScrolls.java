package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

final class EmblemProtectionScrolls {
    private EmblemProtectionScrolls() {}

	public static void enchant_sentence(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyLegacyProtection(pc, scroll, target, options,
                "SentenceLevel", "Sentence", "문장은 +",
                " 이상 보호주문서로 인챈트할 수 없습니다.", false, false);
    }

	public static void enchant_sentence1(User pc, CItem scroll, CItem target,
			CEnchantOptionDB options) {
        SpecialEnchantScrolls.applyLegacyProtection(pc, scroll, target, options,
                "SentenceLevel", "Sentence", "문장은 +",
                " 이상 인챈트할 수 없습니다.", false, true);
    }
}
