package l1j.server.server.model.monsterbook;

import l1j.server.server.model.item.CDefinitionScript;

import l1j.server.server.model.item.function.TeleportItemPayment;

import java.sql.ResultSet;

import l1j.server.server.model.monsterbook.MonsterBookManager;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_ACHIEVEMENT_TELEPORT_ACk.eResultCode;

public class MonsterBookCard {
	public static MonsterBookCard newInstance(ResultSet rs) throws Exception{
		MonsterBookCard mInfo = newInstance();
		mInfo.criteriaId = rs.getInt("criteria_id");
		mInfo.achievementId =  MonsterBookManager.criteriaIdToAchievementId(mInfo.criteriaId, 1);
		mInfo.npcId = rs.getInt("npc_id");
		mInfo.npcName = rs.getString("npc_name");
		mInfo.bookSteps[0] = rs.getInt("book_step_first");
		mInfo.bookSteps[1] = rs.getInt("book_step_second");
		mInfo.bookSteps[2] = rs.getInt("book_step_third");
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
		MonsterBookCard mInfo = newInstance();
		mInfo.criteriaId = rs.getInt("criteria_id");
		mInfo.achievementId =  MonsterBookManager.criteriaIdToAchievementId(mInfo.criteriaId, 1);
		mInfo.npcId = rs.getInt("npc_id");
		mInfo.npcName = rs.getString("npc_name");
		mInfo.bookSteps[0] = rs.getInt("book_step_first");
		mInfo.bookSteps[1] = rs.getInt("book_step_second");
		mInfo.bookSteps[2] = rs.getInt("book_step_third");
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
		return new MonsterBookCard();
	}
	
	private int criteriaId;
	private int achievementId;
	private int npcId;
	private String npcName;
	private int[] bookSteps;
	private int week_difficulty;
	private int week_completed_count;
	private int teleport_x;
	private int teleport_y;
	private short teleport_mapId;
	private int	teleport_need_item_id;
	private int teleport_need_item_amount;
	private MonsterBookCard(){
		bookSteps = new int[]{0, 0, 0};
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
	
	public int getBookStep(int step){
		return bookSteps[step];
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
	
	public eResultCode doTeleport(L1PcInstance pc){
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
