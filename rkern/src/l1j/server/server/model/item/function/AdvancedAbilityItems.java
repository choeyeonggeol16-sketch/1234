package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;

/** Routes learning and active items without changing item eligibility. */
final class AdvancedAbilityItems {
    private AdvancedAbilityItems() {}

    static void use(L1PcInstance pc, L1ItemInstance l1iteminstance, int itemId) {
        switch (itemId) {
            case 70701, 70702, 80805, 80804, 70716, 70704, 70705, 50512, 70712, 70713, 70717, 70718,
                    70719, 10889, 10888, 70732, 70720, 40224 -> PassiveSkillBooks.use(pc, l1iteminstance, itemId);
            case 210122 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.GIGANTIC);
            case 4100100 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.PRIDE);
            case 210008 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.IllUSION_LICH);
            case 210013 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.IllUSION_DIAMONDGOLEM);
            case 41147 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.SOLID_CARRIAGE);
            case 40279 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.DRESS_EVASION);
            case 40271 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.BURNING_SPIRIT);
            case 40228 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.SHINING_ARMOR);
            case 40231 -> SpellBookItems.learnRestored(pc, l1iteminstance, L1SkillId.MAJESTY);
            case 90905, 80889, 70707, 70734, 70709, 70711, 70715, 70722, 44002, 70730, 220013, 70731, 707778, 707780, 707782, 70741 -> SkillLearningItems.use(pc, l1iteminstance, itemId);
            case 70706 -> BerserkSkillConsumable.use(pc);
            case 70708 -> PrimeSkillConsumable.use(pc);
            case 70733 -> MassImmuneSkillConsumable.use(pc);
            case 70710 -> HalphasSkillConsumable.use(pc);
            case 70714 -> PotentialSkillConsumable.use(pc);
            case 44001 -> BurningShotSkillConsumable.use(pc);
            case 70735 -> LiberationSkillConsumable.use(pc);
            case 880800 -> PotentialScrollSelection.usePotentialScroll(pc, l1iteminstance);
            case 70740 -> ImmuneBladeSkillItems.UseImmuneBlade(pc);
        }
    }
}
