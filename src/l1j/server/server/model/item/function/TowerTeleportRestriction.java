// 탑 이동을 막는 상태 효과가 있는지 확인한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;

final class TowerTeleportRestriction {
    private TowerTeleportRestriction() {}

    static boolean rejectIfBlocked(User pc) {
        if (!pc.hasSkillEffect(CSkillId.쉐도우제약) && !pc.hasSkillEffect(CSkillId.버닝샷)) return false;
        SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
        return true;
    }
}
