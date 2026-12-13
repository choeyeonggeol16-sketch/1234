// 레벨과 누적 복용량에 따라 엘릭서 사용 가능 여부를 확인한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class SupplementalElixirEligibility {
    private SupplementalElixirEligibility() {}

    static boolean allow(User pc, int itemId) {

		if (itemId >= 40033 && itemId <= 40038) {
			int currentElixirCount = pc.getElixirStats();
			int pcLevel = pc.getLevel();
			int maxAllowed = 0;

			if (pcLevel >= 80) maxAllowed = 6;
			else if (pcLevel >= 75) maxAllowed = 5;
			else if (pcLevel >= 70) maxAllowed = 4;
			else if (pcLevel >= 65) maxAllowed = 3;
			else if (pcLevel >= 60) maxAllowed = 2;
			else if (pcLevel >= 55) maxAllowed = 1;

			if (pcLevel < 55) {
				SC_SystemMessage.send(pc, "엘릭서는 55레벨부터 복용 가능합니다.");
				return false;
			}

			if (currentElixirCount >= maxAllowed) {
				SC_ServerMessage.send(pc, 4472);
				return false;
			}

			if (currentElixirCount >= 6) {
				SC_SystemMessage.send(pc, "엘릭서는 최대 6개까지만 복용 가능합니다.");
				return false;
			}
		}
        return true;
    }
}
