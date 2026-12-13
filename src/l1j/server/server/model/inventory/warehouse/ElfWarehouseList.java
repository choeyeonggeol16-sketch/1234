// 계정에 연결할 요정 전용 창고를 생성한다.
package l1j.server.server.model.inventory.warehouse;

public class ElfWarehouseList extends WarehouseList {
	@Override
	protected ElfWarehouse createWarehouse(String name) {
		return new ElfWarehouse(name);
	}
}
