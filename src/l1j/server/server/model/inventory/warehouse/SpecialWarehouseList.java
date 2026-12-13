// 계정별 특수 창고를 생성하고 관리한다.
package l1j.server.server.model.inventory.warehouse;

public class SpecialWarehouseList extends WarehouseList {
	@Override
	protected SpecialWarehouse createWarehouse(String name) {
		return new SpecialWarehouse(name);
	}
}
