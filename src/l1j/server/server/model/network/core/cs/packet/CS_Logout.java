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
            // A live character or an in-flight offline-shop retirement still
            // owns persistent state. Keep the existing terminal release path.
            if (!client.logoutAccountForRelogin()) client.kick();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Account logout failed; closing session", failure);
            client.close();
        }
    }
}
