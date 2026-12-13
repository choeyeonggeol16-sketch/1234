// 혈맹원을 기억한 장소 주변으로 함께 이동시킨다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.shared.GameRandom;

final class TeleportClanBookmarkTravel {
    private TeleportClanBookmarkTravel() {}
    static void teleportClanMembersAroundBookmarkMass(User pc,
                                                             int bx, int by, short mapId,
                                                             CMap map) {
        final int clanId = pc.getClanid();
        if (clanId == 0) return;

        try (var neighbors = CWorld.getInstance().GetNeighborUsers(pc, 3)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User m = neighbors.get(index);
                if (m == null) continue;
                if (m.getClanid() != clanId) continue;
                if (m.getId() == pc.getId()) continue;
                if (m.isPrivateShop()) continue;

                int nx = bx + GameRandom.nextInt(3) + 1;
                int ny = by + GameRandom.nextInt(3) + 1;

                if (map.isInMap(nx, ny) && map.isPassable(nx, ny)) {
                    m.TeleportToLocation(nx, ny, mapId, m.getHeading(), 169, true, true);
                } else {
                    m.TeleportToLocation(bx, by, mapId, m.getHeading(), 169, true, true);
                }
            }
        }
    }
}
