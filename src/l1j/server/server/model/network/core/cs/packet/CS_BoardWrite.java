// 게시판 글 작성 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.community.CCommunity;

public final class CS_BoardWrite {
    private CS_BoardWrite() { }

    public static void handle(CUserSocket client, int objectId, String title, String content) {
        CCommunity.RequestBBSWrite(client, objectId, title, content);
    }
}
