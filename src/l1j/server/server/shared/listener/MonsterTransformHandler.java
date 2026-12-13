// 몬스터가 변신할 때 실행할 동작을 정의한다.
package l1j.server.server.shared.listener;

import l1j.server.server.model.Instance.CMonster;

public interface MonsterTransformHandler {
	public void onTransFormNotify(CMonster m);
}
