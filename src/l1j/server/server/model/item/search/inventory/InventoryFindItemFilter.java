// 인벤토리에서 찾을 아이템의 선별 조건을 정의한다.
package l1j.server.server.model.item.search.inventory;

import l1j.server.server.model.Instance.CItem;

public interface InventoryFindItemFilter {
	public boolean isFilter(CItem item);
}
