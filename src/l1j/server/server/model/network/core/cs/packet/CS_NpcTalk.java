// 대화 대상과 거리를 확인하고 대화를 시작한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_NpcTalk {
    private CS_NpcTalk() {}

    public static void handle(CUserSocket client, int objId) {
        CUserPacketHandler.OnNpcTalkPacket(client, objId);
    }
}
