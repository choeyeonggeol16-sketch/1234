package l1j.server.server.model.character.companion.basic.skills;

/** Shared primitive skill values; each definition and accumulated effect owns its own fields. */
public abstract class CompanionSkillStats {
	int m_melee_dmg;
	int m_melee_hit;
	int m_melee_cri_hit;
	int m_ignore_reduction;
	int m_blood_suck_hit;
	int m_blood_suck_heal;
	int m_regen_hp;
	int m_ac;
	int m_mr;
	int m_potion_hp;
	int m_dmg_reduction;
	int m_max_hp;
	int m_spell_dmg_multi;
	int m_spell_hit;
	double m_move_delay_reduce;
	double m_attack_delay_reduce;
	int m_fire_elemental_dmg;
	int m_water_elemental_dmg;
	int m_air_elemental_dmg;
	int m_earth_elemental_dmg;
	int m_light_elemental_dmg;
	int m_combo_dmg_multi;
	int m_spell_dmg_add;
	int m_attacker_effect_id;
	int m_target_effect_id;

	protected CompanionSkillStats() {}

	public int get_melee_dmg(){
		return m_melee_dmg;
	}
	public int get_melee_hit(){
		return m_melee_hit;
	}
	public int get_melee_cri_hit(){
		return m_melee_cri_hit;
	}
	public int get_ignore_reduction(){
		return m_ignore_reduction;
	}
	public int get_blood_suck_hit(){
		return m_blood_suck_hit;
	}
	public int get_blood_suck_heal(){
		return m_blood_suck_heal;
	}
	public int get_regen_hp(){
		return m_regen_hp;
	}
	public int get_ac(){
		return m_ac;
	}
	public int get_mr(){
		return m_mr;
	}
	public int get_potion_hp(){
		return m_potion_hp;
	}
	public int get_dmg_reduction(){
		return m_dmg_reduction;
	}
	public int get_max_hp(){
		return m_max_hp;
	}
	public int get_spell_dmg_multi(){
		return m_spell_dmg_multi;
	}
	public int get_spell_hit(){
		return m_spell_hit;
	}
	public double get_move_delay_reduce(){
		return m_move_delay_reduce;
	}
	public double get_attack_delay_reduce(){
		return m_attack_delay_reduce;
	}
	public int get_fire_elemental_dmg(){
		return m_fire_elemental_dmg;
	}
	public int get_water_elemental_dmg(){
		return m_water_elemental_dmg;
	}
	public int get_air_elemental_dmg(){
		return m_air_elemental_dmg;
	}
	public int get_earth_elemental_dmg(){
		return m_earth_elemental_dmg;
	}
	public int get_light_elemental_dmg(){
		return m_light_elemental_dmg;
	}
	public int get_combo_dmg_multi(){
		return m_combo_dmg_multi;
	}
	public int get_spell_dmg_add(){
		return m_spell_dmg_add;
	}
	public int get_attacker_effect_id(){
		return m_attacker_effect_id;
	}
	public int get_target_effect_id(){
		return m_target_effect_id;
	}
}
