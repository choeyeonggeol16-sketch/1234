package l1j.server.server.model.character.skill;

import l1j.server.Config;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.SpellDamageFormula;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;

/** Instant spell damage before the recipient's skill and equipment reductions. */
public final class CSkillEffect_i_m_attack {
    private CSkillEffect_i_m_attack() {}

    public static int rollBase(L1Skills skill) {
        long damage = skill.getDamageValue();
        for (int i = 0; i < skill.getDamageDiceCount(); ++i)
            damage += 1 + GameRandom.nextInt(skill.getDamageDice());
        return Math.clamp(damage, 0, Integer.MAX_VALUE);
    }

    /** Weapon magic uses the same character critical stats as ordinary spells. */
    public static int characterMagicCriticalChance(L1PcInstance pc) {
        return Math.clamp((long) characterMagicCriticalBase(pc, pc.GetStatMCriticalProb())
                + pc.get_magic_critical_rate(), 0, 100);
    }

    public static int characterMagicCriticalBase(L1PcInstance pc, int chance) {
        if (pc.hasSkillEffect(L1SkillId.LIND_MAAN) || pc.hasSkillEffect(L1SkillId.SHAPE_MAAN)
                || pc.hasSkillEffect(L1SkillId.LIFE_MAAN)) {
            chance++;
        }
        return (int) (chance + pc.getBaseMagicCritical() * Config.CHARACTER_MAGICCRI_RATE);
    }

    private static int elementalResistance(L1Character target, int element, MagicBalance balance) {
        if (target instanceof L1PcInstance) {
            return switch (element) {
                case L1Skills.ATTR_EARTH -> target.GetEarthResist();
                case L1Skills.ATTR_FIRE -> target.GetFireResist();
                case L1Skills.ATTR_WATER -> target.GetWaterResist();
                case L1Skills.ATTR_WIND -> target.GetWindResist();
                default -> 0;
            };
        }
        return switch (element) {
            case L1Skills.ATTR_EARTH, L1Skills.ATTR_FIRE, L1Skills.ATTR_WATER, L1Skills.ATTR_WIND ->
                balance.npcElementResistance();
            default -> 0;
        };
    }

    public static int calculate(MagicBalance balance, L1Character caster, L1Character target,
            int rolledDamage, int element, int displayedMr, int spWeightPercent,
            boolean critical, int lawfulBonus, boolean disintegrate) {
        final long hitWithoutInt = (long) caster.getBaseMagicHitByLevelClass()
                + caster.getBaseMagicHitUp() + caster.getMagicHit();
        final long additionalSp = ((long) caster.GetStatSp() - caster.GetStatBaseSp()) * spWeightPercent / 100L;
        // Coefficient A already uses total INT. Only the MR coefficient receives the intrinsic INT hit bonus.
        final int a100 = SpellDamageFormula.spellCoefficientA100(caster.GetTotalStatInt(), additionalSp,
                hitWithoutInt, elementalResistance(target, element, balance));
        long effectiveMr = (long) displayedMr - hitWithoutInt;
        int added = 0;
        if (caster instanceof L1PcInstance pc) {
            effectiveMr -= pc.getMagicHitByInt();
            final var weapon = pc.getWeapon();
            added = pc.getBaseMagicDmg();
            if (weapon != null) added += weapon.getItem().getMagicDmgModifier();
        }
        final int type = target instanceof L1PcInstance pc ? pc.getType() : -1;
        final int b100 = SpellDamageFormula.spellCoefficientB100(balance.defenderCoefficient100(type),
                target.GetTotalStatWis(), effectiveMr);
        int damage = SpellDamageFormula.calculate(rolledDamage, a100, b100, added, 0, lawfulBonus, critical);
        if (disintegrate && caster.getLawful() < 0) {
            final long chaotic = Math.min(32768L, -(long) caster.getLawful());
            damage = (int) (damage * (3276800L - 33L * chaotic) / 3276800L);
        }
        return damage;
    }
}
