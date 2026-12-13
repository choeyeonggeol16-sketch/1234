// 설치 장소를 확인하고 가구 아이템을 배치한다.
package l1j.server.server.model.item.function;

import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.FurnitureSpawnTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CFurniture;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.world.residence.CHouseLocation;
import l1j.server.server.templates.CNPCClassConst;

public final class FurniturePlacementItems {
    private FurniturePlacementItems() {}

	public static void useFurnitureItem(User pc, int itemId, int itemObjectId) {
		if (!CHouseLocation.isInHouse(pc.getX(), pc.getY(), pc.getMapId())) {
			SC_ServerMessage.send(pc, 563);
			return;
		}

		var placements = CWorld.getInstance().findFurnitureByItem(itemObjectId);
		CFurniture furniture;
		if (placements.isEmpty()) {
			if (pc.getHeading() != 0 && pc.getHeading() != 2) {
				return;
			}
			int npcId = 0;
			switch (itemId) {
			case 41383:
				npcId = 80109;
				break;
			case 41384:
				npcId = 80110;
				break;
			case 41385:
				npcId = 80113;
				break;
			case 41386:
				npcId = 80114;
				break;
			case 41387:
				npcId = 80115;
				break;
			case 41388:
				npcId = 80124;
				break;
			case 41389:
				npcId = 80118;
				break;
			case 41390:
				npcId = 80118;
				break;
			case 41391:
				npcId = 80120;
				break;
			case 41392:
				npcId = 80121;
				break;
			case 41393:
				npcId = 80126;
				break;
			case 41394:
				npcId = 80125;
				break;
			case 41395:
				npcId = 80111;
				break;
			case 41396:
				npcId = 80112;
				break;
			case 41397:
				npcId = 80116;
				break;
			case 41398:
				npcId = 80117;
				break;
			case 41399:
				npcId = 80122;
				break;
			case 41400:
				npcId = 80123;
				break;
			}

			try {
				CNPCClassConst npcTemplate = CObjectDB.GetNPC(npcId);
				if (npcTemplate != null) {
					try {
						furniture = (CFurniture) CObjectDB.DirectNPCConstructor(npcTemplate).get();
						furniture.setId(IdFactory.getInstance().nextId());
						furniture.setMap(pc.getMapId());
						if (pc.getHeading() == 0) {
							furniture.setX(pc.getX());
							furniture.setY(pc.getY() - 1);
						} else if (pc.getHeading() == 2) {
							furniture.setX(pc.getX() + 1);
							furniture.setY(pc.getY());
						}
						furniture.setHomeX(furniture.getX());
						furniture.setHomeY(furniture.getY());
						furniture.setHeading(0);
						furniture.setItemObjId(itemObjectId);

						CWorld.getInstance().storeAndEnterWorld(furniture);
						FurnitureSpawnTable.getInstance().insertFurniture(furniture);
					} catch (Exception e) {
						e.printStackTrace();
					}
				}
			} catch (Exception exception) {
			}
		} else {
			furniture = placements.getFirst();
			furniture.deleteMe();
			FurnitureSpawnTable.getInstance().deleteFurniture(furniture);
		}
	}
}
