// 대화창에서 선택한 명령을 대화 상대에게 전달한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_NpcAction {
    private CS_NpcAction() {}

    public static void handle(CUserSocket client, int objid, String s, String s2, byte[] actionData) {
        CUserPacketHandler.OnNpcActionPacket(client, objid, s, s2, actionData);
    }

    public static void 마빈경험치지급2(User pc) {
        NpcExperienceCommands.마빈경험치지급2(pc);
    }

    public static void 마빈경험치지급6(User pc) {
        NpcExperienceCommands.마빈경험치지급6(pc);
    }
}
