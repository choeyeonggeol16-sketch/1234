// 순간이동 완료 응답을 확인한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_ReturnSummon {

    private CS_ReturnSummon() {
    }

    public static void handle(CUserSocket client) {

        if (client == null) {
            return;
        }

        final User pc = client.getActiveChar();

        if (pc == null || !client.isCurrentCharacter(pc) || !pc.get_teleport()) {
            return;
        }

        pc.AcknowledgeTeleport(client, pc.teleportTimerEpoch());
    }
}
