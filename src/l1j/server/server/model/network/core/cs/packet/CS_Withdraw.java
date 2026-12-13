// 성 금고에서 세금을 인출한다.
package l1j.server.server.model.network.core.cs.packet;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.siege.CCastle;
import l1j.server.server.model.world.siege.CCastleSiegeManager;

public final class CS_Withdraw {

    private CS_Withdraw() {
    }

    public static void handle(
            CUserSocket client,
            int drawAmount) {

        if (client == null) {
            return;
        }

        try {

            if (drawAmount <= 0) {
                return;
            }

            final User pc =
                    client.getActiveChar();

            if (pc == null
                    || pc.isGhost()) {

                return;
            }

            final CWorld world =
                    CWorld.getInstance();

            final CPledge clan =
                    world.getClan(
                            pc.getClanid());

            if (clan == null) {
                return;
            }

            final int castleId =
                    clan.getCastleId();

            if (castleId == 0) {
                return;
            }

            final CCastleSiegeManager business =
                    CCastleSiegeManager
                            .getInstance();

            if (business.isNowWar(castleId)) {

                SC_SystemMessage.send(pc,
                                "공성 중에는 세금을 찾으실 수 없습니다.");

                return;
            }

            if (pc.getClanRank()
                        != CPledge.군주
                    || !pc.isCrown()
                    || pc.getId()
                        != clan.getLeaderId()) {

                return;
            }

            final CCastle war =
                    business.get(castleId);

            if (war == null) {
                return;
            }

            final int currentMoney =
                    war.getPublicMoney();

            if (currentMoney <= 0
                    || currentMoney < drawAmount) {

                return;
            }

            try (CInventoryTransaction tx =
                    CInventoryTransaction.begin(pc, CCastleSiegeManager.TREASURY_ORDER_KEY)) {
                if (tx.grant(CItemId.ADENA, drawAmount) == null) return;
                final Runnable treasury = business.stageTreasury(tx, castleId, -drawAmount);
                tx.commit(() -> {
                    treasury.run();
                    SC_ServerMessage.send(pc, 143, "$457", String.format("$4(%d)", drawAmount));
                });
            }

        } catch (Exception e) {
            Logger.getLogger(CS_Withdraw.class.getName())
                    .log(Level.WARNING, "Castle withdrawal failed", e);
        }
    }
}
