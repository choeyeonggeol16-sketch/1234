// 드래곤볼 사용 전 캐릭터에게 확인을 요청한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;

final class DragonBallConfirmationItems {
    private DragonBallConfirmationItems() {}

    static ItemActionResult requestConfirmation(ItemActionContext use) {
        SC_MessageYN.send(use.player(), 944, "드래곤볼");
        return ItemActionResult.COMPLETE;
    }
}
