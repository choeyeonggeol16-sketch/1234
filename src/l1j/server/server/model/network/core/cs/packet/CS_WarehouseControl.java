package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_RetrieveList;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class CS_WarehouseControl {

    private CS_WarehouseControl() {
    }

    public static void handle(
            CUserSocket client,
            int type,
            int value1,
            int value2) {

        if (client == null) {
            return;
        }

        final L1PcInstance pc =
                client.getActiveChar();

        if (pc == null) {
            return;
        }

        final Account account = client.getAccount();
        if (account == null) return;
        if (account.isGamePasswordChanging()) {
            SC_SystemMessage.send(pc, "창고 비밀번호를 변경 중입니다.");
            return;
        }
        final int gamePassword = account.getGamePassword();

        switch (type) {

        /*
         * 창고 비밀번호 설정
         *
         * value1 = oldPass
         * value2 = newPass
         */
        case 0:

            if (gamePassword == 0
                    || gamePassword == value1) {

                client.ClearWarehouseView();
                if (!account.requestGamePassword(client, pc, gamePassword, value2))
                    SC_SystemMessage.send(pc, "창고 비밀번호 변경에 실패했습니다.");

            } else {

                SC_ServerMessage.send(pc, 835);
            }

            return;

        /*
         * 창고 찾기
         *
         * value1 = chkPass
         * value2 = objId
         */
        case 1:

            if (gamePassword == 0
                    || gamePassword == value1) {

                if (pc.getLevel() >= 5) {

                    SC_RetrieveList.sendPrivate(pc, value2, value1);
                }

            } else {

                client.ClearWarehouseView();
                SC_ServerMessage.send(pc, 835);
            }

            return;

        default:
            return;
        }
    }
}
