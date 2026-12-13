// 레이드 입구를 이용한 캐릭터의 이동 요청을 해당 레이드에 전달한다.
package l1j.server.server.model.world.instance.raid;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.templates.CNPCClassConst;

public class CRaidDoor extends CNPC{
	private RaidObject _raidObj;

	public CRaidDoor(CNPCClassConst template) {
		super(template);
	}

	public void setRaidObject(RaidObject obj){
		_raidObj = obj;
	}

	public RaidObject getRaidObject(){
		return _raidObj;
	}

	@Override
	public void onTalkAction(User pc){
		if(_raidObj == null)
			return;

		_raidObj.doorMove(pc);
	}
}
