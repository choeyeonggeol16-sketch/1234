// 성 경비 설정을 조회한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.world.siege.CCastleSiegeManager;

public final class CS_QueryCastleSecurity {

    private CS_QueryCastleSecurity() {
    }

    public static void handle(
            CUserSocket client,
            int objId) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null) {
            return;
        }

        final CPledge clan =
                CWorld
                        .getInstance()
                        .getClan(
                                pc.getClanid());

        if (clan == null
                || clan.getCastleId() == 0) {

            return;
        }

        final int castleId =
                clan.getCastleId();

        String npcName = null;

        switch (castleId) {

        case 1:
        case 2:
        case 3:
        case 5:
            break;

        case 4:
            npcName = "$1238";
            break;

        default:
            break;
        }

        final String status;

        if (CCastleSiegeManager
                .getInstance()
                .getSecurity(castleId) == 0) {

            status = "$1118";

        } else {

            status = "$1117";
        }

        final String[] htmlData = {
                npcName,
                status
        };

        SC_NPCTalkReturn.send(pc, objId, "CastleS", htmlData);
    }
}
