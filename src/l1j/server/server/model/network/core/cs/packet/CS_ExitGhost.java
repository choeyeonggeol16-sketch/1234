// 유령 상태를 종료한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_ExitGhost {

    private CS_ExitGhost() {
    }

    public static void handle(
            CUserSocket client) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null
                || !pc.IsObserving()) {

            return;
        }

        pc.ObserverEnd();
    }
}
