// 혈맹 문장 조회 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Emblem;

public final class CS_EmblemRequest {

    private CS_EmblemRequest() {
    }

    public static void handle(
            CUserSocket client,
            int emblemId) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null) {
            return;
        }

        SC_Emblem.send(pc, emblemId);
    }
}
