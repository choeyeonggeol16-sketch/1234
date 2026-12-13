// 낚시터에서 낚싯대를 던질 위치를 확인하고 낚시를 시작한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.fishing.CFishingDB.hasCharge;
import static l1j.server.server.model.item.function.FishingUseRules.checkInventory;
import static l1j.server.server.model.item.function.FishingUseRules.getOriginalTile;
import static l1j.server.server.model.item.function.FishingUseRules.tileDistance;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class FishingPondRodUse {
    private FishingPondRodUse() {}
    private static final int MAP_FISHING = 5490;
    private static final int TILE_WATER = 28;

    public static void clickItem1(
            User pc,
            int itemId,
            int fishX,
            int fishY,
            CItem item,
            int itemObjectId) {

        if (pc == null || item == null) {
            return;
        }

        if (!CFishingController.CheckFishingCondition(pc)) {
            return;
        }

        if (pc.getMapId() != MAP_FISHING
                || fishX <= 32704
                || fishX >= 32831
                || fishY <= 32768
                || fishY >= 32895) {

            SC_ServerMessage.send(pc, 1138);
            return;
        }

        if (tileDistance(pc.getX(), pc.getY(), fishX, fishY) > 13) {
            SC_SystemMessage.send(pc, "조금 더 가까이서 던져주세요.");
            return;
        }

        if (!hasCharge(item)) {
            return;
        }

        if (!checkInventory(pc)) {
            return;
        }

        if (getOriginalTile(MAP_FISHING, fishX, fishY) != TILE_WATER) {
            SC_ServerMessage.send(pc, 1138);
            return;
        }

        CFishingController.getInstance().StartFishing(pc, fishX, fishY, itemObjectId);
    }
}
