// 보물 상자를 열 수 있는 조건을 정의한다.
package l1j.server.server.model.item.treasure;

import l1j.server.server.model.Instance.User;

public interface TreasureChestOpenFilter {
	public boolean isFilter(User pc);
}
