// 성의 경비 설정 변경 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_CloseList;
import l1j.server.server.model.world.siege.CCastle;
import l1j.server.server.model.world.siege.CCastleSiegeManager;

public final class CS_ChangeCastleSecurity {

    private CS_ChangeCastleSecurity() {
    }

    public static void handle(
            CUserSocket client,
            int objId,
            int type) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null
                || pc.isGhost()) {

            return;
        }

        final int clanId =
                pc.getClanid();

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

        final CCastleSiegeManager business =
                CCastleSiegeManager
                        .getInstance();

        final CCastle war =
                business.get(castleId);

        if (war == null) {
            return;
        }

        if (war.getCastleSecurity()
                == type) {

            SC_CloseList.send(pc, objId);

            return;
        }

        final int money =
                war.getPublicMoney();

        if (money < 100000) {
            return;
        }

        try (CInventoryTransaction tx =
                CInventoryTransaction.begin(pc, CCastleSiegeManager.TREASURY_ORDER_KEY)) {
            Runnable treasury = type == 1 ? business.stageTreasury(tx, castleId, -100000) : () -> {};
            if (type != 1) tx.sql(con -> { });
            tx.commit(() -> {
                treasury.run(); war.setCastleSecurity(type); SC_CloseList.send(pc, objId);
            });
        } catch (RuntimeException failure) {
            Logger.getLogger(CS_ChangeCastleSecurity.class.getName())
                    .log(Level.WARNING, "Castle security change failed", failure);
        }
    }
}
