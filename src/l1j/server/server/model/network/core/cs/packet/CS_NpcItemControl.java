// 펫의 아이템 조작 요청을 받아 추가 처리 없이 반환한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_NpcItemControl {
    private CS_NpcItemControl() {}
    public static void handle(CUserSocket client, int data, int petId, int listNo) {}
}
