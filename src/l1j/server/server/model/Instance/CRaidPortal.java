// 레이드 입구와 진행 중인 레이드를 연결하고 입장 대화를 처리한다.
package l1j.server.server.model.Instance;

import l1j.server.server.model.world.instance.raid.RaidObject;
import l1j.server.server.templates.CNPCClassConst;

public class CRaidPortal extends CNPC{
	private RaidObject _raidObj;

	public CRaidPortal(CNPCClassConst template) {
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

		_raidObj.addUser(pc);
	}
}
