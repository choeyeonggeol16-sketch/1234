package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;

/** Routes learning and active items without changing item eligibility. */
final class AdvancedAbilityItems {
    private AdvancedAbilityItems() {}

    static int restoredSpellBookSkill(int itemId) {
        return switch (itemId) {
            case 210122 -> CSkillId.GIGANTIC;
            case 4100100 -> CSkillId.PRIDE;
            case 210008 -> CSkillId.IllUSION_LICH;
            case 210013 -> CSkillId.IllUSION_DIAMONDGOLEM;
            case 41147 -> CSkillId.SOLID_CARRIAGE;
            case 40279 -> CSkillId.DRESS_EVASION;
            case 40271 -> CSkillId.BURNING_SPIRIT;
            case 40228 -> CSkillId.SHINING_ARMOR;
            case 40231 -> CSkillId.MAJESTY;
            default -> 0;
        };
    }

    static void use(User pc, CItem itemInstance, int itemId) {
        final int skillId = restoredSpellBookSkill(itemId);
        if (skillId != 0) {
            SpellBookItems.learnRestored(pc, itemInstance, skillId);
            return;
        }
        switch (itemId) {
            case 70701, 70702, 80805, 80804, 70716, 70704, 50512, 70712, 70713, 70717, 70718,
                    70719, 10889, 10888, 70732, 70720, 40224 -> PassiveSkillBooks.use(pc, itemInstance, itemId);
            case 90905, 70707, 70734, 70709, 70711, 70715, 70722, 44002, 70730, 220013, 70731, 707778, 707780, 707782, 70741 -> SkillLearningItems.use(pc, itemInstance, itemId);
            case 70706 -> BerserkSkillConsumable.use(pc);
            case 70708 -> PrimeSkillConsumable.use(pc);
            case 70733 -> MassImmuneSkillConsumable.use(pc);
            case 70710 -> HalphasSkillConsumable.use(pc);
            case 70714 -> PotentialSkillConsumable.use(pc);
            case 44001 -> BurningShotSkillConsumable.use(pc);
            case 70735 -> LiberationSkillConsumable.use(pc);
            case 880800 -> PotentialScrollSelection.usePotentialScroll(pc, itemInstance);
            case 70740 -> ImmuneBladeSkillItems.UseImmuneBlade(pc);
        }
    }
}
