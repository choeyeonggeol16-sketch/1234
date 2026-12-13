// 일시적 효과를 주는 소모품의 사용 조건과 효과를 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class TemporaryEffectConsumables {
    private TemporaryEffectConsumables() {}
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 1000010:
			SC_SystemMessage.send(pc, "현재 사용할 수 없는 아이템입니다.");
			break;

		case 1000110:
			SC_SystemMessage.send(pc, "현재 사용할 수 없는 아이템입니다.");
			break;

		case 1000120:
			SC_SystemMessage.send(pc, "현재 사용할 수 없는 아이템입니다.");
			break;

		case 40493:
			GuardianFluteTransactions.useGuardianFlute(pc, itemInstance);
			break;

		case 41019:
			pc.TeleportToLocation(32597, 32909, 400, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

		case 41027:
			pc.TeleportToLocation(32745, 32791, 536, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

        }
    }
}
