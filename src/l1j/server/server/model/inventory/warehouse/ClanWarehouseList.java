// 혈맹별로 공유 창고를 생성하고 관리한다.
package l1j.server.server.model.inventory.warehouse;

public class ClanWarehouseList extends WarehouseList {
	@Override
	protected ClanWarehouse createWarehouse(String name) {
		return new ClanWarehouse(name);
	}
}
