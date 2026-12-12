package l1j.server.server.model.character.companion.instance;

import static l1j.server.server.model.character.skill.L1SkillId.DRAGON_SKIN;
import static l1j.server.server.model.character.skill.L1SkillId.IllUSION_AVATAR;
import static l1j.server.server.model.character.skill.L1SkillId.PHANTASM;
import static l1j.server.server.model.character.skill.L1SkillId.REDUCTION_ARMOR;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.L1SkillFunc;
import l1j.server.server.model.character.action.CAttackAction.AttackTargetDataType;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.character.companion.basic.skills.CompanionSkillEffect;
import l1j.server.server.model.character.companion.basic.skills.CompanionSkillStats;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.IntRange;

public final class CompanionAttackHandler {

	// A missing proc contributes zeroes. Read through the getters-only base
	// so an ordinary attack needs neither a temporary effect nor a shared writer.
	private static final CompanionSkillStats NO_SKILL = CompanionSkillEffect.newInstance();

	public static int do_calculate_hit(AttackTargetDataType attack_object, L1Character attacker, L1Character target) {
		if(attacker instanceof L1CompanionInstance){
			return GetHitRatio((L1CompanionInstance)attacker, target);
		}
		return 0;
	}


	public static void on_hit_notify(AttackTargetDataType attack_object, L1Character attacker, L1Character target, boolean is_hit) {
		if(attacker instanceof L1CompanionInstance){
			L1CompanionInstance companion = (L1CompanionInstance)attacker;
			if(is_hit && companion.get_is_combo_time()){
				companion.increase_combo_count();
			}else{
				companion.set_combo_count(0);
			}
		}
	}

	public static int do_calculate_damage(AttackTargetDataType attack_object, L1Character attacker, L1Character target) {
		int damage = 0;
		if(attacker instanceof L1CompanionInstance){
			L1CompanionInstance companion = (L1CompanionInstance)attacker;
			damage = CalcFinalDamage(attack_object, companion, target);
			companion.on_attacked();
		}
		return damage;
	}
	
	private static int GetHitRatio(L1CompanionInstance attacker, L1Character target){
		if(!(target instanceof L1MonsterInstance) && target.getZoneType() == -1)
			return 0;
		
		double hit = attacker.getLevel() * CompanionSettings.HIT_BY_LEVEL;
		hit += ((attacker.getLevel() - target.getLevel()) * CompanionSettings.HIT_BY_LEVEL_DIFF);
		hit += attacker.get_melee_hit();

		if(target instanceof L1PcInstance){
			hit += (target.getAc() * 0.01);	
		}
		
		double target_dodge = target.getDg();
		if(target_dodge > 0){
			target_dodge = (target_dodge * (Config.PER_DODGE * 0.02D));
			hit -= (hit * target_dodge * 0.01D);
		}
		if(target.hasSkillEffect(L1SkillId.ANTA_MAAN) || target.hasSkillEffect(L1SkillId.BIRTH_MAAN) || target.hasSkillEffect(L1SkillId.SHAPE_MAAN)){
			if(GameRandom.isWinning(100, 15))
				hit -= 5;
		}

		return IntRange.ensure((int)Math.round(hit), CompanionSettings.MINIMUM_HIT, CompanionSettings.MAXIMUM_HIT);
	}
	
	private static int CalcFinalDamage(AttackTargetDataType attack_object, L1CompanionInstance attacker, L1Character target){
		if (!CCreatureSkillMod.CanGetDamageFromCompanion(target)) return 0;

		double dmg = attacker.getLevel() * CompanionSettings.DMG_BY_LEVEL;
		dmg += ((attacker.getLevel() - target.getLevel()) * CompanionSettings.DMG_BY_LEVEL_DIFF);
		
		final var proc = GameRandom.isWinning(100, attacker.get_spell_hit()) ? attacker.select_exercise_skills() : null;
		final CompanionSkillStats skill = proc != null ? proc : NO_SKILL;
		final int melee = attacker.get_melee_dmg() + skill.get_melee_dmg();
		final int critical = attacker.get_melee_cri_hit() + skill.get_melee_cri_hit();
		if (melee > 0 && GameRandom.isWinning(100, critical)) {
			attack_object.set_is_critical(true);
			attack_object.setActId(EActionCodes.alt_attack.toInt());
			dmg += melee * CompanionSettings.MAGNIFICATION_BY_CRITICAL;
		} else {
			dmg += melee;
		}
		if (attacker.get_is_combo_time()) {
			if (attacker.get_combo_count() >= 3) {
				attack_object.set_is_critical(true);
				attack_object.setActId(EActionCodes.alt_attack.toInt());
				final int combo = attacker.get_combo_dmg() + skill.get_combo_dmg_multi();
				dmg += melee * CompanionSettings.MAGNIFICATION_BY_COMBO + Math.max(1, combo > 0 ? GameRandom.next(combo) : 0);
				target.send_effect(17326);
				attacker.set_combo_count(0);
			}
		} else {
			attacker.set_combo_count(0);
		}
		final int drainChance = attacker.get_blood_suck_hit() + skill.get_blood_suck_hit();
		final int drain = attacker.get_blood_suck_heal() + skill.get_blood_suck_heal();
		if (melee > 0 && drain > 0 && GameRandom.isWinning(100, drainChance)) {
			int heal = Math.max(GameRandom.next(drain), 1);
			attacker.setCurrentHp(attacker.getCurrentHp() + heal);
			dmg += heal;
		}
		dmg = L1SkillFunc.ApplyBonusToAttackDamage(dmg, attacker, target, skill);
		final int fire = attacker.get_fire_elemental_dmg() + skill.get_fire_elemental_dmg();
		final int water = attacker.get_water_elemental_dmg() + skill.get_water_elemental_dmg();
		final int air = attacker.get_air_elemental_dmg() + skill.get_air_elemental_dmg();
		final int earth = attacker.get_earth_elemental_dmg() + skill.get_earth_elemental_dmg();
		final int light = attacker.get_light_elemental_dmg() + skill.get_light_elemental_dmg();
		if (fire > 0) dmg += Math.max(1, fire - target.GetFireResist() * CompanionSettings.REDUCTION_BY_ELEMENTAL);
		if (water > 0) dmg += Math.max(1, water - target.GetWaterResist() * CompanionSettings.REDUCTION_BY_ELEMENTAL);
		if (air > 0) dmg += Math.max(1, air - target.GetWindResist() * CompanionSettings.REDUCTION_BY_ELEMENTAL);
		if (earth > 0) dmg += Math.max(1, earth - target.GetEarthResist() * CompanionSettings.REDUCTION_BY_ELEMENTAL);
		if (light > 0) dmg += Math.max(1, light - target.GetWindResist() * CompanionSettings.REDUCTION_BY_ELEMENTAL);

		if (target instanceof L1PcInstance pc) {
			final int ignore = attacker.get_ignore_reduction() + skill.get_ignore_reduction();
			dmg -= Math.max(do_calculate_damage_reduction(pc, dmg) - ignore, 0);
			dmg = dmg * CompanionSettings.MAGNIFICATION_BY_PET_TO_PC;
			dmg += attacker.get_pvp_dmg_ratio();
		}

		if (skill.get_attacker_effect_id() > 0)
			SC_SkillSound.broadcast(attacker, attacker.getId(), skill.get_attacker_effect_id());
		if (skill.get_target_effect_id() > 0)
			SC_SkillSound.broadcast(target, target.getId(), skill.get_target_effect_id());

		// Retain the old edge rolls inside the damage limits, even for a fixed range.
		final int low = CompanionSettings.MINIMUM_DMG;
		final int high = Math.max(low, CompanionSettings.MAXIMUM_DMG);
		final int roll = Math.min(GameRandom.next(5), (high - low) / 2);
		return Math.clamp(Math.round(dmg), low + roll, GameRandom.isBoolean() ? high : high - roll);
	}

	private static double do_calculate_damage_reduction(L1PcInstance target, double source_damage){
		int reduction = 0;

		reduction += target.getDamageReductionByArmor();
		reduction += target.getDamageReduction();
		if (target.hasSkillEffect(L1SkillId.메티스축복주문서)) {
			reduction += 3;
		}
		// 전사스킬 : 아머가드 - 캐릭의 AC/10의 데미지감소 효과를 얻는다.
		if (target.getPassive(PassiveID.ARMOR_GUARD.toInt()) != null) {
			reduction += (target.getAc() / 10);
		}

		if (target.hasSkillEffect(REDUCTION_ARMOR)) {
			int lvl = Math.max(50, target.getLevel());
			reduction += (lvl - 50) / 5 + 1;
		}

		if (target.hasSkillEffect(L1SkillId.MAJESTY)) {
			/*원본
			int lvl = Math.max(60, target.getLevel());
			if(lvl < 60){
				lvl = 60;
			}
			int r = (lvl - 60) / 2 + 1;
			reduction += r;
			*/
			int lvl = Math.max(50, target.getLevel());
			reduction += (lvl - 50) / 5 + 1;
		}
		/*수호성 아툰 추가하기
		if(target.getAccount().getTree_cri() == 1){
			
		}
		*/
		if (target.hasSkillEffect(DRAGON_SKIN)) {
			if (target.getLevel() >= 80) {
				reduction += (5 + ((target.getLevel() - 78) / 2));
			} else {
				reduction += 5;
			}
		}

		if (target.hasSkillEffect(IllUSION_AVATAR)) {
			reduction += (source_damage / 5);
		}
		if (target.hasSkillEffect(PHANTASM)) {
			target.removeSkillEffect(PHANTASM);
		}
		return reduction;
	}

}
