// 제작 보조 아이템과 이동 부적의 사용 요청을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CSetting;
import l1j.server.server.model.CTownLocation;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class CraftingSupportAndTravelItems {
    private CraftingSupportAndTravelItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 820018:
			SC_NPCTalkReturn.send(pc, pc.getId(), "pureelixir");
			break;

		case 30106: {
			final CSetting settings = CSetting.getInstance();
			final long point = CTownLocation.getTownRestartPoint(CTownLocation.TOWNID_HIDDEN_VALLEY);
			pc.TeleportToLocation(settings.GetRestartX(point), settings.GetRestartY(point),
					settings.GetRestartMap(point), pc.getHeading(), 169, true, pc.getAutoHunt());
		}
		break;

		case 3000356:
		case 3000363:
		case 3000364:
		case 3000365:
			SC_SystemMessage.send(pc, "메티스 에게 전달하세요.");
			break;

		case 410094: {
			if (otherItemInstance == null || otherItemInstance == itemInstance
					|| pc.getInventory().GetByServerID(otherItemInstance.getId()) != otherItemInstance)
				return;
			final int rewardId = switch (otherItemInstance.getItemId()) {
				case 410114 -> 22232;
				case 410115 -> 22233;
				case 410116 -> 22234;
				case 410117 -> 22235;
				case 410118 -> 22236;
				case 410119 -> 22237;
				case 410109 -> 22238;
				case 410124 -> 22239;
				case 410110 -> 22240;
				case 410125 -> 22241;
				case 410111 -> 22242;
				case 410126 -> 22243;
				case 410112 -> 22244;
				case 410113 -> 22245;
				case 410120 -> 22246;
				case 410121 -> 22247;
				case 410122 -> 22248;
				case 410123 -> 22249;
				default -> -1;
			};
			if (rewardId < 0) {
				SC_ServerMessage.send(pc, 79);
				return;
			}
			final String unsealedName = otherItemInstance.getItem().getName();
			ItemReceiptOperations.UseDurableTwoInput(pc, itemInstance, otherItemInstance, rewardId,
					() -> SC_SystemMessage.send(pc, unsealedName + "의 봉인이 해제 되었습니다."));
			break;
		}

		case 210082: {
			if (otherItemInstance == null || otherItemInstance == itemInstance
					|| pc.getInventory().GetByServerID(otherItemInstance.getId()) != otherItemInstance) {
				SC_ServerMessage.send(pc, 79);
				break;
			}
			final int resultId = switch (otherItemInstance.getItemId()) {
				case 210075 -> 210076;
				case 210079 -> 210080;
				case 500208 -> 500202;
				case 500209 -> 500203;
				default -> -1;
			};
			if (resultId < 0) {
				SC_ServerMessage.send(pc, 79);
				break;
			}
			ItemReceiptOperations.UseDurableTwoInput(pc, itemInstance, otherItemInstance, resultId, null);
			break;
		}

        }
    }
}
