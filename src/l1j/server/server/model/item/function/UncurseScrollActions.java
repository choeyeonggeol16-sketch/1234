// 저주 풀기 주문서를 종류에 맞는 해제 절차로 보낸다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

final class UncurseScrollActions {
    private UncurseScrollActions() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        int[] loc = null;
        switch (itemId) {
		case 40097:
		case 40119:
		case 140119:
		case 140329:
			UncurseScrollReceipt.useUncurseScrollAtomic(pc, itemInstance, itemId);
			break;

        }
    }
}
