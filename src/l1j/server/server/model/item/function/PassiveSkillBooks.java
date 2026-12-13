// 패시브 기술서 사용 시 해당 스킬의 습득 절차를 실행한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

final class PassiveSkillBooks {
    private PassiveSkillBooks() {}

    static void use(User pc, CItem item, int itemId) {
        ItemLearningRule rule = PassiveSkillLearningRules.ruleFor(itemId);
        if (rule != null && rule.canLearn(pc)) rule.learn(pc, item, PassiveSkillLearningEffects.effectFor(pc, itemId));
    }

}
