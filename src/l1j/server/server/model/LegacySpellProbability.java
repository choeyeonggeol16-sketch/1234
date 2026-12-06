package l1j.server.server.model;

import static l1j.server.server.model.character.skill.L1SkillId.RETURN_TO_NATURE;
import static l1j.server.server.model.character.skill.L1SkillId.TAMING_MONSTER;
import static l1j.server.server.model.character.skill.L1SkillId.WIND_SHACKLE;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;
import l1j.server.server.utils.eKind;

/** Dice and specialist formulas for spell IDs outside the ordinary probability catalog. */
final class LegacySpellProbability {
    private LegacySpellProbability() {}

    static int calculate(CSkillDB definitions, L1Character caster, L1Character target, int skillId,
            int leverage, boolean applyLegacyResistance) {
        final L1PcInstance player = caster instanceof L1PcInstance pc ? pc : null;
        final L1Skills skill = player != null ? definitions.getTemplate(skillId) : definitions.getNpcTemplate(skillId);
        int probability = switch (skillId) {
            case WIND_SHACKLE -> windShackle(caster, target);
            case RETURN_TO_NATURE -> returnToNature(skill, caster, target);
            default -> rollDice(skill, caster, target, player, skillId, leverage);
        };
        if (!applyLegacyResistance) return probability;

        final eKind kind = skillId == WIND_SHACKLE ? eKind.SPIRIT : null;
        final int resistance = (target.GetSpecialResistance(kind) + target.GetSpecialResistance(eKind.ALL))
                / Config.내성배율;
        if (resistance > 0) probability -= resistance;
        if (player != null && (player.isWizard() || (player.isElf() && skillId == TAMING_MONSTER))) {
            return (int) (probability + Config.CHARACTER_MAGICHIT_RATE * player.getTotalMagicHitup());
        }
        return probability;
    }

    private static int windShackle(L1Character caster, L1Character target) {
        int attackLevel = caster.getLevel();
        final int pierce = caster.GetSpecialPierce(eKind.SPIRIT) + caster.GetSpecialPierce(eKind.ALL);
        if (pierce > 0) attackLevel += Math.round((double) pierce / Config.WIND_SHACKLET);
        final int difference = attackLevel - target.getLevel();
        return Math.max(30, 30 + difference * (difference >= 0 ? 2 : 3));
    }

    private static int returnToNature(L1Skills skill, L1Character caster, L1Character target) {
        final int defenseLevel = target instanceof L1SummonInstance summon ? summon.getMaster().getLevel() : target.getLevel();
        return (int) ((skill.getProbabilityDice() / 10D) * (caster.getLevel() - defenseLevel))
                + skill.getProbabilityValue();
    }

    private static int rollDice(L1Skills skill, L1Character caster, L1Character target, L1PcInstance player,
            int skillId, int leverage) {
        final int sides = skill.getProbabilityDice();
        int count = caster.GetStatBaseSp();
        if (player != null) {
            if (player.isWizard()) count++;
            else if (!player.isDragonknight()) count--;
        }
        int total = 0;
        if (sides > 0) {
            for (int i = 0; i < Math.max(1, count); i++) total += GameRandom.nextInt(sides) + 1;
        }
        int probability = total * leverage / 10 - target.GetMDefendBySkill();
        if (skillId == TAMING_MONSTER) {
            final int maxHp = target.getMaxHp();
            final int currentHp = target.getCurrentHp();
            if (currentHp < maxHp / 4) probability *= 1.3;
            else if (currentHp < maxHp * 2 / 4) probability *= 1.2;
            else if (currentHp < maxHp * 3 / 4) probability *= 1.1;
        }
        return probability;
    }
}
