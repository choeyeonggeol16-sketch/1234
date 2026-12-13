// 본인 순위 조회 요청을 처리한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.rank.business.RankBusiness;

public final class CS_MY_RANKING_REQ {
    private CS_MY_RANKING_REQ() {}

    public static void handleRequest(CUserSocket client, ProtoReader r) {
        long version = 0;
        boolean hasVersion = false;

        try {
            while (!r.isAtEnd()) {
                int tag = r.tag();
                switch (tag) {
                case 0x08:
                    version = r.varint64();
                    hasVersion = true;
                    break;
                default:
                    r.skip(tag & 7);
                    break;
                }
            }
        } catch (Exception e) {
            System.out.println("[CS_MY_RANKING_REQ] parse fail: " + e);
            return;
        }

        if (!hasVersion) return;

        User pc = client.getActiveChar();
        if (pc == null) return;

        RankBusiness.getInstance().ack_private_version(pc, version);
    }
}
