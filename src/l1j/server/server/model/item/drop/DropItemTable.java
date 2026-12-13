// 맵별 아이템 드롭 확률과 수량 배율을 불러온다.
package l1j.server.server.model.item.drop;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import java.sql.SQLException;
import java.util.logging.Logger;

import l1j.server.server.model.item.CDefinitionScript;

public final class DropItemTable {

	public static final class DropItemData {
		public double dropRate = 1;
		public double dropAmount = 1;
	}

	private static final Logger _log = Logger.getLogger(DropItemTable.class.getName());
	private static volatile DropItemTable _instance;

	private final TIntObjectMap<DropItemData> _dropItem = new TIntObjectHashMap<DropItemData>(1024);

	public static DropItemTable getInstance() {
		if (_instance == null) {
			_instance = new DropItemTable();
		}
		return _instance;
	}

	private DropItemTable() {
		loadMapsFromScript();
	}

	public static synchronized void reload() {
		_instance = new DropItemTable();
	}

	private void loadMapsFromScript() {
		try (var rs = CDefinitionScript.open("drop_item")) {

			while (rs.next()) {
				int itemId = rs.getInt("item_id");
				DropItemData data = new DropItemData();
				data.dropRate = rs.getDouble("drop_rate");
				data.dropAmount = rs.getDouble("drop_amount");

				_dropItem.put(itemId, data);
			}

			_log.config("drop_item 설정 " + _dropItem.size() + "건 로드 완료");

		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load drop_item definition", e);
		}
	}

	public double getDropRate(int itemId) {
		DropItemData data = _dropItem.get(itemId);
		if (data == null) {
			return 1;
		}
		return data.dropRate;
	}

	public double getDropAmount(int itemId) {
		DropItemData data = _dropItem.get(itemId);
		if (data == null) {
			return 1;
		}
		return data.dropAmount;
	}
}
