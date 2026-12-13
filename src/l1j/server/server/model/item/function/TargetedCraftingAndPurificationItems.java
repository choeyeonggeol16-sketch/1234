// 선택한 아이템에 제작이나 정화 절차를 적용한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

final class TargetedCraftingAndPurificationItems {
    private TargetedCraftingAndPurificationItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        int[] loc = null;
        switch (itemId) {
		case 60035:
			RunePowerRemovalReceipt.useRunePowerRemover(pc, itemInstance, otherItemInstance);
			break;

		case 40925:
		case 40926:
		case 40927:
		case 40928:
		case 40929:
			TargetedPurificationReceipt.useTargetedPurification(pc, itemInstance, otherItemInstance);
			break;

        }
    }
}
