// 패시브별 선행 조건과 중복 습득 여부를 검사한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemLearningRule.passive;

import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.function.ItemLearningRule.Gate;
import l1j.server.server.model.item.function.ItemLearningRule.Requirement;

final class PassiveSkillLearningRules {
    private PassiveSkillLearningRules() {}

    private static final ItemLearningRule 에볼루션 = passive(CSkillId.에볼루션, Gate.WIZARD_1, Requirement.NONE,
            "이미 습득한 패시브입니다.", "현재 [홀리워크:에볼루션] 패시브를 배울 수 없는 상태입니다");

    private static final ItemLearningRule 맥시멈 = passive(CSkillId.맥시멈, Gate.DARK_ELF_1, Requirement.NONE,
            "이미 습득한 패시브입니다.", "현재 [무빙 악셀레이션:맥시멈] 패시브를 배울 수 없는 상태입니다");

    private static final ItemLearningRule 카배마스터 = passive(CSkillId.카배마스터, Gate.KNIGHT_86, Requirement.NONE,
            "이미 습득한 패시브입니다.", "현재 [카운터 배리어:마스터]를 배울 수 없는 조건입니다");

    private static final ItemLearningRule 리덕션베테랑 = passive(CSkillId.리덕션베테랑, Gate.KNIGHT, Requirement.REDUCTION_ARMOR,
            "이미 습득한 패시브입니다.", "현재 [리덕션아머:베테랑]을 배울 수 없는 조건입니다");

    static ItemLearningRule ruleFor(int itemId) {
        return switch (itemId) {
            case 80804 -> 에볼루션;
            case 70704 -> 맥시멈;
            case 10889 -> 카배마스터;
            case 70720 -> 리덕션베테랑;
            default -> null;
        };
    }
}
