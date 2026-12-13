// 다른 캐릭터 소환 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_CallPlayer {

    private CS_CallPlayer() {
    }

    public static void handle(
            CUserSocket client,
            String name) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null
                || !pc.isGm()) {

            return;
        }

        if (name == null
                || name.isEmpty()) {

            return;
        }

        final User target =
                CWorld
                        .getInstance()
                        .getPlayer(name);

        if (target == null) {
            return;
        }

        final CLocation loc =
                target.randomLocation(1, 2, false);

        pc.TeleportToLocation(
                loc.getX(),
                loc.getY(),
                target.getMapId(),
                pc.getHeading(),
                169,
                false,
                false);
    }
}
