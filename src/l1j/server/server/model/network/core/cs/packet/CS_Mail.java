// 편지를 보내거나 우편함을 조회한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.character.post.PostUtil;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_Mail {
    private CS_Mail() {}

    public static void handle(CUserSocket client, int type, int value0, int value1,
            String receiver, String subject, Object object) {
        if (client == null || !client.ownsReadyGameSession()) return;
        final var pc = client.getActiveChar();
        if (pc == null || pc.isGhost()) return;
        switch (type) {
            case 0 -> PostUtil.SendList(pc, 0, 40);
            case 1 -> PostUtil.SendList(pc, 1, 80);
            case 2 -> PostUtil.SendList(pc, 2, 10);
            case 16, 17, 18 -> PostUtil.Read(pc, type, value0);
            case 32 -> PostUtil.WritePrivateMail(pc, receiver, subject, object instanceof String text ? text : null, value0);
            case 33 -> PostUtil.WriteBloodPledgeMail(pc, receiver, subject, object instanceof String text ? text : null, value0);
            case 48, 49, 50 -> PostUtil.Delete(pc, type, 1, value0, null);
            case 64 -> PostUtil.Save(pc, value0);
            case 96, 97, 98 -> PostUtil.Delete(pc, type - 48, value0, value1, object);
            default -> { }
        }
    }
}
