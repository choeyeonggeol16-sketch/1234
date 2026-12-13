// 아이템 사용 대상으로 선택한 귀걸이가 적합한지 검사한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

final class SupplementalEarringTargetRules {
    private SupplementalEarringTargetRules() {}

    static boolean allow(User pc, CItem source,
                         CItem target, int itemId) {

		if (itemId >= 40925 && itemId <= 40929
				&& (target == null || target.getItem() == null
						|| pc.getInventory().GetByServerID(target.getId()) != target
						|| target == source)) {
			SC_ServerMessage.send(pc, 79);
			return false;
		}
        return true;
    }
}
