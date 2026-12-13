// 함정을 밟은 캐릭터의 체력을 주사위 결과와 기본값의 합만큼 회복시킨다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.world.trap;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;

public class CHealingTrap extends CTrap {
	private final CTrapDice _dice;

	public CHealingTrap(CWorldTrapInfo info) {
		super(info);
		_dice = new CTrapDice(info);
	}

	@Override
	public void Activate(User trodFrom, CWorldObject trapObj) {
		trodFrom.healHp(_dice.rollEffect(this, trapObj));
	}
}
