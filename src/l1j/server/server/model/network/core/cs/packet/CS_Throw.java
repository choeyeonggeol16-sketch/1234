// 진행 중인 낚시를 취소한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_Throw {

    private CS_Throw() {
    }

    public static void handle(
            CUserSocket client) {

        if (client == null) {
            return;
        }

        final User pc =
                client.getActiveChar();

        if (pc == null) {
            return;
        }

        CFishingController.getInstance().CancelFishing(pc, 0, true);
    }
}
