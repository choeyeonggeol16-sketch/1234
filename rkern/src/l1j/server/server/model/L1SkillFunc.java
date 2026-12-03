package l1j.server.server.model;

import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import static l1j.server.server.model.character.skill.L1SkillId.*;


import l1j.server.Config;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack;
import l1j.server.server.model.character.combat.attack.CEnchantedWeaponMagic;
import l1j.server.server.model.character.combat.attack.CWeaponProcHit;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.character.combat.CCreatureTrigger;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.ItemSkill.Doll.MagicDollCombatProcs;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Kind;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;
/** Per-target spell resolution shared by skill casts and NPC effects. */
public class L1SkillFunc {

    private final boolean ordinarySpell;
    private final CSkillDB definitions;
    private boolean applyMagicStack;
    private int itemCriticalSound;
    private int itemCriticalDamage;
    private int spellHitEvents;

	private int _calcType;

	private final int PC_PC = 1;

	private final int PC_NPC = 2;

	private final int NPC_PC = 3;

	private final int NPC_NPC = 4;

	private L1PcInstance _pc = null;

	private L1PcInstance _targetPc = null;

	private L1NpcInstance _npc = null;

	private L1NpcInstance _targetNpc = null;
	
	private int _leverage = 10;
	
    private boolean criticalDamage;

	public boolean isCriticalDamage() {
		return criticalDamage;
	}

	public void setLeverage(int i) {
		_leverage = i;
	}

	private int getLeverage() {
		return _leverage;
	}

	private double _simsimLeverage = 1;

	public void setSimSimLeverge(double i) {
		_simsimLeverage = i;
	}

	private double getSimSimLeverage() {
		return _simsimLeverage;
	}
	
    /** Legacy/direct/weapon effects retain their existing damage rules. */
    public L1SkillFunc(L1Character attacker, L1Character target) {
        this(attacker, target, false);
    }

    public L1SkillFunc(L1Character attacker, L1Character target, boolean ordinarySpell) {
        this(attacker, target, ordinarySpell, CSkillDB.getInstance());
    }

    public L1SkillFunc(L1Character attacker, L1Character target, boolean ordinarySpell, CSkillDB definitions) {
        this.ordinarySpell = ordinarySpell;
        this.definitions = definitions;
		if (attacker instanceof L1PcInstance) {
			if (target instanceof L1PcInstance) {
				_calcType = PC_PC;
				_pc = (L1PcInstance) attacker;
				_targetPc = (L1PcInstance) target;
			} else {
				_calcType = PC_NPC; 
				_pc = (L1PcInstance) attacker;
				_targetNpc = (L1NpcInstance) target;
			}
		} else {
			if (target instanceof L1PcInstance) {
				_calcType = NPC_PC;
				_npc = (L1NpcInstance) attacker;
				_targetPc = (L1PcInstance) target;
			} else {
				_calcType = NPC_NPC;
				_npc = (L1NpcInstance) attacker;
				_targetNpc = (L1NpcInstance) target;
			}
		}
	}

	private int getSpellPower() {
		int spellPower = 0;
		if (_calcType == PC_PC || _calcType == PC_NPC) {
			spellPower = _pc.GetStatSp();
		} else if (_calcType == NPC_PC || _calcType == NPC_NPC) {
			spellPower = _npc.GetStatSp();
		}
		return spellPower;
	}

	private int getLawful() {
		int lawful = 0;
		if (_calcType == PC_PC || _calcType == PC_NPC) {
			lawful = _pc.getLawful();
		} else if (_calcType == NPC_PC || _calcType == NPC_NPC) {
			lawful = _npc.getLawful();
		}
		return lawful;
	}

	private int getTargetMr() {
		int mr = 0;
		if (_calcType == PC_PC || _calcType == NPC_PC) {
			mr = _targetPc.GetMDefendBySkill();
		} else {
			mr = _targetNpc.GetMDefendBySkill();
		}
		return mr;
	}

    public boolean calcProbabilityMagic(int skillId) {
        final L1Character caster = _pc != null ? _pc : _npc;
        final L1Character target = _targetPc != null ? _targetPc : _targetNpc;
        return SpellProbabilityResolver.roll(definitions, caster, target, skillId, _leverage);
    }

    public boolean isMagicStackEligible(int skillId) {
        // Player Howl deals a fixed hit through SkillCalc.
        return ordinarySpell && skillId != MIND_BREAK && (skillId != HOWL || _pc == null)
                && (_calcType == PC_PC || _calcType == NPC_PC);
    }

	public int calcMagicDamage(int skillId) {
        criticalDamage = false;
        itemCriticalSound = 0;
        itemCriticalDamage = 0;
        applyMagicStack = isMagicStackEligible(skillId);
        final L1Skills skill = _npc != null ? definitions.getNpcTemplate(skillId) : definitions.getTemplate(skillId);
        final boolean scriptedAttack = ordinarySpell && skill.getType() == L1Skills.TYPE_ATTACK
                && skillId != CONFUSION && skillId != MIND_BREAK && skillId != MAGMA_BREATH
                && skillId != FIRE_WALL && skillId != FINAL_BURN && skillId != HOWL;
        spellHitEvents = 0;
        if (ordinarySpell && _pc != null
                && CEnchantedWeaponMagic.isTargetAdmitted(_pc, _targetPc != null ? _targetPc : _targetNpc)) {
            if (scriptedAttack && skill.getArea() == 0
                    && (_targetPc != null || L1MonsterInstance.UsesStandardMonsterLifecycle(_targetNpc))) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL;
            } else if (_targetPc != null && applyMagicStack && _pc.getCombatProcDoll() != null) {
                spellHitEvents = CWeaponProcHit.DIRECT_SPELL_DOLL_ONLY;
            }
        }
        final L1Character caster = _pc != null ? _pc : _npc;
        final L1Character target = _targetPc != null ? _targetPc : _targetNpc;
        final int baseDamage = scriptedAttack
                ? calcScriptedAttack(skill, caster, target) : calcSpecialAttack(skill);
        int damage = _targetPc != null
                ? applyPcMagicDefense(baseDamage) : applyNpcMagicDefense(baseDamage);

		if (!scriptedAttack && skillId != CONFUSION && skillId != MIND_BREAK && skillId != MAGMA_BREATH) {
			damage = calcMrDefense(damage);
		}

		if (_calcType == PC_PC || _calcType == NPC_PC) {

			if (skillId == ENERGY_BOLT || skillId == CALL_LIGHTNING || skillId == DISINTEGRATE) {

				for (L1ItemInstance armor : _targetPc.getEquipment().getArmors()) {
					// 붉은 기사의 방패
					if (armor.getItemId() == 20230) {
						int probability = 1;

						if (armor.getEnchantLevel() >= 10) {
							probability = 5;
						} else if (armor.getEnchantLevel() < 6) {
							probability = 1;
						} else {
							probability = armor.getEnchantLevel() - 5;
						}

						if (GameRandom.nextInt(100) < probability) {
							damage *= 0.8D;
						}

						break;
					}
				}
			}
			if (!applyMagicStack && damage > _targetPc.getCurrentHp()) {
				if (_targetPc.isElf() && _targetPc.hasSkillEffect(L1SkillId.SOUL_BARRIER)) {
					if (damage > _targetPc.getCurrentHp() + _targetPc.getCurrentMp()) {
						damage = _targetPc.getCurrentHp() + _targetPc.getCurrentMp();
					}
				} else {
					damage = _targetPc.getCurrentHp();
				}
			}
            // src22 Titan/MortalBody reaction order: Titan Magic cancels the
            // incoming magic hit; Mortal Body reflects but does not cancel it.
            if (damage > 0 && CCreatureSkillMod.CanGetDamageHP(_targetPc)) {
                final L1Character attacker = _pc != null ? _pc : _npc;
                if (CCreatureTrigger.TriggerSkillByMagicDamage(attacker, _targetPc)) {
                    return 0;
                }
            }

		} else {
			if (damage > _targetNpc.getCurrentHp()) {
				damage = _targetNpc.getCurrentHp();
			}
			
		}
		
		
		
		


		//린엠 neige
			
		
        if (_pc != null && (!scriptedAttack || damage > 0)) {
            damage = applyEquippedSpellEffects(damage, target, scriptedAttack);
        }

        // The src22 spell resolver triggers doll procs on PC->PC magic hits.
        // Werewolf procs are physical-melee only, and cannot trigger from a spell.
        if (!ordinarySpell && _calcType == PC_PC && damage > 0) {
            damage = MagicDollCombatProcs.applyOnHit(_pc, _targetPc, damage, false);
        }
		itemCriticalDamage = damage;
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
        final L1Character target = _targetPc != null ? _targetPc : _targetNpc;
        if ((_targetPc != null && target.hasSkillEffect(ABSOLUTE_BARRIER))
                || target.hasSkillEffect(ICE_LANCE) || target.hasSkillEffect(EARTH_BIND)
                || target.hasSkillEffect(MOB_BASILL) || target.hasSkillEffect(MOB_COCA)) {
            return 0;
        }
        final L1Skills skill = definitions.getTemplate(FIRE_WALL);
        return Math.max(0, calcAttrDefence(skill.getDamageValue(), L1Skills.ATTR_FIRE));
    }

	/** NPC -> PC (PC->PC) 마법 대미지 산출 **/
	private int applyPcMagicDefense(int dmg) {
			dmg = Math.clamp((long) dmg * getLeverage() / 10, Integer.MIN_VALUE, Integer.MAX_VALUE);

			if (_calcType == PC_PC){
				if (_targetPc.getPVPMagicDamageReduction() > 0){
				    dmg -=   _targetPc.getPVPMagicDamageReduction() * 0.01 * dmg;
				}
			}

		if (_targetPc.hasSkillEffect(REDUCTION_ARMOR)) {
			int targetPcLvl = _targetPc.getLevel();
			if (targetPcLvl < 50) {
				targetPcLvl = 50;
			}
			dmg -= (targetPcLvl - 50) / 5 + 1;
		}

		if (_targetPc.hasSkillEffect(MAJESTY)) {
			int targetPcLvl = _targetPc.getLevel();
			if (targetPcLvl < 50) {
				targetPcLvl = 50;
			}
			int r = (targetPcLvl - 50) / 5 + 1;

			dmg -= r;
		}
		/*수호성 아툰 추가하기
		if(_targetPc.getAccount().getTree_cri() == 1){

		}
		*/
		/*
		/**수호성 아툰**/

		if(_targetPc.getAccount().getTree_select4() != 0){
			int a = _targetPc.getAccount().getTree_select4();
			int r = GameRandom.nextInt(100) + 1;
			if(r <= 2){
				switch(a){
				case 20796:
					dmg -= dmg/20;
					break;
				case 19052:
					dmg -= dmg/10;
					break;
				case 19055:
					dmg -= dmg/5;
					break;
				}
				SC_SkillSound.send(_targetPc, _targetPc.getId(), a);
				SC_SkillSound.broadcast(_targetPc, _targetPc.getId(), a);
			}
		}

		if (_pc != null) dmg = applyEquippedMagicDamage(dmg);

		if (_calcType == NPC_PC) {
			boolean isNowWar = false;
			int castleId = L1CastleLocation.getCastleIdByArea(_targetPc);
			if (castleId > 0) {
				isNowWar = CCastleSiegeManager.getInstance().isNowWar(castleId);
			}
			if (!isNowWar) {
				if (_npc instanceof L1SummonInstance) {
					L1SummonInstance summon = (L1SummonInstance) _npc;
					if (summon.isExsistMaster()) {
						dmg /= 8;
					}
				}
			}
		}
		/** 마법사 일경우 대미지외부화 적용 */
		if (_calcType == PC_PC) {
			if (_pc.getType() == 3) {
				dmg *= Config.마법사마법대미지;
			}
		}

		if (dmg > 0 && _targetPc.hasSkillEffect(IMMUNE_TO_HARM))
			dmg -= (dmg * _targetPc.getImmuneReduction());

		if (_calcType == PC_PC) {
		if (_pc.hasSkillEffect(L1SkillId.잠재력이뮨무시)) {
			if (_targetPc.hasSkillEffect(L1SkillId.IMMUNE_TO_HARM)){
				dmg += (_targetPc.getImmuneReduction() * Config.잠재력이뮨 * dmg);

			}
		}
		}

		/*** 신규레벨보호 ***/

		if (_calcType == PC_PC) {
		if (_targetPc.hasSkillEffect(L1SkillId.잠재력pvp마법감소1)) {
			dmg -= dmg * 0.1;
			}
			if (_targetPc.hasSkillEffect(L1SkillId.잠재력pvp마법감소2)) {
				dmg -= dmg * 0.02;
				}
			if (_targetPc.hasSkillEffect(L1SkillId.잠재력pvp마법감소3)) {
				dmg -= dmg * 0.05;
				}

		}

		if (_calcType == PC_PC || _calcType == NPC_PC) {
			if (_targetPc.hasSkillEffect(L1SkillId.아머데스티니) && _targetPc.hasSkillEffect(L1SkillId.SHADOW_ARMOR)) {
				if (_targetPc.getLevel() == 85 || _targetPc.getLevel() == 86) {
					dmg -= dmg * 0.05;
				} else if (_targetPc.getLevel() == 87 || _targetPc.getLevel() == 88) {
					dmg -= dmg * 0.06;
				}else if (_targetPc.getLevel() == 89 || _targetPc.getLevel() == 90) {
					dmg -= dmg * 0.07;
				}else if (_targetPc.getLevel() == 91 || _targetPc.getLevel() == 92) {
					dmg -= dmg * 0.08;
				}else if (_targetPc.getLevel() == 93 || _targetPc.getLevel() == 94) {
					dmg -= dmg * 0.09;
				}else if (_targetPc.getLevel() >= 95) {
					dmg -= dmg * 0.1;
				}
			}
		}

		/** 특정지역 PK금지 **/
		if (_calcType == PC_PC) {

			if(_pc.getClanid() != 0){
				if(_pc.getClan().getEmblemId() == 0){
					_pc.sendPackets("\\fY혈맹에 마크가 없으면 대인 공격이 불가합니다.");
					_targetPc.sendPackets("\\fY[공격 무효:"+_pc.getName()+"][원인 : 혈맹 마크 부재]");
					dmg = 0;
				}
			}
			if (_pc.getMapId() == 612) {
				_pc.sendPackets("\\fY현재 사냥터에서는 PK가 불가능 합니다.");
				_targetPc.sendPackets("\\fY현재 사냥터에서는 PK가 불가능 합니다.");
				dmg = 0;
			}
			if (_pc.getMapId() == 63) {
				_pc.sendPackets("\\fY현재 사냥터에서는 PK가 불가능 합니다.");
				_targetPc.sendPackets("\\fY현재 사냥터에서는 PK가 불가능 합니다.");
				dmg = 0;
			}
		}

		double total_reduction = 0;

		total_reduction += _targetPc.getDamageReductionByArmor();
		total_reduction += _targetPc.getDamageReduction(); // 방어구에 의한 대미지 감소
		total_reduction *= Config.MAGIC_REDUCTION_RATION;
		dmg = (int) Math.max(dmg - total_reduction, 0);
		if (dmg < 0) {
			dmg = 0;
		}

		return dmg;
	}

	/** 플레이어-> NPC에게 마법 대미지 산출 **/
	private int applyNpcMagicDefense(int dmg) {
		dmg = Math.clamp((long) dmg * getLeverage() / Config.pcnpcmagicdmg, Integer.MIN_VALUE, Integer.MAX_VALUE);
		if (_calcType == PC_NPC) dmg *= getSimSimLeverage();
		if (_calcType == PC_NPC) {
			boolean isNowWar = false;
			int castleId = L1CastleLocation.getCastleIdByArea(_targetNpc);
			if (castleId > 0) {
				isNowWar = CCastleSiegeManager.getInstance().isNowWar(castleId);
			}
			if (!isNowWar) {
				if (_targetNpc instanceof L1SummonInstance) {
					L1SummonInstance summon = (L1SummonInstance) _targetNpc;
					if (summon.isExsistMaster()) {
						dmg /= 8;
					}
				}
			}
		}

		if (_pc != null) dmg = applyEquippedMagicDamage(dmg);

		if (_calcType == PC_NPC && _targetNpc != null) {
			int npcId = _targetNpc.getNpcTemplate().get_npcId();
			if (npcId >= 45912 && npcId <= 45915 && !_pc.hasSkillEffect(STATUS_HOLY_WATER)) {
				dmg = 0;
			}
			if (npcId == 45916 && !_pc.hasSkillEffect(STATUS_HOLY_MITHRIL_POWDER)) {
				dmg = 0;
			}
			if (npcId == 45941 && !_pc.hasSkillEffect(STATUS_HOLY_WATER_OF_EVA)) {
				dmg = 0;
			}
		/*	if (npcId == 45625 && !_pc.hasSkillEffect(STATUS_CURSE_YAHEE)) {
				dmg = 0;
			}
			if (npcId == 45674 && !_pc.hasSkillEffect(STATUS_CURSE_YAHEE)) {
				dmg = 0;
			}
			if (npcId == 45685 && !_pc.hasSkillEffect(STATUS_CURSE_YAHEE)) {
				dmg = 0;
			}*/
			if (npcId >= 46068 && npcId <= 46091 && _pc.getCurrentSpriteId() == 6035) {
				dmg = 0;
			}
			if (npcId >= 46092 && npcId <= 46106 && _pc.getCurrentSpriteId() == 6034) {
				dmg = 0;
			}
			if (_targetNpc.getNpcTemplate().get_gfxid() == 7684 && !_pc.hasSkillEffect(PAP_FIVEPEARLBUFF)) {
				dmg = 0;
			}
			if (_targetNpc.getNpcTemplate().get_gfxid() == 7805 && !_pc.hasSkillEffect(PAP_MAGICALPEARLBUFF)) {
				dmg = 0;
			}
			if ((_targetNpc.getNpcTemplate().get_gfxid() == 7864 || _targetNpc.getNpcTemplate().get_gfxid() == 7869
					|| _targetNpc.getNpcTemplate().get_gfxid() == 7870)) {
				dmg *= 1.5;
			} // 파푸리온 혈흔1.5뎀

		}
		return dmg;
	}

    private int applyEquippedMagicDamage(int damage) {
        final var oath = _pc.getInventory().GetFirstEquippedItemByClassID(123666);
        final var staff = _pc.getInventory().GetFirstEquippedItemByClassID(134);
        if (oath != null) {
            damage += damage * (0.1 + Math.max(0, oath.getEnchantLevel()) * 0.01);
        }
        if (staff != null) {
            damage += damage * (staff.getEnchantLevel() * 0.01);
        }
        return damage;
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
        final int lawfulBonus = disintegrate && getLawful() > 0
                ? getLawful() / Config.DISINT_LAWFUL_WEIGHT : 0;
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

		dice += getSpellPower() / 2;

		for (int i = 0; i < diceCount; i++) {
			int plus_dmg = (GameRandom.nextInt(dice) + 1);
			magicDamage += plus_dmg;
		}

		magicDamage += value * (1 + getSpellPower() / 10);

		/** 치명타 발생 부분 */
		double criticalCoefficient = 1.4;
		int rnd = GameRandom.nextInt(100) + 1;

		if (_calcType == PC_PC || _calcType == PC_NPC) {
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
			int lawful = getLawful();
			if (lawful > 0) {
				// magicDamage += (magicDamage * (lawful * 0.000001));
				magicDamage += (lawful / Config.DISINT_LAWFUL_WEIGHT);
			} else if (lawful < 0) {
				magicDamage += (lawful / Config.DISINT_CHAOTIC_WEIGHT);
			}

		}

		if (getTargetMr() < 101) {
			PowerMr = getTargetMr() / (double) 170; // 마방170되면 10당 (기본대미지*마법상수)의
													// 5% 대미지 줄어들게 설정 총50%
		} else {
			PowerMr = 0.5 + (getTargetMr() - 100) / (double) 400; // 마방100초과분에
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

		if (_calcType == PC_PC || _calcType == PC_NPC) {
			magicDamage += _pc.getBaseMagicDmg(); // 베이스 스탯 마법 대미지 보너스 추가
		}
		if (_calcType == PC_PC || _calcType == PC_NPC) {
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

	public int calcMrDefense(int dmg) {
		final L1Character attacker = (_calcType == PC_PC || _calcType == PC_NPC) ? _pc : _npc;
		final L1Character defender = (_calcType == PC_PC || _calcType == NPC_PC) ? _targetPc : _targetNpc;
		final int PInt = attacker.GetStatSp() * 2;
		final int mrs = (int) (defender.GetMDefendBySkill() * 1.7D - 20);
		final int attackPcLvSp = attacker.getLevel();
		final int targetPcLvMr = defender.getLevel();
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

	public void commit(int damage, int drainMana) {
        commit(damage, drainMana, false);
    }

    public void commit(int damage, int drainMana, boolean showDamageMotion) {
		// Several skill handlers replace the rolled damage, so use its proc only with the same result.
        final boolean sameHit = damage > 0 && damage == itemCriticalDamage;
        final int hitEvents = sameHit ? spellHitEvents : 0;
		final long itemSounds = sameHit ? CItemTriggerSkills.packAttackSounds(itemCriticalSound, 0) : 0L;
		itemCriticalSound = 0;
		itemCriticalDamage = 0;
        spellHitEvents = 0;
		if (_calcType == PC_PC || _calcType == NPC_PC) {
			commitPc(damage, drainMana, itemSounds, hitEvents, showDamageMotion);
		} else if (_calcType == PC_NPC || _calcType == NPC_NPC) {
			commitNpc(damage, drainMana, itemSounds, hitEvents, showDamageMotion);
		}

		if (!Config.ALT_ATKMSG) {
			return;
		}
		if (_targetPc == null && _targetNpc == null)
			return;
		if (_pc != null && _pc.isGm()) {
			SC_SystemMessage.send(_pc, "\\fD["
					+ _pc.getName()
					+ "] ==> ["
					+ (_targetPc == null ? _targetNpc.getName() : _targetPc
							.getName())
					+ "][== "
					+ damage
					+ " MAG ==][HP "
					+ (_targetPc == null ? _targetNpc.getCurrentHp()
							: _targetPc.getCurrentHp()) + "]");
		}
		if (_targetPc != null && _targetPc.isGm()) {
			SC_SystemMessage.send(_targetPc, "\\fZ["
							+ _targetPc.getName() + "] <== ["
							+ (_pc == null ? _npc.getName() : _pc.getName())
							+ "][== " + damage + " MAG ==][HP "
							+ _targetPc.getCurrentHp() + "]");
		}
		/*if (Config.ALT_ATKMSG) {
			if ((_calcType == PC_PC || _calcType == PC_NPC) && !_pc.isGm()) {
				return;
			}
			if ((_calcType == PC_PC || _calcType == NPC_PC) && !_targetPc.isGm()) {
				return;
			}
		}*/
		
		//String msg0 = "";
		//String msg2 = "";
	//	String msg3 = "";
		//String msg4 = "";

		/*if (_calcType == PC_PC || _calcType == PC_NPC) {
			msg0 = _pc.getName();
		} else if (_calcType == NPC_PC) {
			msg0 = _npc.getName();
		}

		if (_calcType == NPC_PC || _calcType == PC_PC) {
			msg4 = _targetPc.getName();
			msg2 = "HP:" + _targetPc.getCurrentHp();
		} else if (_calcType == PC_NPC) {
			msg4 = _targetNpc.getName();
			msg2 = "HP:" + _targetNpc.getCurrentHp();
		}

		msg3 = "DMG:" + damage;

		if (_calcType == PC_PC || _calcType == PC_NPC) {
			SC_SystemMessage.send(_pc, "\\fR[" + msg0 + "->" + msg4 + "] " + msg3 + " / " + msg2);
		}
		if (_calcType == NPC_PC || _calcType == PC_PC) {
			SC_SystemMessage.send(_targetPc, "\\fY[" + msg0 + "->" + msg4 + "] " + msg3 + " / " + msg2);
		}
	}*/
	}
	private void commitPc(int damage, int drainMana, long itemSounds, int hitEvents, boolean showDamageMotion) {
		if (_targetPc.hasSkillEffect(ABSOLUTE_BARRIER)) {
			damage = 0;
			drainMana = 0;
		}
		if (_targetPc.hasSkillEffect(ICE_LANCE)) {
			damage = 0;
			drainMana = 0;
		}
		if (_targetPc.hasSkillEffect(EARTH_BIND)) {
			damage = 0;
			drainMana = 0;
		}
		if (_targetPc.hasSkillEffect(MOB_BASILL)) { // 바실얼리기대미지0
			damage = 0;
			drainMana = 0;
		}
		if (_targetPc.hasSkillEffect(MOB_COCA)) { // 코카얼리기대미지0
			damage = 0;
			drainMana = 0;
		}

		if (_calcType == PC_PC) {
			if (drainMana > 0 && _targetPc.getCurrentMp() > 0) {
				if (drainMana > _targetPc.getCurrentMp()) {
					drainMana = _targetPc.getCurrentMp();
				}
				int newMp = _pc.getCurrentMp() + drainMana;
				_pc.setCurrentMp(newMp);
			}
			_targetPc.receiveManaDamage(_pc, drainMana);
            if (hitEvents != 0 && damage > 0) {
                final int motion = showDamageMotion ? CWeaponProcHit.SHOW_DAMAGE_MOTION : 0;
                _targetPc.getCreatureController().OnWeaponProcHit(_pc, null, 0, damage, itemSounds,
                        L1PcInstance.focusWaveLifeOf(_targetPc), 0, hitEvents | motion);
            } else {
                commitPcDamage(_pc, damage, itemSounds, showDamageMotion);
            }
        } else if (_calcType == NPC_PC) {
            commitPcDamage(_npc, damage, 0L, showDamageMotion);
        }
	}
	
    private void commitPcDamage(L1Character attacker, int damage, long itemSounds, boolean showDamageMotion) {
        if (ordinarySpell) {
            if (!applyMagicStack) damage = _targetPc.applyTopRankerBlessingDefense(attacker, damage);
            _targetPc.receiveItemTriggerHit(attacker, damage, applyMagicStack, itemSounds, showDamageMotion);
        } else if (showDamageMotion && damage > 0) {
            _targetPc.receiveDamageWithMotion(attacker, damage, applyMagicStack);
        } else {
            _targetPc.receiveDamage(attacker, damage, applyMagicStack);
        }
    }

	private void commitNpc(int damage, int drainMana, long itemSounds, int hitEvents, boolean showDamageMotion) {
		if (_targetNpc.hasSkillEffect(ICE_LANCE)) {
			damage = 0;
			drainMana = 0;
		}
		if (_targetNpc.hasSkillEffect(EARTH_BIND)) {
			damage = 0;
			drainMana = 0;
		}
		if (_targetNpc.hasSkillEffect(MOB_BASILL)) { // 바실얼리기대미지0
			damage = 0;
			drainMana = 0;
		}
		if (_targetNpc.hasSkillEffect(MOB_COCA)) { // 코카얼리기대미지0
			damage = 0;
			drainMana = 0;
		}
		if (_targetNpc.getNpcTemplate().get_gfxid() == 7684 && _pc != null && _pc.hasSkillEffect(PAP_FIVEPEARLBUFF)) {
			damage = 1;
			drainMana = 0;
			itemSounds = 0L;
            hitEvents = 0;
		}
		if (_targetNpc.getNpcTemplate().get_gfxid() == 7805 && _pc != null && _pc.hasSkillEffect(PAP_MAGICALPEARLBUFF)) {
			damage = 1;
			drainMana = 0;
			itemSounds = 0L;
            hitEvents = 0;
		}
		if (_targetNpc.getNpcTemplate().get_gfxid() == 7720) {
			damage = 1;
			drainMana = 0;
			itemSounds = 0L;
            hitEvents = 0;
		}

		if (_calcType == PC_NPC) {
            if (_targetNpc instanceof L1MonsterInstance monster) {
                if (drainMana > 0) {
                    final int drainValue = monster.ReceiveManaDrain(_pc, drainMana);
                    _pc.setCurrentMp(_pc.getCurrentMp() + drainValue);
                }
            } else {
                if (drainMana > 0) {
                    int drainValue = _targetNpc.drainMana(drainMana);
                    _pc.setCurrentMp(_pc.getCurrentMp() + drainValue);
                }
                _targetNpc.ReceiveManaDamage(_pc, drainMana);
            }
            if (hitEvents != 0 && damage > 0 && L1MonsterInstance.UsesStandardMonsterLifecycle(_targetNpc)) {
                final int motion = showDamageMotion ? CWeaponProcHit.SHOW_DAMAGE_MOTION : 0;
                ((L1MonsterInstance) _targetNpc).receiveWeaponProcHit(_pc, null, 0, damage, itemSounds,
                        hitEvents | motion);
            } else if (damage > 0 && itemSounds != 0L && L1MonsterInstance.UsesStandardMonsterLifecycle(_targetNpc)) {
                ((L1MonsterInstance) _targetNpc).receiveItemTriggerHit(_pc, damage, itemSounds, showDamageMotion);
            } else {
                commitNpcDamage(_pc, damage, showDamageMotion);
            }
        } else if (_calcType == NPC_NPC) {
            commitNpcDamage(_npc, damage, showDamageMotion);
        }
	}


    private void commitNpcDamage(L1Character attacker, int damage, boolean showDamageMotion) {
        if (showDamageMotion && damage > 0) {
            _targetNpc.receiveDamageWithMotion(attacker, damage);
        } else {
            _targetNpc.receiveDamage(attacker, damage);
        }
    }
}
