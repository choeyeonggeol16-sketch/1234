// 교환 가능한 마법 목록 조회 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Horun;

public final class CS_ExchangeableSpell {

    private CS_ExchangeableSpell() {
    }

    public static void handle(
            CUserSocket client,
            int value) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null
                || pc.isGhost()) {

            return;
        }

        SC_Horun.send(pc);
    }
}
