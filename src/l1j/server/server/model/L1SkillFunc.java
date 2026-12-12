package l1j.server.server.model;

import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import static l1j.server.server.model.character.skill.L1SkillId.*;


import l1j.server.Config;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack_mp;
import l1j.server.server.model.character.skill.L1SkillUse;
import l1j.server.server.model.character.combat.attack.CEnchantedWeaponMagic;
import l1j.server.server.model.character.combat.attack.CWeaponProcHit;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.character.companion.basic.skills.CompanionSkillStats;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.combat.CCreatureTrigger;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.ItemSkill.Doll.MagicDollCombatProcs;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Kind;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;
/** Spell resolution reads the cast and target directly. The cast holds its latest hit result. */
public final class L1SkillFunc {

    private L1SkillFunc() {}

    /** Companion spell bonus on the current hit, before elements and PvP scaling. */
    public static double ApplyBonusToAttackDamage(double damage, L1CompanionInstance attacker,
            L1Character target, CompanionSkillStats skill) {
        final var passive = attacker.get_skill_effect();
        final int percent = passive.get_spell_dmg_multi() + skill.get_spell_dmg_multi();
        final int flat = passive.get_spell_dmg_add() + skill.get_spell_dmg_add();
        // The old multi getter includes INT's skill_dmg. Preserve its minimum spell
        // hit on ordinary attacks without turning INT into a percentage on every hit.
        if (percent <= 0 && flat <= 0 && attacker.get_spell_dmg_multi() <= 0) return damage;
        final double bonus = Math.max(0.0, damage) * percent / 100.0 + flat;
        final double reduction = target.GetMDefendAndConsumeErase() * CompanionSettings.REDUCTION_BY_MR;
        return damage + Math.max(1.0, bonus - reduction);
    }

    public static boolean calcProbabilityMagic(L1SkillUse cast, L1Character target, int skillId) {
        return SpellProbabilityResolver.roll(cast.skillSnapshot(), cast.hdUser(), target, skillId, cast.getLeverage());
    }

    public static boolean isMagicStackEligible(L1SkillUse cast, L1Character target, int skillId) {
        // Player Howl deals a fixed hit through SkillCalc.
        return cast.hdSkillUseType() != L1SkillUse.TYPE_GMBUFF && target instanceof L1PcInstance
                && skillId != MIND_BREAK && (skillId != HOWL || !(cast.hdUser() instanceof L1PcInstance));
    }

    public static int calcMagicAttackDamage(L1SkillUse cast, L1Character target, int skillId) {
        final L1Character caster = cast.hdUser();
        final L1PcInstance player = caster instanceof L1PcInstance pc ? pc : null;
        final L1PcInstance targetPc = target instanceof L1PcInstance pc ? pc : null;
        final boolean ordinarySpell = cast.hdSkillUseType() != L1SkillUse.TYPE_GMBUFF;
        final boolean applyMagicStack = isMagicStackEligible(cast, target, skillId);
        final var definitions = cast.skillSnapshot();
        final int leverage = cast.getLeverage();
        final L1Skills skill = player != null ? definitions.getTemplate(skillId) : definitions.getNpcTemplate(skillId);
        if (skill == null || skill.getType() != L1Skills.TYPE_ATTACK
                || skillId == FIRE_WALL || skillId == LIFE_STREAM || skillId == FINAL_BURN) {
            cast.hdSetSpellHit(false, applyMagicStack, 0, 0);
            return 0;
        }

        int spellHitEvents = 0;
        if (ordinarySpell && player != null && CEnchantedWeaponMagic.isTargetAdmitted(player, target)) {
            final L1NpcInstance targetNpc = target instanceof L1NpcInstance npc ? npc : null;
            if (skill.getArea() == 0
                    && (targetPc != null || L1MonsterInstance.UsesStandardMonsterLifecycle(targetNpc))) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL;
            } else if (targetPc != null && applyMagicStack && player.getCombatProcDoll() != null) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL_DOLL_ONLY;
            }
        }

        final boolean singleTarget = skill.getArea() == 0;
        final int rolled = CSkillEffect_i_m_attack.rollBase(skill);
        int itemCriticalSound = 0;
        boolean criticalDamage = false;
        if (singleTarget && player == null) {
            criticalDamage = GameRandom.isWinning(100, 15);
        } else if (singleTarget && spellHitEvents == CWeaponProcHit.DIRECT_SPELL) {
            itemCriticalSound = CItemTriggerSkills.criticalSound(player, Kind.MAGIC_CRITICAL);
            criticalDamage = itemCriticalSound != 0
                    || GameRandom.isWinning(100, CSkillEffect_i_m_attack.characterMagicCriticalChance(player));
        }
        cast.hdSetSpellHit(criticalDamage, applyMagicStack, spellHitEvents, itemCriticalSound);
        final int baseDamage = CSkillEffect_i_m_attack.calculate(definitions.magicBalance(), caster, target,
                rolled, skill.getAttr(), target.GetMDefendBySkill(), 100, criticalDamage,
                skill.getSkillId() == DISINTEGRATE);
        int damage = CSkillEffect_i_m_attack.calcFinalDamage(caster, target, baseDamage, leverage);

        if (targetPc != null) {
            damage = CItemTriggerSkills.applySpellDamageReduction(targetPc, skillId, damage);
            if (!applyMagicStack && damage > targetPc.getCurrentHp()) {
                final int barrierMp = targetPc.isElf() && targetPc.hasSkillEffect(SOUL_BARRIER)
                        ? targetPc.getCurrentMp() : 0;
                damage = Math.min(damage, targetPc.getCurrentHp() + barrierMp);
            }
            if (damage > 0 && CCreatureSkillMod.CanGetDamageHP(targetPc)
                    && CCreatureTrigger.TriggerSkillByMagicDamage(caster, targetPc)) {
                return 0;
            }
        } else {
            damage = Math.min(damage, target.getCurrentHp());
        }
        // The src22 spell resolver triggers doll procs on PC->PC magic hits.
        // Werewolf procs are physical-melee only, and cannot trigger from a spell.
        if (!ordinarySpell && player != null && targetPc != null && damage > 0) {
            damage = MagicDollCombatProcs.applyOnHit(player, targetPc, damage, false);
        }
        return damage;
    }

    public static void applyDamageToTarget(L1SkillUse cast, L1Character target, int damage, int drainMana,
            boolean showDamageMotion,
            boolean appliesCalculatedAttack, boolean hpDrainSkill) {
        final boolean useAttackEffects = appliesCalculatedAttack && damage > 0;
        final int hitEvents = useAttackEffects ? cast.hdSpellHitEvents() : 0;
        final long sounds = useAttackEffects ? CItemTriggerSkills.packAttackSounds(cast.hdSpellCriticalSound(), 0) : 0L;
        applyDamageToTarget(cast.hdUser(), target, damage, drainMana, sounds, hitEvents, showDamageMotion,
                cast.hdSkillUseType() != L1SkillUse.TYPE_GMBUFF, cast.hdSpellStacks(), useAttackEffects && hpDrainSkill);
    }

    /** Applies direct scripted damage without a spell roll or attacker proc. */
    public static void applyDamageToTarget(L1Character caster, L1Character target, int damage) {
        applyDamageToTarget(caster, target, damage, 0, 0L, 0, false, false, false, false);
    }

    private static void applyDamageToTarget(L1Character caster, L1Character target, int damage, int drainMana,
            long sounds, int hitEvents, boolean showDamageMotion, boolean ordinarySpell, boolean magicStack,
            boolean spellHpDrain) {
        final boolean blocked = CSkillEffect_i_m_attack.blocksDamage(target);
        final int unblockedDamage = blocked ? 0 : damage;
        if (target instanceof L1NpcInstance npc && forcesOneDamage(caster, npc)) {
            // These encounter effects set damage to one after checking the target's normal protection.
            gotDamageBy(npc, caster, 1, 0L, 0, showDamageMotion, false);
        } else {
            if (drainMana > 0 && !blocked) {
                CSkillEffect_i_m_attack_mp.applyManaDrain(caster, target, drainMana);
            }
            if (target instanceof L1PcInstance pc) {
                gotDamageBy(pc, caster, unblockedDamage, blocked ? 0L : sounds, hitEvents,
                        showDamageMotion, ordinarySpell, magicStack, spellHpDrain && !blocked);
            } else if (target instanceof L1NpcInstance npc) {
                gotDamageBy(npc, caster, unblockedDamage, sounds, hitEvents, showDamageMotion,
                        spellHpDrain && !blocked);
            }
        }
        displayMagicAttack(caster, target, damage);
    }

    private static boolean forcesOneDamage(L1Character caster, L1NpcInstance target) {
        return switch (target.getNpcTemplate().get_gfxid()) {
            case 7684 -> caster instanceof L1PcInstance && caster.hasSkillEffect(PAP_FIVEPEARLBUFF);
            case 7805 -> caster instanceof L1PcInstance && caster.hasSkillEffect(PAP_MAGICALPEARLBUFF);
            case 7720 -> true;
            default -> false;
        };
    }

    private static void gotDamageBy(L1PcInstance target, L1Character caster, int damage, long sounds,
            int hitEvents, boolean showDamageMotion, boolean ordinarySpell, boolean magicStack,
            boolean spellHpDrain) {
        if (caster instanceof L1PcInstance player && hitEvents != 0 && damage > 0) {
            final int motion = showDamageMotion ? CWeaponProcHit.SHOW_DAMAGE_MOTION : 0;
            target.getCreatureController().OnWeaponProcHit(player, null, 0, damage, sounds,
                    L1PcInstance.focusWaveLifeOf(target), 0, hitEvents | motion
                            | (spellHpDrain ? CWeaponProcHit.SPELL_HP_DRAIN : 0));
        } else if (spellHpDrain && damage > 0) {
            if (ordinarySpell && !magicStack) damage = target.applyTopRankerBlessingDefense(caster, damage);
            target.receiveSpellHpDrain(caster, damage, ordinarySpell, magicStack, showDamageMotion);
        } else if (ordinarySpell) {
            if (!magicStack) damage = target.applyTopRankerBlessingDefense(caster, damage);
            target.receiveItemTriggerHit(caster, damage, magicStack, sounds, showDamageMotion);
        } else if (showDamageMotion && damage > 0) {
            target.receiveDamageWithMotion(caster, damage, magicStack);
        } else {
            target.receiveDamage(caster, damage, magicStack);
        }
    }

    private static void gotDamageBy(L1NpcInstance target, L1Character caster, int damage, long sounds,
            int hitEvents, boolean showDamageMotion, boolean spellHpDrain) {
        if (caster instanceof L1PcInstance player && damage > 0
                && (hitEvents != 0 || sounds != 0L) && L1MonsterInstance.UsesStandardMonsterLifecycle(target)) {
            final L1MonsterInstance monster = (L1MonsterInstance) target;
            if (hitEvents != 0) {
                final int motion = showDamageMotion ? CWeaponProcHit.SHOW_DAMAGE_MOTION : 0;
                monster.receiveWeaponProcHit(player, null, 0, damage, sounds, hitEvents | motion
                        | (spellHpDrain ? CWeaponProcHit.SPELL_HP_DRAIN : 0));
            } else {
                monster.receiveItemTriggerHit(player, damage, sounds, showDamageMotion);
            }
        } else if (spellHpDrain && damage > 0) {
            target.receiveSpellHpDrain(caster, damage, showDamageMotion);
        } else if (showDamageMotion && damage > 0) {
            target.receiveDamageWithMotion(caster, damage);
        } else {
            target.receiveDamage(caster, damage);
        }
    }

    private static void displayMagicAttack(L1Character caster, L1Character target, int damage) {
        if (!Config.ALT_ATKMSG) return;
        if (caster instanceof L1PcInstance player && player.isGm()) {
            SC_SystemMessage.send(player, "\\fD[" + caster.getName() + "] ==> [" + target.getName()
                    + "][== " + damage + " MAG ==][HP " + target.getCurrentHp() + "]");
        }
        if (target instanceof L1PcInstance player && player.isGm()) {
            SC_SystemMessage.send(player, "\\fZ[" + target.getName() + "] <== [" + caster.getName()
                    + "][== " + damage + " MAG ==][HP " + target.getCurrentHp() + "]");
        }
    }
}
