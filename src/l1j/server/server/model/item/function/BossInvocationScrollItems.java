// 지역 제한을 확인하고 소환 주문서로 보스를 불러낸다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.combat.arena.stadium.StadiumManager;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.shared.GameRandom;

final class BossInvocationScrollItems {
    private BossInvocationScrollItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        int[] loc = null;
        switch (itemId) {
		case 3000123: {
			if (pc.is_combat_field() || StadiumManager.getInstance().is_on_stadium(pc.getMapId())) {
				pc.sendPackets("해당 맵에서는 사용할 수 없습니다.");
				return;
			}

			int castle_id = CCastleLocation.getCastleIdByArea(pc);
			if (castle_id != 0) {
				pc.sendPackets("공성지역은 소환이 불가능합니다.");
				return;
			}
			if (itemId == 3000123) {
				if (pc.getZoneType() != 0) {
					pc.sendPackets("노멀존(필드) 에서만 사용이 가능합니다.");
					return;
				}
                ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
                    BossSummonWandItems.UseMobEventSpawnWand(pc, itemInstance,
                            GameRandom.current());
                    pc.sendPackets("누군가가 소환되었다.");
                });
            } else {
                pc.sendPackets("노멀 존에서만 사용이 가능합니다.");
            }
		}
		break;

        }
    }
}
