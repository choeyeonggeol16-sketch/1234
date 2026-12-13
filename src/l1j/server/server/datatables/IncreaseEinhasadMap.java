// 지도별 아인하사드 관련 보너스를 조회한다.
package l1j.server.server.datatables;

import java.util.HashMap;

import l1j.server.server.model.item.CDefinitionScript;

public class IncreaseEinhasadMap{
	private static volatile IncreaseEinhasadMap _instance;
	public static IncreaseEinhasadMap getInstance(){
		if(_instance == null)
			_instance = new IncreaseEinhasadMap();
		return _instance;
	}

	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}

	public static synchronized void reload() {
		_instance = new IncreaseEinhasadMap();
	}

	private HashMap<Integer, Double> m_increaseInfo;
	private IncreaseEinhasadMap(){
		load();
	}

	private void load(){
		m_increaseInfo = new HashMap<Integer, Double>(32);
		try (var rs = CDefinitionScript.open("increase_einhasad_map")) {
			while(rs.next()){
				int ratio = rs.getInt("ratio");

				m_increaseInfo.put(rs.getInt("target_map_id"), new Double(ratio * 0.01));
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load increase_einhasad_map definition", failure);
		}
	}

	public void dispose(){
		if(m_increaseInfo != null){
			m_increaseInfo.clear();
			m_increaseInfo = null;
		}
	}

	public double increaseEinhasadValue(int mapId, double val){
		if(!m_increaseInfo.containsKey(mapId))
			return val;

		double increase = m_increaseInfo.get(mapId);
		return val * increase;
	}
}
