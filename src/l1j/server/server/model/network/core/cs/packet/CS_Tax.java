// 성의 세율 변경 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.siege.CCastleSiegeManager;

public final class CS_Tax {

    private CS_Tax() {
    }

    public static void handle(
            CUserSocket client,
            int taxRate) {

        if (client == null) {
            return;
        }

        final User player =
                client.getActiveChar();

        if (player == null
                || player.isGhost()) {

            return;
        }

        if (taxRate < 10
                || taxRate > 50) {

            return;
        }

        final int clanId =
                player.getClanid();

        if (clanId <= 0) {
            return;
        }

        final CPledge clan =
                CWorld
                        .getInstance()
                        .getClan(clanId);

        if (clan == null) {
            return;
        }

        final int castleId =
                clan.getCastleId();

        if (castleId <= 0) {
            return;
        }

        if (!player.isCrown()
                || clan.getLeaderId()
                        != player.getId()) {

            return;
        }

        final CCastleSiegeManager business =
                CCastleSiegeManager
                        .getInstance();

        business.setTaxRate(
                castleId,
                taxRate);

        business.updateCastle(
                castleId);
    }
}
