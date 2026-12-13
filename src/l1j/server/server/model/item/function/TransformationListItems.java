// 픽시와 탐 등 아이템별로 선택 가능한 변신 목록을 표시한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_ShowPolyList;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

final class TransformationListItems {
    private TransformationListItems() {}

    static ItemActionResult handleShowPixieForms(ItemActionContext use) {
        User pc = use.player();
        int itemId = use.itemId();
        SC_ShowPolyList.send(pc, pc.getId(), "pixies");
        if (!pc.isMagicItem()) {
            pc.setMagicItem(true);
            pc.setMagicItemId(itemId);
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleShowTamForms(ItemActionContext use) {
        User pc = use.player();
        int itemId = use.itemId();
        SC_ShowPolyList.send(pc, pc.getId(), "tam60");
        if (!pc.isMagicItem()) {
            pc.setMagicItem(true);
            pc.setMagicItemId(itemId);
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleShowJinDeathForms(ItemActionContext use) {
        User pc = use.player();
        SC_ShowPolyList.send(pc, pc.getId(), "jindeath2017");
        return ItemActionResult.COMPLETE;
    }

    static boolean showNeigeSelection(User pc) {
        SC_SkillSound.send(pc,pc.getId(),21174);
        if(pc.isInvisble()) {
            pc.sendPackets("지금은 사용할 수 없는 상태입니다.");
            return false;
        }
        SC_NPCTalkReturn.send(pc,pc.getId(),"neigetele4");
        return true;
    }

}
