// 구형 펫 소환권 사용을 거절하고 안내 문구를 보낸다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class PetVoucherTransactions {
    private PetVoucherTransactions() {}
    public static void UsePetAmulet(CUserSocket client, CItem input, int npcId) {
        if (client != null && client.getActiveChar() != null)
            SC_SystemMessage.send(client.getActiveChar(), "구형 펫 소환권은 이용할 수 없습니다.");
    }
}
