// 아이템 용해 결과를 조회한다.
package l1j.server.server.datatables;

import gnu.trove.map.TIntIntMap;
import gnu.trove.map.hash.TIntIntHashMap;
import java.sql.SQLException;
import java.util.logging.Logger;

import l1j.server.server.model.item.CDefinitionScript;

public final class ResolventTable {
	private static final Logger _log = Logger.getLogger(ResolventTable.class.getName());

	private static volatile ResolventTable _instance;

	private final TIntIntMap _resolvent = new TIntIntHashMap(512);

	public static ResolventTable getInstance() {
		if (_instance == null) {
			_instance = new ResolventTable();
		}
		return _instance;
	}

	private ResolventTable() {
		loadMapsFromScript();
	}

	public static synchronized void reload() {
		_instance = new ResolventTable();
	}

	private void loadMapsFromScript() {
		try (var rs = CDefinitionScript.open("resolvent")) {

			while (rs.next()) {
				int itemId = rs.getInt("item_id");
				int crystalCount = rs.getInt("crystal_count");

				_resolvent.put(itemId, crystalCount);
			}

			_log.config("resolvent 설정 " + _resolvent.size() + "건 로드 완료");

		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load resolvent definition", e);
		}
	}

	public int getCrystalCount(int itemId) {
		return _resolvent.get(itemId);
	}
}
