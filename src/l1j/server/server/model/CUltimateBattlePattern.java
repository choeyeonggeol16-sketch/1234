// 무한대전에서 한 패턴에 속한 몬스터 출현 목록을 구성한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

public class CUltimateBattlePattern {
	private boolean _isFrozen = false;
	private Map<Integer, ArrayList<CUltimateBattleSpawn>> _groups = new HashMap<Integer, ArrayList<CUltimateBattleSpawn>>();

	public void addSpawn(int groupNumber, CUltimateBattleSpawn spawn) {
		if (_isFrozen) {
			return;
		}

		ArrayList<CUltimateBattleSpawn> spawnList = _groups.get(groupNumber);
		if (spawnList == null) {
			spawnList = new ArrayList<CUltimateBattleSpawn>();
			_groups.put(groupNumber, spawnList);
		}

		spawnList.add(spawn);
	}

	public void freeze() {
		if (_isFrozen) {
			return;
		}

		for (ArrayList<CUltimateBattleSpawn> spawnList : _groups.values()) {
			Collections.sort(spawnList);
		}

		_isFrozen = true;
	}

	public boolean isFrozen() {
		return _isFrozen;
	}

	public ArrayList<CUltimateBattleSpawn> getSpawnList(int groupNumber) {
		if (!_isFrozen) {
			return null;
		}

		return _groups.get(groupNumber);
	}
}
