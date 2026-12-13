// 교환할 아이템을 거래 목록에 추가한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CTrade;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_TradeAddItem {
    private CS_TradeAddItem() {}
    public static void handle(CUserSocket client, int itemObjectId, int requestedCount) {
        if (client == null) return;
        User pc = client.getActiveChar();
        if (pc == null || pc.getNetConnection() != client) return;
        CTrade trade = pc.GetTrade();
        if (trade != null) trade.RequestAddItems(pc, itemObjectId, requestedCount);
    }
}
