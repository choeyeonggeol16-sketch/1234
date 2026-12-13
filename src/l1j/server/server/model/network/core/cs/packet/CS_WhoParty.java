// 현재 파티의 구성원을 조회한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CParty;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Party;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

public final class CS_WhoParty {

    private CS_WhoParty() {
    }

    public static void handle(
            CUserSocket client) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null
                || pc.isGhost()) {

            return;
        }

        final CParty party =
                pc.getParty();

        if (pc.isInParty()) {

            SC_Party.sendHypertext(pc, "party", pc.getId(),
                    party.getLeader().getName(), party.getMembersNameList());

        } else {

            SC_ServerMessage.send(pc, 425);
        }
    }
}
