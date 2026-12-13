// 봉인 해제 주문서 신청서 등 교환 아이템의 지급 조건을 확인한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class TravelUtilityExchangeItems {
    private TravelUtilityExchangeItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        int[] loc = null;
        switch (itemId) {
		case 700021:
			if (pc.getInventory().HaveItemByClassId(50021)) {
				SC_ChatPacket.sendDirect(pc, pc, "이미 봉인해제 주문서를 갖고 있습니다.");
				return;
			}
			if (pc.getInventory().HaveItemByClassId(700021, 1)) {
				ItemReceiptOperations.UseDurableExchange(pc, itemInstance, 50021, 15, null);
			}
			break;

		case 60256:
			if (pc.getInventory().HaveItemByClassId(60255)) {
				SC_ServerMessage.send(pc, 939);
				SC_SystemMessage.send(pc, "드래곤의 자수정 보유.");
				return;
			}
			ItemReceiptOperations.UseDurableExchange(pc, itemInstance, 60255);
			break;

        }
    }
}
