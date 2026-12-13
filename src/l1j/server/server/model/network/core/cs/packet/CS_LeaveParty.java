// 참가 중인 파티에서 탈퇴한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_LeaveParty {

    private CS_LeaveParty() {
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

        if (!player.is_world()) {

            player.sendPackets(
                    "해당 맵에서는 탈퇴할 수 없습니다.");

            return;
        }

        if (player.isInParty()) {

            player
                    .getParty()
                    .leaveMember(player);
        }
    }
}
