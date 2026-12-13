// 성 금고 입금 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.world.siege.CCastle;
import l1j.server.server.model.world.siege.CCastleSiegeManager;

public final class CS_Deposit {

    private CS_Deposit() {
    }

    public static void handle(
            CUserSocket client,
            int targetId,
            int amount) {

        if (client == null) {
            return;
        }

        final User player =
                client.getActiveChar();

        if (player == null
                || player.isGhost()) {

            return;
        }

        if (targetId
                != player.getId()) {

            return;
        }

        final CPledge clan =
                CWorld
                        .getInstance()
                        .getClan(
                                player.getClanid());

        if (clan == null) {
            return;
        }

        final int castleId =
                clan.getCastleId();

        if (castleId == 0) {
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

        if (business.isNowWar(castleId)) {

            SC_ChatPacket.sendDirect(player, player, "공성 중에는 불가능합니다.");

            return;
        }

        if (amount <= 0) {
            return;
        }

        final CCastle war =
                business.get(castleId);

        if (war == null) {
            return;
        }

        final long currentMoney =
                war.getPublicMoney();

        final long newMoney =
                currentMoney + (long) amount;

        if (newMoney > 2_000_000_000L
                || newMoney < currentMoney) {

            SC_ChatPacket.sendDirect(player, player, "더 이상 공금을 입금할 수 없습니다.");

            return;
        }

        try (CInventoryTransaction tx =
                CInventoryTransaction.begin(player, CCastleSiegeManager.TREASURY_ORDER_KEY)) {
            if (!tx.debit(CItemId.ADENA, amount)) return;
            final Runnable treasury = business.stageTreasury(tx, castleId, amount);
            tx.commit(treasury);
        } catch (RuntimeException failure) {
            SC_ChatPacket.sendDirect(player, player, "입금을 완료하지 못했습니다. 잔액을 확인해 주세요.");
        }
    }
}
