// 함정을 밟은 캐릭터에게 주사위 결과와 기본값을 합산한 피해를 준다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.world.trap;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;

public class CDamageTrap extends CTrap {
	private final CTrapDice _dice;

	public CDamageTrap(CWorldTrapInfo info) {
		super(info);
		_dice = new CTrapDice(info);
	}

	@Override
	public void Activate(User trodFrom, CWorldObject trapObj) {
		trodFrom.receiveDamage(trodFrom, _dice.rollEffect(this, trapObj));
	}
}
