// 로그아웃 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_Logout {
    private static final Logger LOG = Logger.getLogger(CS_Logout.class.getName());

    private CS_Logout() { }

    public static void handle(CUserSocket client) {
        if (client == null || !client.isConnected()) return;
        try {
            if (!client.logoutAccountForRelogin()) client.kick();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Account logout failed; closing session", failure);
            client.close();
        }
    }
}
