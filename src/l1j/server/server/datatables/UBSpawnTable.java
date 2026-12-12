/*
 * This program is free software; you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation; either version 2, or (at your option)
 * any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program; if not, write to the Free Software
 * Foundation, Inc., 59 Temple Place - Suite 330, Boston, MA
 * 02111-1307, USA.
 *
 * http://www.gnu.org/copyleft/gpl.html
 */
package l1j.server.server.datatables;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.logging.Logger;

import l1j.server.server.model.CUltimateBattlePattern;
import l1j.server.server.model.CUltimateBattleSpawn;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CNPCClassConst;

public class UBSpawnTable {
	private static Logger _log = Logger.getLogger(UBSpawnTable.class.getName());

	private static volatile UBSpawnTable _instance;

	private final HashMap<Integer, CUltimateBattleSpawn> _spawnTable = new HashMap<>();
    private final HashMap<Integer, Integer> maxPatterns = new HashMap<>();

	public static UBSpawnTable getInstance() {
        UBSpawnTable current = _instance;
        if (current != null) return current;
        synchronized (UBSpawnTable.class) {
            if (_instance == null) _instance = new UBSpawnTable();
            return _instance;
        }
    }

    static UBSpawnTable readReplacement() { return new UBSpawnTable(); }
    static synchronized void installReplacement(UBSpawnTable replacement) { _instance = replacement; }

	private UBSpawnTable() {
		loadSpawnTable();
	}

	private void loadSpawnTable() {

		try (var rs = CDefinitionScript.open("spawnlist_ub")) {
			CNPCClassConst npcTemp = null;
			CUltimateBattleSpawn spawnDat = null;
			while (rs.next()) {
                maxPatterns.merge(rs.getInt("ub_id"), rs.getInt("pattern"), Math::max);
				npcTemp = CObjectDB.GetNPC(rs.getInt(6));
				if (npcTemp == null) {
					continue;
				}

				spawnDat = new CUltimateBattleSpawn();
				spawnDat.setId(rs.getInt(1));
				spawnDat.setUbId(rs.getInt(2));
				spawnDat.setPattern(rs.getInt(3));
				spawnDat.setGroup(rs.getInt(4));
				spawnDat.setName(npcTemp.get_name());
				spawnDat.setNpcTemplateId(rs.getInt(6));
				spawnDat.setAmount(rs.getInt(7));
				spawnDat.setSpawnDelay(rs.getInt(8));
				spawnDat.setSealCount(rs.getInt(9));

				_spawnTable.put(spawnDat.getId(), spawnDat);
			}
		} catch (SQLException e) {
            throw new IllegalStateException("Cannot load UB spawn definitions", e);
		}
		_log.config("UBmonster 배치 리스트 " + _spawnTable.size() + "건 로드");
	}

	public CUltimateBattleSpawn getSpawn(int spawnId) {
		return _spawnTable.get(spawnId);
	}

	public int getMaxPattern(int ubId) {
		return queryMaxPattern(ubId);
	}

	static int queryMaxPattern(int ubId) {
        return getInstance().maxPatterns.getOrDefault(ubId, 0);
    }

	public CUltimateBattlePattern getPattern(int ubId, int patternNumer) {
		CUltimateBattlePattern pattern = new CUltimateBattlePattern();
		for (CUltimateBattleSpawn spawn : _spawnTable.values()) {
			if (spawn.getUbId() == ubId && spawn.getPattern() == patternNumer) {
				pattern.addSpawn(spawn.getGroup(), spawn);
			}
		}
		pattern.freeze();

		return pattern;
	}
}
