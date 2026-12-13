// 문장의 강화 한도를 확인하고 보호 주문서 강화를 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;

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
