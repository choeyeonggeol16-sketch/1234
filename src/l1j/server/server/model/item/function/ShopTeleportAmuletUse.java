// 상점 이동 부적에 지정된 잡화점이나 장비점으로 이동한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

final class ShopTeleportAmuletUse {
    private ShopTeleportAmuletUse() {}

    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        int[] loc = null;
        switch (itemId) {
		case 748:
			pc.TeleportToLocation(33453, 32820, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

		case 749:
			pc.TeleportToLocation(33435, 32754, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

        }
    }
}
