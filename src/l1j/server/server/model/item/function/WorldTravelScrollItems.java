// 던전 등의 입장 레벨을 확인하고 이동 주문서로 목적지에 이동한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

final class WorldTravelScrollItems {
    private WorldTravelScrollItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
case 3000106:
			if (pc.getLevel() >= 90) {
				SC_SystemMessage.send(pc, "해당 던전은 75까지만 입장 가능합니다.");
				return;
			}
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 32809 + rx;
				int uy = 32727 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 25, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 3000354:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 32734 + rx;
				int uy = 32841 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 63, false,
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 3000394:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 33713 + rx;
				int uy = 32301 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 4, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 3000396:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 34180 + rx;
				int uy = 32857 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 4, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 3000395:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 32779 + rx;
				int uy = 32751 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 2210, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 40824:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 32807 + rx;
				int uy = 32747 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 26, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 40825:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 32810 + rx;
				int uy = 32765 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 27, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 43201:
			if (pc.getLevel() >= 56) {
				SC_SystemMessage.send(pc, "레벨 55 이하만 사용이 가능합니다.");
				return;
			}
			pc.TeleportToLocation(32649, 32865, 7783, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

case 40826:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ry = GameRandom.nextInt(2);
				int ux = 32799 + rx;
				int uy = 32798 + ry;
				TeleportItemPayment.use(pc, itemInstance, ux, uy, 28, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			} else {
				SC_ServerMessage.send(pc, 647);
				CreatureItemActions.cancelAbsoluteBarrier(pc);
			}
			break;

case 40616:
		case 40782:
		case 40783:
			if ((pc.getX() >= 32698 && pc.getX() <= 32702) && (pc.getY() >= 32894 && pc.getY() <= 32898)
					&& pc.getMapId() == 523) {
				pc.TeleportToLocation(itemInstance.getItem().get_locx(), itemInstance.getItem().get_locy(),
						itemInstance.getItem().get_mapid(), 5, 169, true, pc.getAutoHunt());
			} else {
				SC_ServerMessage.send(pc, 79);
			}
			break;

case 40692:
			if (pc.getInventory().HaveItemByClassId(40621)) {
				SC_ServerMessage.send(pc, 79);
			} else if ((pc.getX() >= 32856 && pc.getX() <= 32858) && (pc.getY() >= 32857 && pc.getY() <= 32858)
					&& pc.getMapId() == 443) {
				pc.TeleportToLocation(itemInstance.getItem().get_locx(), itemInstance.getItem().get_locy(),
						itemInstance.getItem().get_mapid(), 5, 169, true, pc.getAutoHunt());
			} else {
				SC_ServerMessage.send(pc, 79);
			}
			break;

case 41208:
			if ((pc.getX() >= 32844 && pc.getX() <= 32845) && (pc.getY() >= 32693 && pc.getY() <= 32694)
					&& pc.getMapId() == 550) {
				pc.TeleportToLocation(itemInstance.getItem().get_locx(), itemInstance.getItem().get_locy(),
						itemInstance.getItem().get_mapid(), 5, 169, true, pc.getAutoHunt());
			} else {
				SC_ServerMessage.send(pc, 79);
			}
			break;

case 3000193:
			if (AreaBasedRule.canEscapeOrGm(pc)) {
				int rx = GameRandom.nextInt(2);
				int ux = 32805 + rx;
				int uy = 32724 + rx;

				TeleportItemPayment.use(pc, itemInstance, ux, uy, 19, pc.getAutoHunt(),
						() -> CreatureItemActions.cancelAbsoluteBarrier(pc));
			}
			break;

        }
    }
}
