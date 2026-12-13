// 현재 위치를 기억 장소로 등록한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_Bookmark {
    private CS_Bookmark() {}
    public static void handle(CUserSocket client, String bookmarkName) {
        if (client == null) return;
        final User pc = client.getActiveChar();
        if (pc != null) pc.getUserBookmark().SaveSlot(pc, bookmarkName);
    }
}
