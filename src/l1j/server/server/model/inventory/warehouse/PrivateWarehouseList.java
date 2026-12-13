// 계정별 개인 창고를 생성하고 관리한다.
package l1j.server.server.model.inventory.warehouse;

public class PrivateWarehouseList extends WarehouseList {
	@Override
	protected PrivateWarehouse createWarehouse(String name) {
		return new PrivateWarehouse(name);
	}
}
