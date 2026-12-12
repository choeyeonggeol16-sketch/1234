package l1j.server.server.model.character.skill;

import static l1j.server.server.model.character.skill.L1SkillId.*;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.L1CastleLocation;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.SpellDamageFormula;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;

/** Instant spell damage calculation and recipient-specific final modifiers. */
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
        return chance + pc.getBaseMagicCritical();
    }

    private static int playerElementalResistance(L1Character target, int element) {
        return switch (element) {
            case L1Skills.ATTR_EARTH -> target.GetEarthResist();
            case L1Skills.ATTR_FIRE -> target.GetFireResist();
            case L1Skills.ATTR_WATER -> target.GetWaterResist();
            case L1Skills.ATTR_WIND -> target.GetWindResist();
            default -> 0;
        };
    }

    private static boolean isElemental(int element) {
        return switch (element) {
            case L1Skills.ATTR_EARTH, L1Skills.ATTR_FIRE, L1Skills.ATTR_WATER, L1Skills.ATTR_WIND -> true;
            default -> false;
        };
    }

    private static int npcElementDamageRate(L1Character target, int element) {
        if (target instanceof L1NpcInstance npc) {
            final var template = npc.getNpcTemplate();
            if (template != null) return template.getElementDamageRate(element);
        }
        return 100;
    }

    public static int calculate(MagicBalance balance, L1Character caster, L1Character target,
            int rolledDamage, int element, int displayedMr, int spWeightPercent,
            boolean critical, boolean disintegrate) {
        final long hitWithoutInt = (long) caster.getBaseMagicHitByLevelClass()
                + caster.getBaseMagicHitUp() + caster.getMagicHit();
        // NC NPC templates already define MB + ML as their base SP. Include it
        // in spell damage once; retain the legacy bonus-SP formula otherwise.
        final var npcTemplate = caster instanceof L1NpcInstance npc ? npc.getNpcTemplate() : null;
        final long damageSp = (long) caster.GetStatSp()
                - (npcTemplate != null && npcTemplate.hasNcMagicStats() ? 0L : caster.GetStatBaseSp());
        final long weightedSp = damageSp * spWeightPercent / 100L;
        // Magic hit offsets MR in coefficient B.
        final boolean npcElemental = !(target instanceof L1PcInstance) && isElemental(element);
        final int elementRate = npcElemental ? npcElementDamageRate(target, element) : 100;
        if (elementRate == 0) return 0;
        // Preserve neutral NPC balance and apply susceptibility to the attack
        // coefficient, before MR and flat magic damage. Zero remains immune.
        final int a100 = npcElemental
                ? SpellDamageFormula.spellNpcElementCoefficientA100(caster.GetTotalStatInt(), weightedSp, elementRate)
                : SpellDamageFormula.spellCoefficientA100(caster.GetTotalStatInt(), weightedSp,
                        target instanceof L1PcInstance ? playerElementalResistance(target, element) : 0);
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
        int damage = SpellDamageFormula.calculate(rolledDamage, a100, b100, added, 0, critical);
        if (disintegrate && caster.getLawful() < 0) {
            final long chaotic = Math.min(32768L, -(long) caster.getLawful());
            damage = (int) (damage * (3276800L - 33L * chaotic) / 3276800L);
        }
        return damage;
    }

    public static int calcFireWallDamage(CSkillDB definitions, L1Character target) {
        if (blocksDamage(target)) return 0;
        final int baseDamage = definitions.getTemplate(FIRE_WALL).getDamageValue();
        if (baseDamage <= 0) return 0;
        if (!(target instanceof L1PcInstance))
            return SpellDamageFormula.scaleNpcElementDamage(baseDamage, npcElementDamageRate(target, L1Skills.ATTR_FIRE));
        final int resistance = Math.min(100, target.GetFireResist());
        return Math.max(1, baseDamage - resistance / 2);
    }

    public static boolean blocksDamage(L1Character target) {
        return (target instanceof L1PcInstance && target.hasSkillEffect(ABSOLUTE_BARRIER))
                || target.hasSkillEffect(ICE_LANCE) || target.hasSkillEffect(EARTH_BIND)
                || target.hasSkillEffect(MOB_BASILL) || target.hasSkillEffect(MOB_COCA);
    }

    public static int calcFinalDamage(L1Character caster, L1Character target, int damage, int leverage) {
        final L1PcInstance player = caster instanceof L1PcInstance pc ? pc : null;
        if (target instanceof L1PcInstance defender) {
            return applyPcMagicDefense(caster, player, defender, damage, leverage);
        }
        return applyNpcMagicDefense(player, target, damage, leverage);
    }

    private static int applyPcMagicDefense(L1Character caster, L1PcInstance player,
            L1PcInstance defender, int damage, int leverage) {
        damage = Math.clamp((long) damage * leverage / 10, Integer.MIN_VALUE, Integer.MAX_VALUE);
        if (player != null && defender.getPVPMagicDamageReduction() > 0) {
            damage -= defender.getPVPMagicDamageReduction() * 0.01 * damage;
        }
        if (defender.hasSkillEffect(REDUCTION_ARMOR)) {
            damage -= (Math.max(50, defender.getLevel()) - 50) / 5 + 1;
        }
        if (defender.hasSkillEffect(MAJESTY)) {
            damage -= (Math.max(50, defender.getLevel()) - 50) / 5 + 1;
        }

        if (player == null && isControlledSummonOutsideWar(caster, defender)) {
            damage /= 8;
        }
        if (damage > 0 && defender.hasSkillEffect(IMMUNE_TO_HARM)) {
            damage -= damage * defender.getImmuneReduction();
        }
        if (player != null) {
            if (player.hasSkillEffect(잠재력이뮨무시) && defender.hasSkillEffect(IMMUNE_TO_HARM)) {
                damage += defender.getImmuneReduction() * Config.잠재력이뮨 * damage;
            }
            if (defender.hasSkillEffect(잠재력pvp마법감소1)) {
                damage -= damage * 0.1;
            }
            if (defender.hasSkillEffect(잠재력pvp마법감소2)) {
                damage -= damage * 0.05;
            }
            if (defender.hasSkillEffect(잠재력pvp마법감소3)) {
                damage -= damage * 0.02;
            }
        }

        final double reduction = (double) defender.getDamageReductionByArmor() + defender.getDamageReduction();
        return (int) Math.max(damage - reduction * Config.MAGIC_REDUCTION_RATION, 0);
    }

    private static int applyNpcMagicDefense(L1PcInstance player, L1Character target, int damage, int leverage) {
        damage = Math.clamp((long) damage * leverage / 10, Integer.MIN_VALUE, Integer.MAX_VALUE);
        if (player == null) return damage;

        if (isControlledSummonOutsideWar(target, target)) {
            damage /= 8;
        }
        if (target instanceof L1NpcInstance npc) {
            final int npcId = npc.getNpcTemplate().get_npcId();
            if (npcId >= 45912 && npcId <= 45915 && !player.hasSkillEffect(STATUS_HOLY_WATER)) {
                damage = 0;
            }
            if (npcId == 45916 && !player.hasSkillEffect(STATUS_HOLY_MITHRIL_POWDER)) {
                damage = 0;
            }
            if (npcId == 45941 && !player.hasSkillEffect(STATUS_HOLY_WATER_OF_EVA)) {
                damage = 0;
            }
            if (npcId >= 46068 && npcId <= 46091 && player.getCurrentSpriteId() == 6035) {
                damage = 0;
            }
            if (npcId >= 46092 && npcId <= 46106 && player.getCurrentSpriteId() == 6034) {
                damage = 0;
            }
            if (npc.getNpcTemplate().get_gfxid() == 7684 && !player.hasSkillEffect(PAP_FIVEPEARLBUFF)) {
                damage = 0;
            }
            if (npc.getNpcTemplate().get_gfxid() == 7805 && !player.hasSkillEffect(PAP_MAGICALPEARLBUFF)) {
                damage = 0;
            }
            if (npc.getNpcTemplate().get_gfxid() == 7864 || npc.getNpcTemplate().get_gfxid() == 7869
                    || npc.getNpcTemplate().get_gfxid() == 7870) {
                damage *= 1.5;
            }
        }
        return damage;
    }

    private static boolean isControlledSummonOutsideWar(L1Character actor, L1Character location) {
        final int castleId = L1CastleLocation.getCastleIdByArea(location);
        final boolean atWar = castleId > 0 && CCastleSiegeManager.getInstance().isNowWar(castleId);
        return !atWar && actor instanceof L1SummonInstance summon && summon.isExsistMaster();
    }

}
