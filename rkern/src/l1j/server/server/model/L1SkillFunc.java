package l1j.server.server.model;

import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import static l1j.server.server.model.character.skill.L1SkillId.*;


import l1j.server.Config;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack_mp;
import l1j.server.server.model.character.combat.attack.CEnchantedWeaponMagic;
import l1j.server.server.model.character.combat.attack.CWeaponProcHit;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.combat.CCreatureTrigger;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.ItemSkill.Doll.MagicDollCombatProcs;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Kind;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;
/** Per-target spell resolution shared by skill casts and NPC effects. */
public class L1SkillFunc {

    private final boolean ordinarySpell;
    private final CSkillDB definitions;
    private boolean applyMagicStack;
    private int itemCriticalSound;
    private int spellHitEvents;

    private final L1Character caster;
    private final L1Character target;
    private final L1PcInstance _pc;
    private final L1PcInstance _targetPc;
    private final L1NpcInstance _targetNpc;
    private int _leverage = 10;

    private boolean criticalDamage;

	public boolean isCriticalDamage() {
		return criticalDamage;
	}

	public void setLeverage(int i) {
		_leverage = i;
	}

    public L1SkillFunc(L1Character caster, L1Character target, boolean ordinarySpell, CSkillDB definitions) {
        this.caster = caster;
        this.target = target;
        this.ordinarySpell = ordinarySpell;
        this.definitions = definitions;
        _pc = caster instanceof L1PcInstance player ? player : null;
        _targetPc = target instanceof L1PcInstance player ? player : null;
        _targetNpc = target instanceof L1NpcInstance npc ? npc : null;
    }

    public boolean calcProbabilityMagic(int skillId) {
        return SpellProbabilityResolver.roll(definitions, caster, target, skillId, _leverage);
    }

    public boolean isMagicStackEligible(int skillId) {
        // Player Howl deals a fixed hit through SkillCalc.
        return ordinarySpell && _targetPc != null && skillId != MIND_BREAK && (skillId != HOWL || _pc == null);
    }

    public int calcMagicAttackDamage(int skillId) {
        criticalDamage = false;
        itemCriticalSound = 0;
        spellHitEvents = 0;
        applyMagicStack = isMagicStackEligible(skillId);

        final L1Skills skill = _pc != null ? definitions.getTemplate(skillId) : definitions.getNpcTemplate(skillId);
        if (skill == null || skill.getType() != L1Skills.TYPE_ATTACK
                || skillId == FIRE_WALL || skillId == LIFE_STREAM || skillId == FINAL_BURN) {
            return 0;
        }
        if (ordinarySpell && _pc != null && CEnchantedWeaponMagic.isTargetAdmitted(_pc, target)) {
            if (skill.getArea() == 0
                    && (_targetPc != null || L1MonsterInstance.UsesStandardMonsterLifecycle(_targetNpc))) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL;
            } else if (_targetPc != null && applyMagicStack && _pc.getCombatProcDoll() != null) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL_DOLL_ONLY;
            }
        }
        final int baseDamage = calcScriptedAttack(skill);
        int damage = CSkillEffect_i_m_attack.calcFinalDamage(caster, target, baseDamage, _leverage);

        if (_targetPc != null) {
            damage = applyRedKnightShield(damage, skillId);
            if (!applyMagicStack && damage > _targetPc.getCurrentHp()) {
                final int barrierMp = _targetPc.isElf() && _targetPc.hasSkillEffect(SOUL_BARRIER)
                        ? _targetPc.getCurrentMp() : 0;
                damage = Math.min(damage, _targetPc.getCurrentHp() + barrierMp);
            }
            if (damage > 0 && CCreatureSkillMod.CanGetDamageHP(_targetPc)
                    && CCreatureTrigger.TriggerSkillByMagicDamage(caster, _targetPc)) {
                return 0;
            }
        } else {
            damage = Math.min(damage, target.getCurrentHp());
        }
        if (_pc != null && damage > 0) {
            damage = applyEquippedSpellEffects(damage);
        }

        // The src22 spell resolver triggers doll procs on PC->PC magic hits.
        // Werewolf procs are physical-melee only, and cannot trigger from a spell.
        if (!ordinarySpell && _pc != null && _targetPc != null && damage > 0) {
            damage = MagicDollCombatProcs.applyOnHit(_pc, _targetPc, damage, false);
        }
		return damage;
	}

    private int applyRedKnightShield(int damage, int skillId) {
        if (skillId != ENERGY_BOLT && skillId != CALL_LIGHTNING && skillId != DISINTEGRATE) return damage;
        for (L1ItemInstance armor : _targetPc.getEquipment().getArmors()) {
            if (armor.getItemId() == 20230) {
                final int enchant = armor.getEnchantLevel();
                final int chance = enchant < 6 ? 1 : Math.min(5, enchant - 5);
                return GameRandom.nextInt(100) < chance ? (int) (damage * 0.8D) : damage;
            }
        }
        return damage;
    }

    private int applyEquippedSpellEffects(int damage) {
        final int roll = GameRandom.nextInt(100) + 1;
        final L1ItemInstance castWeapon = _pc.getWeaponSwap();
        if (castWeapon != null && roll <= 8) {
            final int sound = switch (castWeapon.getAttrEnchantLevel()) {
                case 5 -> 416;
                case 10 -> 418;
                case 15 -> 414;
                case 20 -> 412;
                default -> 0;
            };
            if (sound != 0) {
                SC_SkillSound.send(_pc, target.getId(), sound);
                damage += 15;
            }
        }
        if (_pc.getLevel() != 99 && _pc.getAccount().getTree_select() == 562
                && GameRandom.nextInt(100) < 2) {
            damage += 15;
            SC_SkillSound.send(_pc, _pc.getId(), 562);
            SC_SkillSound.broadcast(_pc, _pc.getId(), 562);
        }
        return damage;
    }

    private int calcScriptedAttack(L1Skills skill) {
        final int skillId = skill.getSkillId();
        final boolean singleTarget = skill.getArea() == 0;
        final int rolled = CSkillEffect_i_m_attack.rollBase(skill);
        if (singleTarget && _pc == null) {
            criticalDamage = GameRandom.isWinning(100, 15);
        } else if (singleTarget && spellHitEvents == CWeaponProcHit.DIRECT_SPELL) {
            itemCriticalSound = CItemTriggerSkills.criticalSound(_pc, Kind.MAGIC_CRITICAL);
            criticalDamage = itemCriticalSound != 0
                    || GameRandom.isWinning(100, CSkillEffect_i_m_attack.characterMagicCriticalChance(_pc));
        }
        final boolean disintegrate = skillId == DISINTEGRATE;
        final int lawful = disintegrate ? caster.getLawful() : 0;
        final int lawfulBonus = lawful > 0 ? lawful / Config.DISINT_LAWFUL_WEIGHT : 0;
        return CSkillEffect_i_m_attack.calculate(definitions.magicBalance(), caster, target,
                rolled, skill.getAttr(), target.GetMDefendBySkill(), 100, criticalDamage, lawfulBonus, disintegrate);
    }

    public void applyDamageToTarget(int damage, int drainMana, boolean showDamageMotion,
            boolean appliesCalculatedAttack) {
        final boolean useAttackEffects = appliesCalculatedAttack && damage > 0;
        final int hitEvents = useAttackEffects ? spellHitEvents : 0;
        final long sounds = useAttackEffects ? CItemTriggerSkills.packAttackSounds(itemCriticalSound, 0) : 0L;
        itemCriticalSound = 0;
        spellHitEvents = 0;

        applyDamageToTarget(caster, target, damage, drainMana, sounds, hitEvents, showDamageMotion,
                ordinarySpell, applyMagicStack);
    }

    /** Applies direct scripted damage without a spell roll or attacker proc. */
    public static void applyDamageToTarget(L1Character caster, L1Character target, int damage) {
        applyDamageToTarget(caster, target, damage, 0, 0L, 0, false, false, false);
    }

    private static void applyDamageToTarget(L1Character caster, L1Character target, int damage, int drainMana,
            long sounds, int hitEvents, boolean showDamageMotion, boolean ordinarySpell, boolean magicStack) {
        final boolean blocked = CSkillEffect_i_m_attack.blocksDamage(target);
        final int unblockedDamage = blocked ? 0 : damage;
        if (target instanceof L1NpcInstance npc && forcesOneDamage(caster, npc)) {
            // These encounter effects set damage to one after checking the target's normal protection.
            gotDamageBy(npc, caster, 1, 0L, 0, showDamageMotion);
        } else {
            if (drainMana > 0 && !blocked) {
                CSkillEffect_i_m_attack_mp.applyManaDrain(caster, target, drainMana);
            }
            if (target instanceof L1PcInstance pc) {
                gotDamageBy(pc, caster, unblockedDamage, blocked ? 0L : sounds, hitEvents,
                        showDamageMotion, ordinarySpell, magicStack);
            } else if (target instanceof L1NpcInstance npc) {
                gotDamageBy(npc, caster, unblockedDamage, sounds, hitEvents, showDamageMotion);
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
            int hitEvents, boolean showDamageMotion, boolean ordinarySpell, boolean magicStack) {
        if (caster instanceof L1PcInstance player && hitEvents != 0 && damage > 0) {
            final int motion = showDamageMotion ? CWeaponProcHit.SHOW_DAMAGE_MOTION : 0;
            target.getCreatureController().OnWeaponProcHit(player, null, 0, damage, sounds,
                    L1PcInstance.focusWaveLifeOf(target), 0, hitEvents | motion);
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
            int hitEvents, boolean showDamageMotion) {
        if (caster instanceof L1PcInstance player && damage > 0
                && (hitEvents != 0 || sounds != 0L) && L1MonsterInstance.UsesStandardMonsterLifecycle(target)) {
            final L1MonsterInstance monster = (L1MonsterInstance) target;
            if (hitEvents != 0) {
                final int motion = showDamageMotion ? CWeaponProcHit.SHOW_DAMAGE_MOTION : 0;
                monster.receiveWeaponProcHit(player, null, 0, damage, sounds, hitEvents | motion);
            } else {
                monster.receiveItemTriggerHit(player, damage, sounds, showDamageMotion);
            }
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
