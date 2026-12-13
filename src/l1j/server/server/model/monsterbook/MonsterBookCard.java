// 도감 카드에 연결된 몬스터와 업적, 달성 기준을 정의한다.
package l1j.server.server.model.monsterbook;

import java.sql.ResultSet;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.item.function.TeleportItemPayment;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ACHIEVEMENT_TELEPORT_ACk.eResultCode;

public class MonsterBookCard {
	public static MonsterBookCard newInstance(ResultSet rs) throws Exception{
		MonsterBookCard mInfo = new MonsterBookCard(TrophyTable.read(rs::getInt));
		mInfo.criteriaId = rs.getInt("criteria_id");
		mInfo.achievementId =  MonsterBookManager.criteriaIdToAchievementId(mInfo.criteriaId, 1);
		mInfo.npcId = rs.getInt("npc_id");
		mInfo.npcName = rs.getString("npc_name");
		mInfo.week_difficulty = rs.getInt("week_difficulty");
		mInfo.week_completed_count = rs.getInt("week_completed_count");
		mInfo.teleport_x = rs.getInt("tel_x");
		mInfo.teleport_y = rs.getInt("tel_y");
		mInfo.teleport_mapId = rs.getShort("tel_mapId");
		mInfo.teleport_need_item_id = rs.getInt("tel_need_item_id");
		mInfo.teleport_need_item_amount = rs.getInt("tel_need_item_amount");
		return mInfo;
	}

    public static MonsterBookCard newInstance(CDefinitionScript.Rows rs) throws Exception{
        return newInstance(rs, TrophyTable.read(rs::getInt));
    }

    static MonsterBookCard newInstance(CDefinitionScript.Rows rs, TrophyTable table) throws Exception {
        MonsterBookCard mInfo = new MonsterBookCard(table);
		mInfo.criteriaId = rs.getInt("criteria_id");
		mInfo.achievementId =  MonsterBookManager.criteriaIdToAchievementId(mInfo.criteriaId, 1);
		mInfo.npcId = rs.getInt("npc_id");
		mInfo.npcName = rs.getString("npc_name");
		mInfo.week_difficulty = rs.getInt("week_difficulty");
		mInfo.week_completed_count = rs.getInt("week_completed_count");
		mInfo.teleport_x = rs.getInt("tel_x");
		mInfo.teleport_y = rs.getInt("tel_y");
		mInfo.teleport_mapId = rs.getShort("tel_mapId");
		mInfo.teleport_need_item_id = rs.getInt("tel_need_item_id");
		mInfo.teleport_need_item_amount = rs.getInt("tel_need_item_amount");
		return mInfo;
	}

	public static MonsterBookCard newInstance(){
		return new MonsterBookCard(TrophyTable.EMPTY);
	}

	private int criteriaId;
	private int achievementId;
	private int npcId;
	private String npcName;
	private final TrophyTable trophyTable;
	private int week_difficulty;
	private int week_completed_count;
	private int teleport_x;
	private int teleport_y;
	private short teleport_mapId;
	private int	teleport_need_item_id;
	private int teleport_need_item_amount;
	private MonsterBookCard(TrophyTable table){
		trophyTable = table;
	}

	public int getCriteriaId(){
		return criteriaId;
	}

	public int getAchievementId(){
		return achievementId;
	}

	public int getNpcId(){
		return npcId;
	}

	public String getNpcName(){
		return npcName;
	}

	public TrophyTable getTrophyTable(){
		return trophyTable;
	}

	public int getBookStep(int step){
		if (!TrophyTable.hasLevel(step)) throw new ArrayIndexOutOfBoundsException(step);
		return trophyTable.GetKillCount(step);
	}

	public int getWeekDifficulty(){
		return week_difficulty;
	}

	public int getWeekCompletedCount(){
		return week_completed_count;
	}

	public int getTeleportX(){
		return teleport_x;
	}

	public int getTeleportY(){
		return teleport_y;
	}

	public short getTeleportMapId(){
		return teleport_mapId;
	}

	public eResultCode doTeleport(User pc){
		if(teleport_need_item_id <= 0 || teleport_need_item_amount <= 0 || !pc.getMap().isEscapable())
			return eResultCode.TELEPORT_FAIL_WRONG_LOCATION;

		if (!TeleportItemPayment.hasPortalCost(pc, teleport_need_item_id, teleport_need_item_amount))
			return eResultCode.TELEPORT_FAIL_NOT_ENOUGH_ADENA;

		if (!TeleportItemPayment.chargePortal(pc, teleport_need_item_id, teleport_need_item_amount,
				teleport_x, teleport_y, teleport_mapId, true, null))
			return eResultCode.TELEPORT_FAIL_WRONG_LOCATION;
		return eResultCode.TELEPORT_SUCCESS;
	}
}
