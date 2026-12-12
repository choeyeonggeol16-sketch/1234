package l1j.server.server.model.item.search.inventory;

import l1j.server.server.model.Instance.CItem;

public interface InventoryFindItemFilter {
	public boolean isFilter(CItem item);
}
