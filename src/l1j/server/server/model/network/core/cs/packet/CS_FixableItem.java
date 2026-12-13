// 수리 가능한 장비 목록을 조회한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_FixWeaponList;

public final class CS_FixableItem {

    private CS_FixableItem() {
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

        SC_FixWeaponList.send(pc);
    }
}
