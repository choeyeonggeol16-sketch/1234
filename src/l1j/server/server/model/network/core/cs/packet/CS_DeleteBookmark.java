// 기억 장소 삭제 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_DeleteBookmark {
    private CS_DeleteBookmark() {}
    public static void handle(CUserSocket client, String bookmarkName) {
        if (client == null) return;
        final User pc = client.getActiveChar();
        if (pc != null) pc.getUserBookmark().DeleteSlot(pc, bookmarkName);
    }
}
