// 스킬 습득에 필요한 선행 조건과 습득 후 효과를 정의한다.
package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

final class ItemLearningRule {
    enum Gate {
        CROWN_85(0, 85), CROWN_ADVANCE(0, 0),
        KNIGHT(1), KNIGHT_86(1, 86), ELF_85(2, 85),
        WIZARD(3), WIZARD_1(3, 1),
        DARK_ELF_1(4, 1), DARK_ELF_80(4, 80),
        DRAGON_KNIGHT_1(5, 1),
        WARRIOR_1(7, 1), WARRIOR_85(7, 85),
        IMMUNE_BLADE(-1, 0);

        private final int playerClass, minimumLevel;

        Gate(int playerClass) { this(playerClass, -1); }
        Gate(int playerClass, int minimumLevel) {
            this.playerClass=playerClass; this.minimumLevel=minimumLevel;
        }

        boolean allows(User pc) {
            if (playerClass>=0 && pc.getType()!=playerClass) return false;
            if (minimumLevel<0) return true;
            return pc.getLevel()>=requiredLevel();
        }

        int requiredLevel() {
            return switch(this) {
                case CROWN_ADVANCE -> Config.어드밴스레벨;
                case IMMUNE_BLADE -> Config.이뮨투함블레이드레벨;
                default -> minimumLevel;
            };
        }
    }

    enum Requirement {
        NONE,
        REDUCTION_ARMOR;

        boolean allows(User pc) {
            if (this == NONE || pc.HaveSkill(CSkillId.REDUCTION_ARMOR)) return true;
            pc.sendPackets("리덕션 아머를 배운 후 습득가능합니다.");
            return false;
        }
    }

    private final boolean passive, duplicateFirst, requiresAction;
    private final int target;
    private final Gate gate;
    private final Requirement requirement;
    private final String alreadyKnown, unavailable;

    private ItemLearningRule(boolean passive, int target, Gate gate,
            Requirement requirement, boolean duplicateFirst, boolean requiresAction,
            String alreadyKnown, String unavailable) {
        this.passive=passive; this.target=target;
        this.gate=gate; this.requirement=requirement; this.duplicateFirst=duplicateFirst;
        this.requiresAction=requiresAction; this.alreadyKnown=alreadyKnown; this.unavailable=unavailable;
    }

    static ItemLearningRule passive(int skill, Gate gate,
            Requirement requirement, String alreadyKnown, String unavailable) {
        return new ItemLearningRule(true, skill, gate, requirement,
                true, false, alreadyKnown, unavailable);
    }

    static ItemLearningRule exchange(int itemId, Gate gate, boolean duplicateFirst,
            boolean requiresAction, String alreadyKnown, String unavailable) {
        return new ItemLearningRule(false, itemId, gate, Requirement.NONE,
                duplicateFirst, requiresAction, alreadyKnown, unavailable);
    }

    boolean canLearn(User pc) {
        if (!duplicateFirst && !gate.allows(pc)) return unavailable(pc);
        if (passive ? pc.hasSkillEffect(target) : pc.getInventory().HaveItemByClassId(target)) {
            pc.sendPackets(alreadyKnown);
            return false;
        }
        if (!requirement.allows(pc)) return false;
        if (duplicateFirst && !gate.allows(pc)) return unavailable(pc);
        return !requiresAction || CCreatureSkillMod.CanUseItem(pc);
    }

    private boolean unavailable(User pc) {
        pc.sendPackets(unavailable);
        return false;
    }

    int tooltipClassMask() {
        return gate.playerClass < 0 ? 0 : 1 << gate.playerClass;
    }

    int tooltipMinimumLevel() {
        return gate.requiredLevel();
    }

    void learn(User pc, CItem item, Runnable effect) {
        if (passive) DurablePassiveLearningTransaction.useDurablePassive(pc, item, target, effect);
        else ItemReceiptOperations.UseDurableExchange(pc, item, target, effect);
    }

    static void finishPassive(User pc, int skill) {
        pc.setSkillEffect(skill, -1);
        playLearnSound(pc);
    }

    static void playLearnSound(User pc) {
        SC_SkillSound.send(pc, pc.getId(), 224);
        SC_SkillSound.broadcast(pc, pc.getId(), 224);
    }
}
