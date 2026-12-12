package l1j.server.server.shared.listener;

import l1j.server.server.model.Instance.CMonster;


public interface MonsterDeathHandler {
	/** true is death processing.. **/
	public boolean onDeathNotify(CMonster m);
}
