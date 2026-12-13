// 계정별 부가 서비스 보관함을 생성한다.
package l1j.server.server.model.inventory.warehouse;

public class SupplementaryServiceList extends WarehouseList {
	@Override
	protected SupplementaryService createWarehouse(String name) {
		return new SupplementaryService(name);
	}
}
