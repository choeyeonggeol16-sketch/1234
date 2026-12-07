package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;

import l1j.server.server.templates.L1MobSkill;

public class MobSkillTable {

	private static final Logger _log = Logger.getLogger(MobSkillTable.class.getName());
	private final boolean _initialized;

	private final TIntObjectMap<L1MobSkill> _mobskills = new TIntObjectHashMap<L1MobSkill>(512);

	private static class SingletonHolder {
		private static volatile MobSkillTable INSTANCE = new MobSkillTable();
	}

	public static MobSkillTable getInstance() {
		return SingletonHolder.INSTANCE;
	}

	public boolean isInitialized() {
		return _initialized;
	}

	private MobSkillTable() {
		loadMobSkillData();
		_initialized = true;
	}

	public static void reload() {
		SingletonHolder.INSTANCE = new MobSkillTable();
	}

	private void loadMobSkillData() {
        // Action numbers are stored slot IDs and may contain gaps.
        final TIntObjectMap<Integer> skillCounts = new TIntObjectHashMap<>();
        try (var rs = CDefinitionScript.open("mobskill")) {
            rs.orderByInt(false, "mobid", "actNo");
            while (rs.next()) {
                int id = rs.getInt("mobid"), slot = rs.getInt("actNo");
                if (slot < 0 || slot == Integer.MAX_VALUE) throw new SQLException("Invalid mobskill slot");
                Integer count = skillCounts.get(id);
                if (count == null || slot >= count) skillCounts.put(id, slot + 1);
            }
            rs.rewind();
			while (rs.next()) {
				int mobid = rs.getInt("mobid");
				int actNo = rs.getInt("actNo");

				L1MobSkill mobskill = _mobskills.get(mobid);
				if (mobskill == null) {
					int count = skillCounts.get(mobid);
					mobskill = new L1MobSkill(count);
					mobskill.set_mobid(mobid);
					_mobskills.put(mobid, mobskill);
				}

				mobskill.setMobName(rs.getString("mobname"));
				int type = rs.getInt("type");
				mobskill.setType(actNo, type);
				mobskill.setTriggerRandom(actNo, rs.getInt("TriRnd"));
				mobskill.setTriggerHp(actNo, rs.getInt("TriHp"));
				mobskill.setTriggerCompanionHp(actNo, rs.getInt("TriCompanionHp"));
				mobskill.setTriggerRange(actNo, rs.getInt("TriRange"));
				mobskill.setTriggerCount(actNo, rs.getInt("TriCount"));
				mobskill.setChangeTarget(actNo, rs.getInt("ChangeTarget"));
				mobskill.setRange(actNo, rs.getInt("Range"));
				mobskill.setAreaWidth(actNo, rs2Int(rs, "AreaWidth"));
				mobskill.setAreaHeight(actNo, rs2Int(rs, "AreaHeight"));
				if (type != L1MobSkill.TYPE_MAGIC_ATTACK) {
					mobskill.setLeverage(actNo, rs.getInt("type") != 2 ? rs.getInt("Leverage") : 0);
				}
				mobskill.setSkillId(actNo, rs.getInt("SkillId"));
				mobskill.setGfxid(actNo, rs.getInt("Gfxid"));
				mobskill.setActid(actNo, rs.getInt("Actid"));
				mobskill.setSummon(actNo, rs.getInt("SummonId"));
				mobskill.setSummonMin(actNo, rs.getInt("SummonMin"));
				mobskill.setSummonMax(actNo, rs.getInt("SummonMax"));
				mobskill.setPolyId(actNo, rs.getInt("PolyId"));
			}

            _log.config("몬스터 스킬 " + _mobskills.size() + "건 로드 완료");
        } catch (SQLException e) {
            throw new IllegalStateException("Cannot load mobskill definition", e);
        }
    }

	private int rs2Int(CDefinitionScript.Rows rs, String columnName) throws SQLException {
		return rs.getInt(columnName);
	}

	public L1MobSkill getTemplate(int id) {
		return _mobskills.get(id);
	}

	public TIntObjectMap<L1MobSkill> getMobSkills() {
		return _mobskills;
	}
}
