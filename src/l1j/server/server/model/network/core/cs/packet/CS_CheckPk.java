// 다른 캐릭터를 죽인 기록 조회 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public final class CS_CheckPk {

    private CS_CheckPk() {
    }

    public static void handle(
            CUserSocket client) {

        if (client == null) {
            return;
        }

        final User player =
                client.getActiveChar();

        if (player == null) {
            return;
        }

        SC_ServerMessage.send(player, 562, String.valueOf(
                                player.get_PKcount()));
    }
}
