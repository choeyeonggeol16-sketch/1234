// 전체 제작 목록 조회 요청을 처리한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_CRAFT_LIST_ALL_REQ {
    private CS_CRAFT_LIST_ALL_REQ() {}

    public static void handleRequest(CUserSocket client, ProtoReader r) {
        try {

            byte[] hash = null;
            while (!r.isAtEnd()) {
                final int tag = r.tag();
                switch (tag) {
                case 0x0A:
                    hash = r.readBytes();
                    break;
                default:
                    r.skip(tag & 7);
                    break;
                }
            }
            if (hash == null) return;
            User pc = client.getActiveChar();

            SC_CRAFT_LIST_ALL_ACK.send(pc, hash);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }
}
