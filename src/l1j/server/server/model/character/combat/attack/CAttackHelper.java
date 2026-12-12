package l1j.server.server.model.character.combat.attack;

import l1j.server.server.shared.GameRandom;



import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.utils.CPCParamDB;

public final class CAttackHelper {

	private CAttackHelper() {}

	/** 앱솔 블레이드가 켜져있으면 앱솔 배리어 파괴 시도 */
	public static void tryBreakAbsoluteBarrier(final User attackerPc,
			final int weaponType,
			final User targetPc) {

		if (attackerPc == null || targetPc == null) return;

		if (!attackerPc.hasSkillEffect(CSkillId.ABSOLUTE_BLADE)) return;
		if (!targetPc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)) return;

		// 80렙부터 증가 (80->1 ... 87->8)
		final int lvlDelta = attackerPc.getLevel() - 79;
		if (lvlDelta <= 0) return;

		final boolean twoHand = isTwoHandSwordType(weaponType);

		int chance = twoHand ? (lvlDelta << 1) : lvlDelta;
        final AttackSkillChanceConfig.Settings rates = AttackSkillChanceConfig.get();
        chance = Math.min(chance, twoHand ? rates.absoluteBladeTwoHandCap() : rates.absoluteBladeOneHandCap());

		if (GameRandom.nextInt(1, 101) > chance) return;

		// 중복 호출/경합 방지용 재확인
		if (!targetPc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER)) return;

		targetPc.removeSkillEffect(CSkillId.ABSOLUTE_BARRIER);

		l1j.server.server.model.network.core.sc.packet.SC_SkillSound.send(targetPc, targetPc.getId(), 14539);
		l1j.server.server.model.network.core.sc.packet.SC_SkillSound.broadcastFast(targetPc, targetPc.getId(), 14539);
	}

	private static boolean isTwoHandSwordType(final int weaponType) {
		return weaponType == 50;
	}

	// 마안 3종 중 하나라도 있으면, 10% 확률로 회피 +10%p (hitChance -0.10)
	private static final double MAAN_EVADE_BONUS = 0.10;

	/** 마안(3종) 발동 시 회피 보너스(+%p). 없으면 0.0 */
	public static double rollMaanEvadeBonus(final User targetPc) {
		if (targetPc == null) return 0.0;
		if (!hasAnyMaan(targetPc)) return 0.0;
		return (GameRandom.nextInt(1, 101) <= AttackSkillChanceConfig.get().maanEvadeChance()) ? MAAN_EVADE_BONUS : 0.0;
	}

	private static boolean hasAnyMaan(final User pc) {
		return pc.hasSkillEffect(CSkillId.ANTA_MAAN)
				|| pc.hasSkillEffect(CSkillId.BIRTH_MAAN)
				|| pc.hasSkillEffect(CSkillId.SHAPE_MAAN);
	}

	public static int weaponRangeByType(final int type1) {
		if (type1 == 24) return 3;                 // 창 2칸
		if (type1 == 20 || type1 == 62) return 15; // 활/스팅 15칸
		return 2;                                  // 일반 근접 1칸
	}

	public static int weaponEnchantHitBonus(int enchant) {
		return enchant >> 1;
	}

	public static int CalcPcPHit(
			final User pc,
			final boolean isRanged,
			final int weaponAddHit,
			final int weaponEnchant,
			final int durabilityLoss
			) {
		if (pc == null) return 0;

		// 공통: 무기 명중 + 인챈/2
		final long wpnPart = (long) weaponAddHit + weaponEnchantHitBonus(weaponEnchant);

		// 중량(Weight%) 명중 패널티
		final int weightPct = pc.getInventory().getWeight100();
		final int weightPenalty = weightHitPenalty(weightPct);

		// 손상치(내구) 패널티
		final int lossPenalty = Math.max(0, durabilityLoss);

		int baseHit;
		int statHit;

		if (isRanged) {
			baseHit = pc.getBaseBowHitByLevelClass();
			statHit = CPCParamDB.rangedHit(pc.GetTotalStatDex(), pc.GetStatDex());
		} else {
			baseHit = pc.getBaseMeleeHitByLevelClass();
			statHit = CPCParamDB.meleeHit(pc.GetTotalStatStr(), pc.GetStatStr());
		}

		// 최종 H
		long H = (long) baseHit + statHit + pc.GetPHitBonus(isRanged) + wpnPart - weightPenalty - lossPenalty;

		if (H < 0) H = 0;
		if (H > 300) H = 300;

		return (int) H;
	}

	public static int calcNpcHitH(final CNPC npc, final boolean isRanged) {

		if (npc == null) return 0;

		final int baseHit = npc.getLevel();	   
		if (isRanged) {
			final int statHit = CPCParamDB.원거리명중(npc.GetTotalStatDex());
			final int miscHit = npc.getBowHitup();
			return baseHit + statHit + miscHit;
		} else {
			final int statHit = CPCParamDB.근거리명중(npc.GetTotalStatStr());
			final int miscHit = npc.getHitup();
			return baseHit + statHit + miscHit; 
		}
	}

	public static boolean shouldEvadeByMoebius(final CCreature target, final boolean ranged) {
		if (!ranged) return false;
		if (!(target instanceof User)) return false;
		return ((User) target).hasSkillEffect(CSkillId.MOEBIUS);
	}

	/** PC 무기 type1 기준 원거리 판정 */
	public static boolean isRangedByType1(final int type1) {
		return type1 == 20 || type1 == 62;
	}

	/** NPC template ranged 기준 원거리 판정(너 코드 기준: >5면 원거리 취급) */
	public static boolean isRangedNpc(final int npcRangedValue) {
		return npcRangedValue > 5;
	}

	public static int weightHitPenalty(final int weightPercent) {
		// 0~100 가정
		// 34~49 -> 1, 50~66 -> 3, 67~100 -> 5
		if (weightPercent >= 67) return 5;
		if (weightPercent >= 50) return 3;
		if (weightPercent >= 34) return 1;
		return 0;
	}

	public static boolean isAttackableNpcTarget(final CNPC targetNpc) {
		if (targetNpc == null) return false;

		if (targetNpc.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE)
			return false;

		if (targetNpc.getNpcTemplate().get_npcId() == 8500138)
			return false;

		return true;
	}

	public static boolean isSafeZoneAttackBlocked(User atk, CCreature target) {
		return AreaBasedRule.blocksAttackFromSafetyZone(atk, target);
	}

	public static boolean isSlayerDualAxe(User pc, CItem left, CItem right) {
		if (pc == null || left == null || right == null) return false;

		// 전사 + 슬레이어 패시브
		if (!pc.isWarrior()) return false;
		if (!pc.isPassive(PassiveID.SLAYER.toInt())) return false;

		if (left.getItem() == null || right.getItem() == null) return false;

		// type1==11, type==6 (한손도끼)
		return left.getItem().getType1() == 11
				&& right.getItem().getType1() == 11
				&& left.getItem().getType()  == 6
				&& right.getItem().getType() == 6;
	}


	public static int rollMaanPhysicalBonusDamage(final User pc,
			final boolean ranged,
			final int valaMaanSkillId,
			final int lifeMaanSkillId,
			final int chancePercent,
			final int bonusDamage) {
		if (pc == null) return 0;
		if (ranged) return 0;
		if (!pc.hasSkillEffect(valaMaanSkillId) && !pc.hasSkillEffect(lifeMaanSkillId)) {
			return 0;
		}

		int c = chancePercent;
		if (c <= 0) return 0;
		if (c > 100) c = 100;

		final int roll = GameRandom.nextInt(1, 101); // 1..100
		return (roll <= c) ? bonusDamage : 0;
	}

	public static int rollMaanPhysicalBonusDamage(final User pc,
			final boolean ranged,
			final int valaMaanSkillId,
			final int lifeMaanSkillId) {
		return rollMaanPhysicalBonusDamage(pc, ranged, valaMaanSkillId, lifeMaanSkillId,
                AttackSkillChanceConfig.get().maanDamageChance(), 2);
	}

	public static int consumeBurningSlashAddDamage(final User attacker, final boolean ranged) {
		if (attacker == null) return 0;
		if (ranged) return 0;
		if (!attacker.isDragonknight()) return 0;
		if (!attacker.hasSkillEffect(CSkillId.BURNING_SLASH)) return 0;

		attacker.removeSkillEffect(CSkillId.BURNING_SLASH);
		return 7;
	}

	/**
	 * 타겟 PC 기반 최종 배율(트루타겟/아바타/아머브레이크)
	 * @return 배율 적용된 dmg
	 */
	public static int applyTargetPcDamageMultipliers(final CCreature attacker,
			final User targetPc,
			final boolean ranged,
			int dmg) {
		if (attacker == null || targetPc == null) return dmg;
		if (dmg <= 0) return dmg;

        dmg = applyArmorBreak(attacker, targetPc, ranged, dmg);
        return applyTargetPcStatusMultipliers(targetPc, dmg);
    }

    /** The PC physical caller supplies the complete hit before fixed reduction. */
    public static int applyArmorBreak(CCreature attacker, User targetPc,
                                      boolean ranged, int damage) {
        if (attacker == null || targetPc == null || ranged || damage <= 0) return damage;
        final long source = targetPc.armorBreakSource();
        if (source == 0L) return damage;
        final boolean caster = attacker instanceof User
                && CWorld.getInstance().findObjectBySmartId(source) == attacker;
        final long scaled = (long) damage * (caster ? 158L : 120L) / 100L;
        return (int) Math.min(Integer.MAX_VALUE, scaled);
    }

    public static int applyTargetPcStatusMultipliers(User targetPc, int dmg) {
        if (targetPc == null || dmg <= 0) return dmg;

		// 트루타겟: tt가 %라고 가정 (예: 10이면 10%)
		final int tt = targetPc.getTrueTarget();
		if (tt > 0) {
			dmg = (int) (dmg * (1.0 + (tt / 100.0)));
		}

		// 일루션/큐브 아바타: 맞는대미지 5% 증가
		if (targetPc.hasSkillEffect(CSkillId.IllUSION_AVATAR)
				|| targetPc.hasSkillEffect(CSkillId.CUBE_AVATAR)) {
			dmg = (int) (dmg * 1.05);
		}

		return dmg;
	}

	public static int applyAvatarPhysicalAtkPlus10(final User attackerPc, boolean ranged, int dmg) {
		if (dmg <= 0) return dmg;
		if (attackerPc == null) return dmg;
		// Illusion Avatar already supplies its melee +10 through the character's skill modifiers.
		if (attackerPc.hasSkillEffect(CSkillId.CUBE_AVATAR)
				|| (ranged && attackerPc.hasSkillEffect(CSkillId.IllUSION_AVATAR))) {
			dmg += 10; // 물리공격력 +10 -> 고정 대미지 +10
		}
		return dmg;
	}

	public static boolean applyInvalidHitRule(final CCreature targetPc) {
		if (targetPc == null) return false;
		return targetPc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER);
	}

	public static int applyInvalidDamageRule(final User targetPc, int dmg) {
		if (dmg <= 0) return 0;
		if (targetPc == null) return dmg;
		return targetPc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER) ? 0 : dmg;
	}

	public static boolean isUndeadDamage(final CNPC npc) {
		if (npc == null) return false;
		if (npc.getNpcTemplate() == null) return false;

		final int undead = npc.getNpcTemplate().get_undead();
		if (undead != 1 && undead != 3) return false;

		return CGameTime.isNight();
	}
	public static boolean blockPetSummonCompanionHitInSafeZone(CCreature attacker, User targetPc) {
		return AreaBasedRule.blocksFollowerHitInSafetyZone(attacker, targetPc);
	}

	public static boolean isPetSummonOrCompanion(CCreature attacker) {
		return AreaBasedRule.isPlayerFollower(attacker);
	}


}
