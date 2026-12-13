// 교환 조건에 동의하고 거래를 확정한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CTrade;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_TradeAccept {
    private CS_TradeAccept() {}
    public static void handle(CUserSocket client) {
        if (client == null) return;
        User pc = client.getActiveChar();
        if (pc == null || pc.getNetConnection() != client) return;
        CTrade trade = pc.GetTrade();
        if (trade != null) trade.PressDone(pc);
    }
}
