// 필드에 배치된 사물과 상호작용할 때 지정된 장소로 이동시킨다.
package l1j.server.server.model.Instance;

import l1j.server.server.templates.CNPCClassConst;

public class CFieldObject extends CNPC {

	private static final long serialVersionUID = 1L;
	private int moveMapId;

	public CFieldObject(CNPCClassConst template) {
		super(template);
	}

	@Override
	public void onAction(User pc) {  }

	@Override
	public void onTalkAction(User pc) {
		int npcid = getNpcTemplate().get_npcId();

		switch(npcid){

		case 7210011:
			telValakasRoom(pc);
			break;
		default:
			break;
		}
	}

	private void telValakasRoom(User pc) {
		pc.TeleportToLocation(32833, 32757, getMapId(), 5, 169, false, false);
		pc.isInValakasBoss = true;
	}
	public void setMoveMapId(int id){ moveMapId = id; }

	@Override
	public void deleteMe() {
		deleteFieldOrFurnitureObject();
	}
}
