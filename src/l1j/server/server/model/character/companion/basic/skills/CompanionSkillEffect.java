// 펫 스킬이 더하는 명중과 공격력 등 전투 보너스를 집계한다.
package l1j.server.server.model.character.companion.basic.skills;

public class CompanionSkillEffect extends CompanionSkillStats {
	public static CompanionSkillEffect newInstance(){
		return new CompanionSkillEffect();
	}
	private CompanionSkillEffect(){
	}
	public CompanionSkillEffect add_melee_dmg(int melee_dmg){
		m_melee_dmg += melee_dmg;
		return this;
	}
	public CompanionSkillEffect add_melee_hit(int melee_hit){
		m_melee_hit += melee_hit;
		return this;
	}
	public CompanionSkillEffect add_melee_cri_hit(int melee_cri_hit){
		m_melee_cri_hit += melee_cri_hit;
		return this;
	}
	public CompanionSkillEffect add_ignore_reduction(int ignore_reduction){
		m_ignore_reduction += ignore_reduction;
		return this;
	}
	public CompanionSkillEffect add_blood_suck_hit(double blood_suck_hit){
		m_blood_suck_hit += blood_suck_hit;
		return this;
	}
	public CompanionSkillEffect add_blood_suck_heal(int blood_suck_heal){
		m_blood_suck_heal += blood_suck_heal;
		return this;
	}
	public CompanionSkillEffect add_regen_hp(int regen_hp){
		m_regen_hp += regen_hp;
		return this;
	}
	public CompanionSkillEffect add_ac(int ac){
		m_ac += ac;
		return this;
	}
	public CompanionSkillEffect add_mr(int mr){
		m_mr += mr;
		return this;
	}
	public CompanionSkillEffect add_potion_hp(int potion_hp){
		m_potion_hp += potion_hp;
		return this;
	}
	public CompanionSkillEffect add_dmg_reduction(int dmg_reduction){
		m_dmg_reduction += dmg_reduction;
		return this;
	}
	public CompanionSkillEffect add_max_hp(int max_hp){
		m_max_hp += max_hp;
		return this;
	}
	public CompanionSkillEffect add_spell_dmg_multi(int spell_dmg_multi){
		m_spell_dmg_multi += spell_dmg_multi;
		return this;
	}
	public CompanionSkillEffect add_spell_hit(int spell_hit){
		m_spell_hit += spell_hit;
		return this;
	}
	public CompanionSkillEffect add_move_delay_reduce(double move_delay_reduce){
		m_move_delay_reduce += move_delay_reduce;
		return this;
	}
	public CompanionSkillEffect add_attack_delay_reduce(double attack_delay_reduce){
		m_attack_delay_reduce += attack_delay_reduce;
		return this;
	}
	public CompanionSkillEffect add_fire_elemental_dmg(int fire_elemental_dmg){
		m_fire_elemental_dmg += fire_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect add_water_elemental_dmg(int water_elemental_dmg){
		m_water_elemental_dmg += water_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect add_air_elemental_dmg(int air_elemental_dmg){
		m_air_elemental_dmg += air_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect add_earth_elemental_dmg(int earth_elemental_dmg){
		m_earth_elemental_dmg += earth_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect add_light_elemental_dmg(int light_elemental_dmg){
		m_light_elemental_dmg += light_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect add_combo_dmg_multi(int combo_dmg_multi){
		m_combo_dmg_multi += combo_dmg_multi;
		return this;
	}
	public CompanionSkillEffect add_spell_dmg_add(int spell_dmg_add){
		m_spell_dmg_add += spell_dmg_add;
		return this;
	}
	public CompanionSkillEffect set_melee_dmg(int melee_dmg){
		m_melee_dmg = melee_dmg;
		return this;
	}
	public CompanionSkillEffect set_melee_hit(int melee_hit){
		m_melee_hit = melee_hit;
		return this;
	}
	public CompanionSkillEffect set_melee_cri_hit(int melee_cri_hit){
		m_melee_cri_hit = melee_cri_hit;
		return this;
	}
	public CompanionSkillEffect set_ignore_reduction(int ignore_reduction){
		m_ignore_reduction = ignore_reduction;
		return this;
	}
	public CompanionSkillEffect set_blood_suck_hit(int blood_suck_hit){
		m_blood_suck_hit = blood_suck_hit;
		return this;
	}
	public CompanionSkillEffect set_blood_suck_heal(int blood_suck_heal){
		m_blood_suck_heal = blood_suck_heal;
		return this;
	}
	public CompanionSkillEffect set_regen_hp(int regen_hp){
		m_regen_hp = regen_hp;
		return this;
	}
	public CompanionSkillEffect set_ac(int ac){
		m_ac = ac;
		return this;
	}
	public CompanionSkillEffect set_mr(int mr){
		m_mr = mr;
		return this;
	}
	public CompanionSkillEffect set_potion_hp(int potion_hp){
		m_potion_hp = potion_hp;
		return this;
	}
	public CompanionSkillEffect set_dmg_reduction(int dmg_reduction){
		m_dmg_reduction = dmg_reduction;
		return this;
	}
	public CompanionSkillEffect set_max_hp(int max_hp){
		m_max_hp = max_hp;
		return this;
	}
	public CompanionSkillEffect set_spell_dmg_multi(int spell_dmg_multi){
		m_spell_dmg_multi = spell_dmg_multi;
		return this;
	}
	public CompanionSkillEffect set_spell_hit(int spell_hit){
		m_spell_hit = spell_hit;
		return this;
	}
	public CompanionSkillEffect set_move_delay_reduce(double move_delay_reduce){
		m_move_delay_reduce = move_delay_reduce;
		return this;
	}
	public CompanionSkillEffect set_attack_delay_reduce(double attack_delay_reduce){
		m_attack_delay_reduce = attack_delay_reduce;
		return this;
	}
	public CompanionSkillEffect set_fire_elemental_dmg(int fire_elemental_dmg){
		m_fire_elemental_dmg = fire_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect set_water_elemental_dmg(int water_elemental_dmg){
		m_water_elemental_dmg = water_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect set_air_elemental_dmg(int air_elemental_dmg){
		m_air_elemental_dmg = air_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect set_earth_elemental_dmg(int earth_elemental_dmg){
		m_earth_elemental_dmg = earth_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect set_light_elemental_dmg(int light_elemental_dmg){
		m_light_elemental_dmg = light_elemental_dmg;
		return this;
	}
	public CompanionSkillEffect set_combo_dmg_multi(int combo_dmg_multi){
		m_combo_dmg_multi = combo_dmg_multi;
		return this;
	}
	public CompanionSkillEffect set_spell_dmg_add(int spell_dmg_add){
		m_spell_dmg_add = spell_dmg_add;
		return this;
	}
	public CompanionSkillEffect set_attacker_effect_id(int attacker_effect_id){
		m_attacker_effect_id = attacker_effect_id;
		return this;
	}
	public CompanionSkillEffect set_target_effect_id(int target_effect_id){
		m_target_effect_id = target_effect_id;
		return this;
	}
}
