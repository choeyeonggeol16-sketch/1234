package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.HashMap;
import java.util.logging.Logger;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;

import l1j.server.server.templates.CMobSkill;

public class MobSkillTable {

	private static final Logger _log = Logger.getLogger(MobSkillTable.class.getName());
	private final boolean _initialized;

	private final TIntObjectMap<CMobSkill> _mobskills = new TIntObjectHashMap<CMobSkill>(512);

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
		try (var rs = CDefinitionScript.open("mobskill")) {
			rs.orderByInt(false, "mobid", "actno");
			allocateTemplates(rs);
			rs.rewind();

			// Only the last name of each mob survives. Share equal strings within this reload.
			var names = HashMap.<String, String>newHashMap(_mobskills.size());
			while (rs.next()) {
				CMobSkill mobskill = _mobskills.get(rs.getInt("mobid"));
				int actNo = rs.getInt("actno");
				if (actNo == mobskill.getSkillSize() - 1) {
					mobskill.setMobName(names.computeIfAbsent(rs.getString("mobname"), name -> name));
				}
				int type = rs.getInt("type");
				mobskill.setType(actNo, type);
				mobskill.setTriggerRandom(actNo, rs.getInt("trirnd"));
				mobskill.setTriggerHp(actNo, rs.getInt("trihp"));
				mobskill.setTriggerCompanionHp(actNo, rs.getInt("tricompanionhp"));
				mobskill.setTriggerRange(actNo, rs.getInt("trirange"));
				mobskill.setTriggerCount(actNo, rs.getInt("tricount"));
				mobskill.setChangeTarget(actNo, rs.getInt("changetarget"));
				mobskill.setRange(actNo, rs.getInt("range"));
				mobskill.setAreaWidth(actNo, rs.getInt("areawidth"));
				mobskill.setAreaHeight(actNo, rs.getInt("areaheight"));
				if (type != CMobSkill.TYPE_MAGIC_ATTACK) {
					mobskill.setLeverage(actNo, rs.getInt("leverage"));
				}
				mobskill.setSkillId(actNo, rs.getInt("skillid"));
				mobskill.setGfxid(actNo, rs.getInt("gfxid"));
				mobskill.setActid(actNo, rs.getInt("actid"));
				mobskill.setSummon(actNo, rs.getInt("summonid"));
				mobskill.setSummonMin(actNo, rs.getInt("summonmin"));
				mobskill.setSummonMax(actNo, rs.getInt("summonmax"));
				mobskill.setPolyId(actNo, rs.getInt("polyid"));
			}
			_log.config("몬스터 스킬 " + _mobskills.size() + "건 로드 완료");
		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load mobskill definition", e);
		}
	}

	// Input is sorted by (mobid, actno). The final slot determines the size, including gaps.
	private void allocateTemplates(CDefinitionScript.Rows rs) throws SQLException {
		int previousId = 0, size = 0;
		while (rs.next()) {
			int id = rs.getInt("mobid"), slot = rs.getInt("actno");
			if (slot < 0 || slot == Integer.MAX_VALUE) throw new SQLException("Invalid mobskill slot");
			if (size > 0 && id != previousId) addTemplate(previousId, size);
			previousId = id;
			size = slot + 1;
		}
		if (size > 0) addTemplate(previousId, size);
	}

	private void addTemplate(int id, int size) {
		CMobSkill template = new CMobSkill(size);
		template.set_mobid(id);
		_mobskills.put(id, template);
	}

	public CMobSkill getTemplate(int id) {
		return _mobskills.get(id);
	}

	public TIntObjectMap<CMobSkill> getMobSkills() {
		return _mobskills;
	}
}
