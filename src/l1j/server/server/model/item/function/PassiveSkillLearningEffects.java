// 패시브 스킬을 배울 때 적용할 효과를 찾는다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemLearningRule.finishPassive;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_SkillBrave;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class PassiveSkillLearningEffects {
    private PassiveSkillLearningEffects() {}

    static Runnable effectFor(User pc, int itemId) {
        return switch (itemId) {
            case 80804 -> () -> {
                finishPassive(pc, CSkillId.에볼루션);
                if (pc.hasSkillEffect(CSkillId.HOLY_WALK)) {
                    pc.removeSkillEffect(CSkillId.HOLY_WALK);
                    pc.setSkillEffect(CSkillId.STATUS_ELFBRAVE, 300 * 1000);
                    SC_SkillBrave.send(pc, pc.getId(), 3, 300 * 1000);
                    SC_SkillBrave.broadcast(pc, pc.getId(), 3, 0);
                    SC_InventoryIcon.icoNew(pc, CSkillId.에볼루션, 3907, 300, true);
                    pc.setBraveSpeed(1);
                }
                SC_SystemMessage.send(pc, "\\aH홀리워크 사용 시 이동 및 공격속도가 증가됩니다.");
            };
            case 70704 -> () -> {
                finishPassive(pc, CSkillId.맥시멈);
                if (pc.hasSkillEffect(CSkillId.MOVING_ACCELERATION)) {
                    pc.removeSkillEffect(CSkillId.MOVING_ACCELERATION);
                    pc.setSkillEffect(CSkillId.STATUS_ELFBRAVE, 960 * 1000);
                    SC_SkillBrave.send(pc, pc.getId(), 3, 960 * 1000);
                    SC_SkillBrave.broadcast(pc, pc.getId(), 3, 0);
                    SC_InventoryIcon.icoNew(pc, CSkillId.맥시멈, 3902, 960, true);
                    pc.setBraveSpeed(1);
                }
                SC_SystemMessage.send(pc, "\\aH무빙악셀레이션 사용 시 공격속도가 증가됩니다.");
            };
            case 10889 -> () -> {
                finishPassive(pc, CSkillId.카배마스터);
                SC_SystemMessage.send(pc, "\\aH[카운터 배리어:마스터]를 습득하였습니다.");
                SC_SystemMessage.send(pc, "\\aH카운터 배리어 발동 시 HP의 일정량을 회복 합니다.");
            };
            case 70720 -> () -> {
                if (pc.hasSkillEffect(CSkillId.REDUCTION_ARMOR)) {
                    pc.removeSkillEffect(CSkillId.REDUCTION_ARMOR);
                }
                finishPassive(pc, CSkillId.리덕션베테랑);
                SC_SystemMessage.send(pc, "\\aH[리덕션아머:베테랑]을 습득하였습니다.");
                SC_SystemMessage.send(pc, "\\aH리덕션 아머 사용 시 공포내성 +3 효과가 적용됩니다.");
            };
            default -> throw new IllegalArgumentException("Unknown learning item: " + itemId);
        };
    }
}
