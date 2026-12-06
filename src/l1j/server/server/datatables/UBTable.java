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

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.logd.CLogD;
import l1j.server.server.model.L1UltimateBattle;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.utils.SQLUtil;

public class UBTable {
	private static Logger _log = Logger.getLogger(UBTable.class.getName());

	private static UBTable _instance = new UBTable();

	private HashMap<Integer, L1UltimateBattle> _ub = new HashMap<Integer, L1UltimateBattle>();

	public static UBTable getInstance() {
		return _instance;
	}

	public static void reload()
	  {
		UBTable oldInstance = _instance;
	    _instance = new UBTable();
	    if (oldInstance != null) {
	      oldInstance._ub.clear();
	    }
	  }

	
	private UBTable() {
		loadTable();
	}
	
	

	private void loadTable() {

		java.sql.Connection con = null;
		PreparedStatement pstm = null;
		ResultSet rs = null;
		try {

			con = DatabaseFactory.getInstance().getConnection();
			pstm = con.prepareStatement("SELECT * FROM ub_settings");
			rs = pstm.executeQuery();
			L1UltimateBattle ub = null;
			while (rs.next()) {

				ub = new L1UltimateBattle();
				ub.setUbId(rs.getInt("ub_id"));
				ub.setMapId(rs.getShort("ub_mapid"));
				ub.setLocX1(rs.getInt("ub_area_x1"));
				ub.setLocY1(rs.getInt("ub_area_y1"));
				ub.setLocX2(rs.getInt("ub_area_x2"));
				ub.setLocY2(rs.getInt("ub_area_y2"));
				ub.setMinLevel(rs.getInt("min_lvl"));
				ub.setMaxLevel(rs.getInt("max_lvl"));
				ub.setMaxPlayer(rs.getInt("max_player"));
				ub.setEnterRoyal(rs.getBoolean("enter_royal"));
				ub.setEnterKnight(rs.getBoolean("enter_knight"));
				ub.setEnterMage(rs.getBoolean("enter_mage"));
				ub.setEnterElf(rs.getBoolean("enter_elf"));
				ub.setEnterDarkelf(rs.getBoolean("enter_darkelf"));
				ub.setEnterDragonknight(rs.getBoolean("enter_dragonknight"));
				ub.setEnterBlackwizard(rs.getBoolean("enter_blackwizard"));
				ub.setEnter전사(rs.getBoolean("enter_전사"));
				ub.setEnterMale(rs.getBoolean("enter_male"));
				ub.setEnterFemale(rs.getBoolean("enter_female"));
				ub.setUsePot(rs.getBoolean("use_pot"));
				ub.setHpr(rs.getInt("hpr_bonus"));
				ub.setMpr(rs.getInt("mpr_bonus"));
				ub.resetLoc();

				_ub.put(ub.getUbId(), ub);
			}
		} catch (SQLException e) {
			_log.warning("ubsettings couldnt be initialized:" + e);
			System.out.println("ubsettings couldnt be initialized:" + e);
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
		}

		// ub_managers load
		try {
			pstm = con.prepareStatement("SELECT * FROM ub_managers");
			rs = pstm.executeQuery();
			L1UltimateBattle ub = null;
			while (rs.next()) {
				ub = getUb(rs.getInt("ub_id"));
				if (ub != null) {
					ub.addManager(rs.getInt("ub_manager_npc_id"));
				}
			}
		} catch (SQLException e) {
			_log.warning("ub_managers couldnt be initialized:" + e);
			System.out.println("ub_managers couldnt be initialized:" + e);
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
		}

		// ub_times load
		try {
			pstm = con.prepareStatement("SELECT * FROM ub_times");
			rs = pstm.executeQuery();
			L1UltimateBattle ub = null;
			while (rs.next()) {
				ub = getUb(rs.getInt("ub_id"));
				if (ub != null) {
					ub.addUbTime(rs.getInt("ub_time"));
				}
			}
		} catch (SQLException e) {
			_log.warning("ub_times couldnt be initialized:" + e);
			System.out.println("ub_times couldnt be initialized:" + e);
		} finally {
			SQLUtil.close(rs, pstm, con);
		}
		_log.config("UB리스트 " + _ub.size() + "건 로드");
	}

	public L1UltimateBattle getUb(int ubId) {
		return _ub.get(ubId);
	}

	public Collection<L1UltimateBattle> getAllUb() {
		return Collections.unmodifiableCollection(_ub.values());
	}

	public L1UltimateBattle getUbForNpcId(int npcId) {
		for (L1UltimateBattle ub : _ub.values()) {
			if (ub.containsManager(npcId)) {
				return ub;
			}
		}
		return null;
	}

	/**
	 * 지정된 UBID에 대한 패턴의 최대수를 돌려준다.
	 * 
	 * @param ubId
	 *            조사하는 UBID.
	 * @return 패턴의 최대수.
	 */
	public int getMaxPattern(int ubId) {
		int n = 0;
		java.sql.Connection con = null;
		PreparedStatement pstm = null;
		ResultSet rs = null;

		try {
			con = DatabaseFactory.getInstance().getConnection();
			pstm = con.prepareStatement("SELECT MAX(pattern) FROM spawnlist_ub WHERE ub_id=?");
			pstm.setInt(1, ubId);
			rs = pstm.executeQuery();
			if (rs.next()) {
				n = rs.getInt(1);
			}
		} catch (SQLException e) {
			e.printStackTrace();
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}
		return n;
	}

	/**
	 * 디비에 UB의 랭킹등록
	 */
	public void writeUbScore(int ubId, L1PcInstance pc) {
        if (pc != null) writeUbScores(ubId, new L1PcInstance[] {pc});
    }

    /** One transaction per completed round, not one connection/commit per member.
     * Keep the legacy lookup/update semantics; ub_rank has no unique composite key. */
    public void writeUbScores(int ubId, L1PcInstance[] members) {
        if (members == null || members.length == 0) return;
        final int[] deltas = new int[members.length];
        final int[] totals = new int[members.length];
        final String[] names = new String[members.length];
        final int[] ids = new int[members.length];
        for (int i = 0; i < members.length; i++) {
            final L1PcInstance pc = members[i];
            if (pc == null) continue;
            deltas[i] = pc.getUbScore();
            names[i] = pc.getName();
            ids[i] = pc.getId();
        }
        try (java.sql.Connection con = DatabaseFactory.getInstance().getConnection()) {
            con.setAutoCommit(false);
            try (PreparedStatement select = con.prepareStatement("SELECT score FROM ub_rank WHERE ub_id=? AND char_name=?");
                 PreparedStatement update = con.prepareStatement("UPDATE ub_rank SET score=? WHERE ub_id=? AND char_name=?");
                 PreparedStatement insert = con.prepareStatement("INSERT INTO ub_rank SET ub_id=?, char_name=?, score=?")) {
                for (int i = 0; i < members.length; i++) {
                    if (members[i] == null) continue;
                    select.setInt(1, ubId);
                    select.setString(2, names[i]);
                    boolean existing;
                    try (ResultSet rs = select.executeQuery()) {
                        existing = rs.next();
                        totals[i] = (existing ? rs.getInt(1) : 0) + deltas[i];
                    }
                    if (existing) {
                        if (deltas[i] == 0) continue;
                        update.setInt(1, totals[i]); update.setInt(2, ubId); update.setString(3, names[i]);
                        update.executeUpdate();
                    } else {
                        insert.setInt(1, ubId); insert.setString(2, names[i]); insert.setInt(3, totals[i]);
                        insert.executeUpdate();
                    }
                }
                con.commit();
            } catch (SQLException | RuntimeException failure) {
                try { con.rollback(); }
                catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        } catch (SQLException e) {
            e.printStackTrace();
            return;
        }
        final CLogD log = CLogD.getInstance();
        for (int i = 0; i < members.length; i++) {
            if (members[i] == null) continue;
            members[i].setUbScore(0);
            if (deltas[i] != 0) log.addUbScore(ubId, ids[i], names[i], deltas[i], totals[i]);
        }
    }
}