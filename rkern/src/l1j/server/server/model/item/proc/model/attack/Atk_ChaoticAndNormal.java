package l1j.server.server.model.item.proc.model.attack;

import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.item.proc.model.ItemSkillModel;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.GameUtils;

public class Atk_ChaoticAndNormal extends ItemSkillModel{

	@Override
	public double get(L1Character attacker, L1Character defender, L1ItemInstance t_item, double dwd) {
		double cdmg = GameUtils.getChaoticDamage(attacker.getLawful());
		if(!isPlay(attacker, t_item))
			return cdmg;
		
		double dmg = 0D;
		if(is_magic){	
			if(isCounterMagic(defender))
				return cdmg;
			dmg = GameUtils.getMagicDamage(attacker, defender, min_val, max_val);
		}else {
			dmg = GameRandom.nextIntOrFixed(min_val, max_val);
		}
		
		dmg = calcEnchant(t_item, dmg);
		dmg = calcAttr(defender, dmg);
		dmg = calcStat(attacker, dmg);
		if(dmg > max_val) 		dmg = max_val;
		else if(dmg < min_val) 	dmg = min_val;
		
		if(eff_id > 0)
			SC_SkillSound.sendAndBroadcast(defender, defender.getId(), eff_id);
		
		if(!CCreatureSkillMod.CanGetDamageHP(defender))
			return 0D;
		
		return dmg + cdmg;
	}
}
