// 몬스터가 죽을 때 실행할 동작을 정의한다.
package l1j.server.server.shared.listener;

import l1j.server.server.model.Instance.CMonster;

public interface MonsterDeathHandler {
	public boolean onDeathNotify(CMonster m);
}
