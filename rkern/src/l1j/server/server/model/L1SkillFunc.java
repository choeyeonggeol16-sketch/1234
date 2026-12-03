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
import l1j.server.server.model.character.skill.L1SkillId;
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

    /** Legacy/direct/weapon effects retain their existing damage rules. */
    public L1SkillFunc(L1Character attacker, L1Character target) {
        this(attacker, target, false);
    }

    public L1SkillFunc(L1Character attacker, L1Character target, boolean ordinarySpell) {
        this(attacker, target, ordinarySpell, CSkillDB.getInstance());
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
        applyMagicStack = isMagicStackEligible(skillId);
        final L1Skills skill = _pc != null ? definitions.getTemplate(skillId) : definitions.getNpcTemplate(skillId);
        final boolean scriptedAttack = ordinarySpell && skill.getType() == L1Skills.TYPE_ATTACK
                && skillId != CONFUSION && skillId != MIND_BREAK && skillId != MAGMA_BREATH
                && skillId != FIRE_WALL && skillId != FINAL_BURN && skillId != HOWL;
        spellHitEvents = 0;
        if (ordinarySpell && _pc != null
                && CEnchantedWeaponMagic.isTargetAdmitted(_pc, target)) {
            if (scriptedAttack && skill.getArea() == 0
                    && (_targetPc != null || L1MonsterInstance.UsesStandardMonsterLifecycle(_targetNpc))) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL;
            } else if (_targetPc != null && applyMagicStack && _pc.getCombatProcDoll() != null) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL_DOLL_ONLY;
            }
        }
        final int baseDamage = scriptedAttack
                ? calcScriptedAttack(skill, caster, target) : calcSpecialAttack(skill);
        int damage = CSkillEffect_i_m_attack.calcFinalDamage(caster, target, baseDamage, _leverage);

		if (!scriptedAttack && skillId != CONFUSION && skillId != MIND_BREAK && skillId != MAGMA_BREATH) {
			damage = calcMrDefense(damage);
		}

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
        if (_pc != null && (!scriptedAttack || damage > 0)) {
            damage = applyEquippedSpellEffects(damage, target, scriptedAttack);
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

    private int applyEquippedSpellEffects(int damage, L1Character target, boolean scriptedAttack) {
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
        if (!scriptedAttack && itemCriticalSound == 0) {
            if (criticalDamage) {
                SC_SkillSound.send(_pc, target.getId(), 400);
            } else if (roll < 40) {
                SC_SkillSound.send(_pc, target.getId(), 402);
                damage += 10;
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

    public int calcFireWallDamage() {
        if (blocksDamage(target)) {
            return 0;
        }
        final L1Skills skill = definitions.getTemplate(FIRE_WALL);
        return Math.max(0, calcAttrDefence(skill.getDamageValue(), L1Skills.ATTR_FIRE));
    }

    private int targetElementResist(int attr) {
        return switch (attr) {
        case L1Skills.ATTR_EARTH -> _targetPc.GetEarthResist();
        case L1Skills.ATTR_FIRE -> _targetPc.GetFireResist();
        case L1Skills.ATTR_WATER -> _targetPc.GetWaterResist();
        case L1Skills.ATTR_WIND -> _targetPc.GetWindResist();
        default -> 0;
        };
    }

    private int calcScriptedAttack(L1Skills skill, L1Character caster, L1Character target) {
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

    private int calcSpecialAttack(L1Skills l1skills) {
        final int skillId = l1skills.getSkillId();
		int dice = l1skills.getDamageDice();
		int diceCount = l1skills.getDamageDiceCount();
		int value = l1skills.getDamageValue();
		int magicDamage = 0;
		double PowerMr = 0; // 마방

		dice += caster.GetStatSp() / 2;

		for (int i = 0; i < diceCount; i++) {
			int plus_dmg = (GameRandom.nextInt(dice) + 1);
			magicDamage += plus_dmg;
		}

		magicDamage += value * (1 + caster.GetStatSp() / 10);

		/** 치명타 발생 부분 */
		double criticalCoefficient = 1.4;
		int rnd = GameRandom.nextInt(100) + 1;

		if (_pc != null) {
			int propCritical = _pc.GetStatMCriticalProb();
			switch (skillId) {
			// 6레벨 이하 광역마법 제외한 공격마법
			case ENERGY_BOLT:
			case ICE_DAGGER:
			case WIND_CUTTER:
			case CHILL_TOUCH:
			case SMASH:
			case FIRE_ARROW:
			case STALAC:
			case VAMPIRIC_TOUCH:
			case CONE_OF_COLD:
			case CONE_OF_COLD_mob:
			case CALL_LIGHTNING:
			case DISINTEGRATE:
				propCritical = +10;
				break;
			}

			propCritical = CSkillEffect_i_m_attack.characterMagicCriticalBase(_pc, propCritical);
            if (criticalOccur(propCritical)) magicDamage *= 1.5;
		} else if (rnd <= 15) {
            magicDamage *= criticalCoefficient;
		}

		// 디스마법은 라우풀에 따라 데미지 상향처리.
		// : 카오틱수치가 높을수록 데미지 하향
		/** 디스 본섭화 **/
		if (skillId == DISINTEGRATE) {
			int lawful = caster.getLawful();
			if (lawful > 0) {
				// magicDamage += (magicDamage * (lawful * 0.000001));
				magicDamage += (lawful / Config.DISINT_LAWFUL_WEIGHT);
			} else if (lawful < 0) {
				magicDamage += (lawful / Config.DISINT_CHAOTIC_WEIGHT);
			}

		}

		if (target.GetMDefendBySkill() < 101) {
			PowerMr = target.GetMDefendBySkill() / (double) 170; // 마방170되면 10당 (기본대미지*마법상수)의
													// 5% 대미지 줄어들게 설정 총50%
		} else {
			PowerMr = 0.5 + (target.GetMDefendBySkill() - 100) / (double) 400; // 마방100초과분에
																	// 대해 10당
																	// (기본대미지*마법상수)의
																	// 1% 줄어들게
																	// 설정 100당
																	// 10%
		} // 마방 400되면 마법대미지 0

		/*if (skillId == FINAL_BURN) {
			PowerMr = 0;
		}*/
		magicDamage -= magicDamage * PowerMr; // 먼저 마방에 의한 대미지 감소부터 처리

		double attrDeffence = calcAttrResistance(l1skills.getAttr());

		// 속성방어 100당 45% 줄어듬.
		// 10당4.5%초과분에대해서
		// 10당 0.9% 줄어들게 설정
		magicDamage -= magicDamage * attrDeffence; // 마방에 의한 대미지 감소후 속성방어에 의한
		// 대미지 감소 처리

		if (_pc != null) {
			magicDamage += _pc.getBaseMagicDmg(); // 베이스 스탯 마법 대미지 보너스 추가
		}
		if (_pc != null) {
			int weaponAddDmg = 0;
			L1ItemInstance weapon = _pc.getWeapon();
			if (weapon != null) {
				weaponAddDmg = weapon.getItem().getMagicDmgModifier();
			}
			magicDamage += weaponAddDmg; // 무기에 의한 마법 대미지 추가
		}
		return magicDamage;
	}

	/**
	 * MR에 의한 마법 대미지 감소를 처리 한다 수정일자 : 2013.02.22 수정자 : 메르키스
	 * 
	 * @param dmg
	 * @return dmg
	 */

	private int calcMrDefense(int dmg) {
		final int PInt = caster.GetStatSp() * 2;
		final int mrs = (int) (target.GetMDefendBySkill() * 1.7D - 20);
		final int attackPcLvSp = caster.getLevel();
		final int targetPcLvMr = target.getLevel();
		int ran1 = 0;
		int mrset = 0;

		ran1 = GameRandom.nextInt(15) + 1;
		mrset = mrs - ran1;

		int PPPP = (int) (attackPcLvSp / 8D + 1);
		int TTTT = (int) (targetPcLvMr / 10D + 1);
		int fail = PInt + PPPP - TTTT;

		if ((mrset - fail) >= 151) {
			dmg *= 0.01D;
		} else if ((mrset - fail) >= 146 && (mrset - fail) <= 150) {
			dmg *= 0.03D;
		} else if ((mrset - fail) >= 141 && (mrset - fail) <= 145) {
			dmg *= 0.07D;
		} else if ((mrset - fail) >= 136 && (mrset - fail) <= 140) {
			dmg *= 0.10D;
		} else if ((mrset - fail) >= 131 && (mrset - fail) <= 135) {
			dmg *= 0.13D;
		} else if ((mrset - fail) >= 126 && (mrset - fail) <= 130) {
			dmg *= 0.17D;
		} else if ((mrset - fail) >= 121 && (mrset - fail) <= 125) {
			dmg *= 0.20D;
		} else if ((mrset - fail) >= 116 && (mrset - fail) <= 120) {
			dmg *= 0.23D;
		} else if ((mrset - fail) >= 111 && (mrset - fail) <= 115) {
			dmg *= 0.27D;
		} else if ((mrset - fail) >= 106 && (mrset - fail) <= 110) {
			dmg *= 0.30D;
		} else if ((mrset - fail) >= 101 && (mrset - fail) <= 105) {
			dmg *= 0.33D;
		} else if ((mrset - fail) >= 96 && (mrset - fail) <= 100) {
			dmg *= 0.37D;
		} else if ((mrset - fail) >= 91 && (mrset - fail) <= 95) {
			dmg *= 0.40D;
		} else if ((mrset - fail) >= 86 && (mrset - fail) <= 90) {
			dmg *= 0.43D;
		} else if ((mrset - fail) >= 81 && (mrset - fail) <= 85) {
			dmg *= 0.47D;
		} else if ((mrset - fail) >= 76 && (mrset - fail) <= 80) {
			dmg *= 0.50D;
		} else if ((mrset - fail) >= 71 && (mrset - fail) <= 75) {
			dmg *= 0.53D;
		} else if ((mrset - fail) >= 66 && (mrset - fail) <= 70) {
			dmg *= 0.57D;
		} else if ((mrset - fail) >= 60 && (mrset - fail) <= 65) {
			dmg *= 0.60D;
		} else if ((mrset - fail) >= 51 && (mrset - fail) <= 56) {
			dmg *= 0.63D;
		} else if ((mrset - fail) >= 46 && (mrset - fail) <= 50) {
			dmg *= 0.67D;
		} else if ((mrset - fail) >= 41 && (mrset - fail) <= 45) {
			dmg *= 0.70D;
		} else if ((mrset - fail) >= 36 && (mrset - fail) <= 40) {
			dmg *= 0.73D;
		} else if ((mrset - fail) >= 31 && (mrset - fail) <= 35) {
			dmg *= 0.77D;
		} else if ((mrset - fail) >= 26 && (mrset - fail) <= 30) {
			dmg *= 0.80D;
		} else if ((mrset - fail) >= 21 && (mrset - fail) <= 25) {
			dmg *= 0.85D;
		} else if ((mrset - fail) >= 16 && (mrset - fail) <= 20) {
			dmg *= 0.90D;
		} else if ((mrset - fail) >= 11 && (mrset - fail) <= 15) {
			dmg *= 0.95D;
		} else if ((mrset - fail) >= 6 && (mrset - fail) <= 10) {
			dmg *= 1.00D;
		} else {
			dmg *= 1.05D;
		}
		return dmg;
	}

	private boolean criticalOccur(int prop) {
		if (_pc != null) {
			prop += _pc.get_magic_critical_rate();
		}

		int num = GameRandom.nextInt(100) + 1;

		if (prop == 0) {
			return false;
		}
		if (num <= prop) {
			criticalDamage = true;
		}
		return criticalDamage;
	}

    private double calcAttrResistance(int attr) {
        // This is the legacy spell fallback, not physical enchant damage and
        // not the INT-amplified 2016 branch above. Keep its 45% curve, but do
        // not lose the fraction through integer /100 or scale past ER100.
        final int resist = _targetPc == null ? 0 : Math.min(100, targetElementResist(attr));
        final long hundredths = (45L * resist) / 100L;
        return hundredths / 100.0;
    }

    private int calcAttrDefence(int dmg, int attr) {
        if (dmg < 1) return dmg;
        // Firewall retains its own fixed-defense rule. Share channel lookup,
        // cap resistance only; do not turn it into weapon-percent arithmetic.
        final int resist = _targetPc == null ? 0 : Math.min(100, targetElementResist(attr));
        return Math.max(1, dmg - resist / 2);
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
        final boolean blocked = blocksDamage(target);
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

    private static boolean blocksDamage(L1Character target) {
        return (target instanceof L1PcInstance && target.hasSkillEffect(ABSOLUTE_BARRIER))
                || target.hasSkillEffect(ICE_LANCE) || target.hasSkillEffect(EARTH_BIND)
                || target.hasSkillEffect(MOB_BASILL) || target.hasSkillEffect(MOB_COCA);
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
