package l1j.server.server.model.npc.dialog;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.logging.Logger;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;


public class NPCTalkDataTable {

	private static final Logger _log = Logger.getLogger(NPCTalkDataTable.class.getName());
	private static volatile NPCTalkDataTable _instance;

	private final TIntObjectMap<CNpcTalkData> _datatable = new TIntObjectHashMap<CNpcTalkData>(512);

	/** Report a single published generation without invoking the lazy loader. */
	public static String ReportNpcTalk() {
		NPCTalkDataTable current = _instance;
		return current == null ? "NPC 대화 정의   미초기화" : "NPC 대화 정의   " + current._datatable.size() + "건";
	}

	public static NPCTalkDataTable getInstance() {
		if (_instance == null) {
			_instance = new NPCTalkDataTable();
		}
		return _instance;
	}

	public static synchronized void reload() {
		_instance = new NPCTalkDataTable();
	}

	private NPCTalkDataTable() {
		parseList();
	}

	private void parseList() {
		try (var rs = CDefinitionScript.open("npcaction")) {

			while (rs.next()) {
				CNpcTalkData npcTalkData = new CNpcTalkData();
				int npcId = rs.getInt(1);
				npcTalkData.setNpcID(npcId);
				npcTalkData.setNormalAction(rs.getString(2));
				npcTalkData.setCaoticAction(rs.getString(3));
				npcTalkData.setTeleportURL(rs.getString(4));
				npcTalkData.setTeleportURLA(rs.getString(5));
				
				_datatable.put(npcId, npcTalkData);
			}
			_log.config("NPC 액션 리스트 " + _datatable.size() + "건 로드 완료");

		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load npcaction definition", e);
		}
	}

	public CNpcTalkData getTemplate(int i) {
		return _datatable.get(i);
	}
}
