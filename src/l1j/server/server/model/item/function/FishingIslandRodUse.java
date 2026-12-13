// 낚시섬에서 캐릭터 상태와 투척 거리를 확인하고 낚시를 시작한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.fishing.CFishingDB.hasCharge;
import static l1j.server.server.model.item.function.FishingUseRules.checkInventory;
import static l1j.server.server.model.item.function.FishingUseRules.inBox;
import static l1j.server.server.model.item.function.FishingUseRules.tileDistance;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class FishingIslandRodUse {
    private FishingIslandRodUse() {}
    private static final int MAP_TALKING_ISLAND = 4;

    public static void clickItem(User pc, int itemId, int fishX, int fishY, CItem item, int itemObjectId) {
        if (pc == null || item == null) return;

        if (!CFishingController.CheckFishingCondition(pc)) return;

        if (pc.getMapId() != MAP_TALKING_ISLAND) {
            SC_ServerMessage.send(pc, 1138);
            return;
        }

        if (tileDistance(pc.getX(), pc.getY(), fishX, fishY) > 13) {
            SC_SystemMessage.send(pc, "조금 더 가까이서 던져주세요.");
            return;
        }

        if (pc.hasSkillEffect(CSkillId.SHAPE_CHANGE)) {
            SC_SystemMessage.send(pc, "변신중엔 낚시가 불가능합니다.");
            return;
        }
        if (pc.hasSkillEffect(CSkillId.INVISIBILITY)) {
            SC_SystemMessage.send(pc, "투명상태에서는 낚시를 할 수 없습니다.");
            return;
        }

        if (!hasCharge(item)) return;

        if (!checkInventory(pc)) return;

        final int baseX = 33602, baseY = 33245, px = 5, py = 5;
        if (!inBox(fishX, fishY, baseX, baseY, px, py)) {
            SC_ServerMessage.send(pc, 1138);
            return;
        }

        CFishingController.getInstance().StartFishing(pc, fishX, fishY, itemObjectId);
    }
}
