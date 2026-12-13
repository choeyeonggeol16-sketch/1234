// 친구 목록과 접속 상태를 조회한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.datatables.CFriendsDb;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Buddy;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class CS_QueryBuddy {
    private CS_QueryBuddy() {}
    public static void handle(CUserSocket client) {
        if (client == null) return;
        final User pc = client.getActiveChar();
        if (pc == null || pc.isLogoutStarted()) return;
        final long epoch = pc.getCacheDSessionEpoch();
        CFriendsDb.getInstance().MakeFriendList(pc, buddy -> {
            if (client.isCurrentCharacter(pc) && !pc.isLogoutStarted() && pc.getCacheDSessionEpoch() == epoch)
                SC_Buddy.sendSnapshot(client, buddy);
        }, () -> {
            if (client.isCurrentCharacter(pc) && !pc.isLogoutStarted() && pc.getCacheDSessionEpoch() == epoch)
                SC_SystemMessage.send(pc, "친구 목록을 불러오지 못했습니다.");
        });
    }
}
