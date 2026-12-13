// 마법 교환을 통한 습득 요청을 처리한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.acquire.CSkillAcquisition;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Disconnect;

public final class CS_ExchangeSpell {
    private CS_ExchangeSpell() {}

    public static void handle(CUserSocket client, int selection, boolean invalidSid) {
        if (client == null) return;
        User pc = client.getActiveChar();
        if (pc == null || pc.isGhost()) return;
        if (invalidSid) {
            SC_Disconnect.send(pc);
            return;
        }
        CSkillAcquisition.learnFromNpc(pc, selection, true);
    }
}
