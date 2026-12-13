// 플레이어가 스킬 효과를 받은 뒤 필요한 후속 동작을 처리한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;

public enum PcAfterEffect {
    INSTANCE;

    public void onAffected(CSkillUse su, User pc) {
        if (su == null || pc == null) return;

        if (!pc.refreshLight()) return;

        SC_OwnCharAttrDef.send(pc);
        SC_OwnCharStatus.send(pc);
        su.exSendHappenMessage(pc);
    }
}
