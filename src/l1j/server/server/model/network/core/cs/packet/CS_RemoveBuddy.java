// 친구 목록에서 캐릭터를 삭제한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.datatables.CFriendsDb;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class CS_RemoveBuddy {
    private CS_RemoveBuddy() {}
    public static void handle(CUserSocket client, String charName) {
        if (client == null || charName == null || charName.isEmpty()) return;
        final User pc = client.getActiveChar();
        if (pc == null || pc.isLogoutStarted()) return;
        final long epoch = pc.getCacheDSessionEpoch();
        CFriendsDb.getInstance().BreakFriendship(pc, charName, result -> {
            if (result == CFriendsDb.FAILED && client.isCurrentCharacter(pc)
                    && !pc.isLogoutStarted() && pc.getCacheDSessionEpoch() == epoch)
                SC_SystemMessage.send(pc, "친구 삭제에 실패했습니다.");
        });
    }
}
