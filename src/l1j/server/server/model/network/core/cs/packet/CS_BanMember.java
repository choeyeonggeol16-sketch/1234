// 혈맹원 추방 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.CPledgeJoin;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_BanMember {
    private CS_BanMember() {}

    public static void handle(CUserSocket client, String targetName) {
        CPledgeJoin.BanMember(client, targetName);
    }
}
