// 탐 상자 등 보상 소모품의 지급 요청을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

final class RewardReceiptConsumables {
    private RewardReceiptConsumables() {}
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 3000150:
			LifeEyeCraftReceipt.craftLifeEye(pc, itemInstance);
			break;

		case 5922794:
			ClassGiftRewardTransactions.useClassGiftBundle(pc, itemInstance);
			break;

		case 3000175:
			TamPointBoxReceipt.useTamBoxAtomic(pc, itemInstance);
			break;

		case 4100120:
		case 4100119:
			MoneyBoxTransactions.useBurnedCharm(pc, itemInstance);
			break;

		case 3000039:
		case 3000169:
		case 718:
			RandomEnchantBoxTransactions.useRandomEnchantBox(pc, itemInstance);
			break;

		case 698:
		case 776:
			WeaponTransformationReceipt.useWeaponTransformation(pc, itemInstance, otherItemInstance);
			break;

        }
    }
}
