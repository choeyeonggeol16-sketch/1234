package l1j.server.server.model.Instance;

import l1j.server.server.templates.L1Npc;

public class L1FieldObjectInstance extends L1NpcInstance {

	private static final long serialVersionUID = 1L;
	private int moveMapId;

	public L1FieldObjectInstance(L1Npc template) {
		super(template);
	}

	@Override
	public void onAction(L1PcInstance pc) {  }

	@Override
	public void onTalkAction(L1PcInstance pc) {
		int npcid = getNpcTemplate().get_npcId();

		switch(npcid){

		case 7210011: //발라카스의 안식처
			telValakasRoom(pc); 
			break;
		default: 
			break; 
		}
	}

	
	private void telValakasRoom(L1PcInstance pc) {
		pc.TeleportToLocation(32833, 32757, getMapId(), 5, 169, false, false);
		pc.isInValakasBoss = true;
	}
	/** 이동할 맵을 설정한다. @param id */
	public void setMoveMapId(int id){ moveMapId = id; }

	@Override
	public void deleteMe() {
		deleteFieldOrFurnitureObject();
	}
}
