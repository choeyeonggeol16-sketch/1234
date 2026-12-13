// 무기의 기본 속성을 정의한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic;

public class CWeapon extends CItemConstInfo {
	private static final long serialVersionUID = 1L;
	public CWeapon() {
	}

	private int _doubleDmgChance;

	private boolean doubleEnchantDamage;
	private CWeaponEnchantMagic.Definition enchantMagic;

	public void setEnchantMagic(CWeaponEnchantMagic.Definition definition) {
		enchantMagic = definition;
	}

	@Override
	public CWeaponEnchantMagic.Definition getEnchantMagic() {
		return enchantMagic;
	}

	public void setEnchantDamagePerLevel(int damagePerLevel) {
		doubleEnchantDamage = damagePerLevel == 2;
	}

	@Override
	public int getWeaponEnchantDamage(int enchant) {
		if (!doubleEnchantDamage || enchant <= 0) return enchant;
		return (int) Math.min(Integer.MAX_VALUE, (long) enchant + Math.min(enchant, 10));
	}

	@Override
	public int getDoubleDmgChance() {
		return _doubleDmgChance;
	}

	public void setDoubleDmgChance(int i) {
		_doubleDmgChance = i;
	}

	private int _magicDmgModifier = 0;

	@Override
	public int getMagicDmgModifier() {
		return _magicDmgModifier;
	}

	public void setMagicDmgModifier(int i) {
		_magicDmgModifier = i;
	}

	private int _canbedmg = 0;

	@Override
	public int get_canbedmg() {
		return _canbedmg;
	}

	public void set_canbedmg(int i) {
		_canbedmg = i;
	}

	@Override
	public boolean isTwohandedWeapon() {
		int weapon_type = getType();

		boolean bool = (weapon_type == 3 || weapon_type == 4
				|| weapon_type == 5 || weapon_type == 11
				|| weapon_type == 12 || weapon_type == 15
				|| weapon_type == 16 || weapon_type == 18);

		return bool;
	}

	@Override
	public void equipmentItem(User pc, boolean isEquipped) {
	    _specialStats.equipTo(pc, isEquipped ? 1 : -1);
	}

	@Override
	public int getMagicHitup(){
		return 0;
	}

	@Override
	public void setMagicHitup(int i){
	}
}
