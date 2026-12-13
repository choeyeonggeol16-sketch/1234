// 함정을 밟은 캐릭터에게 설정된 종류와 지속 시간에 맞는 독을 적용한다.
package l1j.server.server.model.world.trap;

import l1j.server.server.datatables.MonsterParalyzeDelay;
import l1j.server.server.datatables.MonsterParalyzeDelay.MonsterParalyze;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.effect.poison.DamagePoison;
import l1j.server.server.model.character.effect.poison.ParalysisPoison;
import l1j.server.server.model.character.effect.poison.SilencePoison;

public class CPoisonTrap extends CTrap {
	private final String _type;
	private final int _delay;
	private final int _time;
	private final int _damage;

	public CPoisonTrap(CWorldTrapInfo info) {
		super(info);

		_type = info.poisonType();
		_delay = info.poisonDelay();
		_time = info.poisonTime();
		_damage = info.poisonDamage();
	}

	@Override
	public void Activate(User trodFrom, CWorldObject trapObj) {
		sendEffect(trapObj);

		if (_type.equals("d")) {
			if( trodFrom.getZoneType() != 1 )
			{
				DamagePoison.doInfection(trodFrom, trodFrom, _time, _damage, false, 30000);
			}
		} else if (_type.equals("s")) {
			SilencePoison.doInfection(trodFrom);
		} else if (_type.equals("p")) {
			MonsterParalyze paralyze = new MonsterParalyzeDelay.MonsterParalyze();
			paralyze.paralyze_delay = _delay;
			paralyze.paralyze_millis = _time;
			paralyze.skill_id = 0;
			ParalysisPoison.doInfection(trodFrom, paralyze);
		}
	}
}
