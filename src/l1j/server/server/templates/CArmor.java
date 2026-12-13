// 방어구의 기본 속성을 정의한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

import l1j.server.server.model.Instance.User;

public class CArmor extends CItemConstInfo {
	private static final long serialVersionUID = 1L;

	public CArmor() {
	}

	private int _ac = 0;
	private int _weightReduction = 0;
	private int _HitRate = 0;
	private int _DmgRate = 0;
	private int _bowHitRate = 0;
	private int _BowDmgRate = 0;
	private int _defense_water = 0;
	private int _defense_wind = 0;
	private int _defense_fire = 0;
	private int _defense_earth = 0;
	private int _regist_calcPcDefense = 0;
	private int _regist_PVPweaponTotalDamage = 0;

	@Override
	public int get_ac() {	return _ac;	}
	public void set_ac(int i) {	this._ac = i;	}

	@Override
	public int getWeightReduction() {	return _weightReduction;	}
	public void setWeightReduction(int i) {	_weightReduction = i;	}

	@Override
	public int getHitRate() {	return _HitRate;	}
	public void setHitRate(int i) {	_HitRate = i;	}

	@Override
	public int getDmgRate() {	return _DmgRate;	}
	public void setDmgRate(int i) {	_DmgRate = i;	}

	@Override
	public int getBowHitRate() {	return _bowHitRate;	}
	public void setBowHitRate(int i) {	_bowHitRate = i;	}

	@Override
	public int getBowDmgRate() {	return _BowDmgRate;	}
	public void setBowDmgRate(int i) {	_BowDmgRate = i;	}

	@Override
	public int get_defense_water() {	return this._defense_water;	}
	public void set_defense_water(int i) {	_defense_water = i;	}

	@Override
	public int get_defense_wind() {	return this._defense_wind;	}
	public void set_defense_wind(int i) {	_defense_wind = i;	}

	@Override
	public int get_defense_fire() {	return this._defense_fire;	}
	public void set_defense_fire(int i) {	_defense_fire = i;	}

	@Override
	public int get_defense_earth() {	return this._defense_earth;	}
	public void set_defense_earth(int i) {	_defense_earth = i;	}

	@Override
	public int get_regist_calcPcDefense() {	return this._regist_calcPcDefense;	}
	public void set_regist_calcPcDefense(int i) {	_regist_calcPcDefense = i;	}

	@Override
	public int get_regist_PVPweaponTotalDamage() {	return this._regist_PVPweaponTotalDamage;	}
	public void set_regist_PVPweaponTotalDamage(int i) {	_regist_PVPweaponTotalDamage = i;	}

	@Override
	public void equipmentItem(User pc, boolean isEquipped) {
	    _specialStats.equipTo(pc, isEquipped ? 1 : -1);
	}

	private int m_magicHitup;
	@Override
	public int getMagicHitup(){
		return m_magicHitup;
	}

	public void setMagicHitup(int i){
		m_magicHitup = i;
	}
}
