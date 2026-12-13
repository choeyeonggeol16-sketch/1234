// 경험치와 성향을 변경하는 물약의 사용 요청을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

final class ExperienceAndAlignmentItems {
    private ExperienceAndAlignmentItems() {}
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 111556:
			ExperiencePotionTransactions.useLevelExpPotion(pc, itemInstance);
			break;

		case 490028:
		case 490029:
			LawfulPotionTransactions.UseLawfulPotionAtomic(pc, itemInstance);
			break;

        }
    }
}
