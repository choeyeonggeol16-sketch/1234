// 아이템 사용 전에 소유권과 사용 조건을 검사한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public final class CItemUseCondition {
    private CItemUseCondition() {}

    static boolean CheckItemUseCondition(User pc, CItem item) {
        if (item == null || item.getItem() == null || item.getCount() <= 0
                || pc.getInventory().GetByServerID(item.getId()) != item) {
            return false;
        }
        if (item.getItem().getUseType() == -1) {
            SC_ServerMessage.send(pc, 74, item.getLogName());
            return false;
        }
        return true;
    }
}
