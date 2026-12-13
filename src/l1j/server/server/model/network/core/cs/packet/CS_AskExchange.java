// 다른 캐릭터에게 교환을 제안한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CTrade;
import l1j.server.server.model.inventory.CTradeManager;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Disconnect;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.utils.FaceToFace;

public final class CS_AskExchange {

    private CS_AskExchange() {
    }

    public static void handle(
            CUserSocket client) {

        if (client == null) {
            return;
        }

        final User player =
                client.getActiveChar();

        if (player == null
                || player.isGhost()
                || player.isItemTransferBusy()
                || player.isTradeResolving()) {

            return;
        }

        if (player.getOnlineStatus() == 0) {

            client.kick();

            return;
        }

        if (CTrade.HasPendingTradeBlocker(player)) {

            player.sendPackets(
                    "변경권을 사용 중이거나 취소하셨으므로 리스 후에 교환 가능합니다.");

            return;
        }

        if (player.getTradeID() > 0) {

            SC_SystemMessage.send(player, "당신은 현재 교환 중인 상태입니다.");

            return;
        }

        if (player.getMapId() == 5554) {

            player.sendPackets(
                    "해당 맵에서는 사용할 수 없습니다.");

            return;
        }

        if (player.isInvisble()) {

            SC_ServerMessage.send(player, 334);

            return;
        }

        final User target =
                FaceToFace.faceToFace(player);

        if (target == null || target == player) {
            return;
        }
        if (target.isItemTransferBusy() || target.isTradeResolving()) {
            SC_SystemMessage.send(player, "상대방이 거래를 처리 중입니다. 잠시 후 다시 시도해 주세요.");
            return;
        }

        if (player
                .getAccountName()
                .equalsIgnoreCase(
                        target.getAccountName())) {

            SC_Disconnect.send(player);

            SC_Disconnect.send(target);

            return;
        }

        if (CTrade.HasPendingTradeBlocker(target)) {

            player.sendPackets(
                    "상대방이 변경권을 사용 중이거나 취소하셨으므로 상대방이 리스 후에 교환 가능합니다.");

            return;
        }

        if (target.isParalyzed()) {
            return;
        }

        if (!CTradeManager.getInstance().CreateTrade(player, target))
            SC_SystemMessage.send(player, "상대방이 거래를 처리 중입니다. 잠시 후 다시 시도해 주세요.");
    }

}
