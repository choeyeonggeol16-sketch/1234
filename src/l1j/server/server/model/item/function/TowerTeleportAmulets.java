// 오만의 탑 이동 부적으로 지정한 층에 이동한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public final class TowerTeleportAmulets {
    private TowerTeleportAmulets() {}

	public static void useToiTeleportAmulet(User pc, int itemId, CItem item) {
		boolean isTeleport = false;
		if (itemId >= 40289 && itemId <= 40297) {
			if (pc.getMap().isEscapable()) {
				isTeleport = true;
			}
		}

		if (isTeleport) {
			pc.TeleportToLocation(item.getItem().get_locx(), item.getItem().get_locy(), item.getItem().get_mapid(), 5, 169,
					true, pc.getAutoHunt());
		} else {
			SC_ServerMessage.send(pc, 79);
		}
	}
}
