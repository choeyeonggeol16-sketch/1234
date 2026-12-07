package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.logging.Logger;

import gnu.trove.map.TIntIntMap;
import gnu.trove.map.hash.TIntIntHashMap;


public class NpcMarkTable {
	private static final Logger _log = Logger.getLogger(NpcMarkTable.class.getName());
	
	private static volatile NpcMarkTable _instance;
	
	private final TIntIntMap _marks = new TIntIntHashMap();

	public static NpcMarkTable getInstance() {
		if (_instance == null) {
			synchronized (NpcMarkTable.class) {
				if (_instance == null) {
					_instance = new NpcMarkTable();
				}
			}
		}
		return _instance;
	}
	
	public static synchronized void reload() {
		_instance = new NpcMarkTable();
	}
	
	private NpcMarkTable() {
		load();
	}
	
	private void load() {
		try (var rs = CDefinitionScript.open("tb_npc_mark")) {
			
			synchronized (_marks) {
				_marks.clear();
				while (rs.next()) {
					_marks.put(rs.getInt("npcid"), rs.getInt("markid"));
				}
			}
			_log.config("NPC 마크 설정 데이터 " + _marks.size() + "건 로드 완료");
		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load tb_npc_mark definition", e);
		}
	}
	
	public int get(int npcId) {
		synchronized (_marks) {
			if (!_marks.containsKey(npcId)) {
				return 0;
			}
			return _marks.get(npcId);
		}
	}
	
	public void clear() {
		synchronized (_marks) {
			_marks.clear();
		}
	}
}