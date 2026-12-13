// 게시판 글 열람 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.community.CCommunity;

public final class CS_BoardRead {
    private CS_BoardRead() { }

    public static void handle(CUserSocket client, int objectId, int id) {
        CCommunity.RequestBBSRead(client, objectId, id);
    }
}
