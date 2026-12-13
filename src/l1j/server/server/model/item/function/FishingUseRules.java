// 낚시에 필요한 소지품 여유와 투척 거리를 확인한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.fishing.CFishingDB.FISHING_MAX_SLOTS;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class FishingUseRules {
    private FishingUseRules() {}
    private static final int WEIGHT_LIMIT_100 = 82;

    static boolean checkInventory(User pc) {
        try {
            if (pc.getInventory().getWeight100() > WEIGHT_LIMIT_100) {
                SC_SystemMessage.send(pc, "무게가 너무 무거워서 낚시를 할 수 없습니다.");
                return false;
            }
            if (pc.getInventory().getSize() > FISHING_MAX_SLOTS) {
                SC_ServerMessage.send(pc, 263);
                return false;
            }
        } catch (Throwable ignore) {
            return false;
        }
        return true;
    }

    static int tileDistance(int x1, int y1, int x2, int y2) {
        int dx = x1 - x2; if (dx < 0) dx = -dx;
        int dy = y1 - y2; if (dy < 0) dy = -dy;
        return (dx > dy) ? dx : dy;
    }

    static boolean inBox(int x, int y, int cx, int cy, int px, int py) {
        return x >= (cx - px) && x <= (cx + px) && y >= (cy - py) && y <= (cy + py);
    }

    static int getOriginalTile(int mapId, int x, int y) {
        return CWorldMap.getInstance()
                .getMap((short) mapId)
                .getOriginalTile(x, y);
    }
}
