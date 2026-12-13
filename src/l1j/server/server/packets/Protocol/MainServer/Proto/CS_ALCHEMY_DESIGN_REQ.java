// 마법인형 합성법 조회 요청을 처리한다.
package l1j.server.server.packets.Protocol.MainServer.Proto;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.utils.HexHelper;

public final class CS_ALCHEMY_DESIGN_REQ {
    private CS_ALCHEMY_DESIGN_REQ() {}

    public static void handleRequest(CUserSocket client, ProtoReader r) {
        byte[] hashValue = null;
        boolean hasHash = false;

        try {
            while (!r.isAtEnd()) {
                int tag = r.tag();
                switch (tag) {
                case 0x0A:
                    hashValue = r.readBytes();
                    hasHash = true;
                    break;
                default:
                    r.skip(tag & 7);
                    break;
                }
            }
        } catch (Exception e) {
            System.out.println("[CS_ALCHEMY_DESIGN_REQ] parse fail: " + e);
            return;
        }

        if (!hasHash) return;

        User pc = client.getActiveChar();
        if (pc == null) return;

        if (pc.isGm())
            System.out.println(HexHelper.toSourceString(hashValue, hashValue.length));

        SC_ALCHEMY_EXTRA_INFO_NOTI.send(pc);
        SC_ALCHEMY_DESIGN_ACK.send(pc, hashValue);
    }
}
