package l1j.server.server.model.world.instance.raid;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.templates.L1Npc;

public class CRaidDoor extends L1NpcInstance{
	private RaidObject _raidObj;
	
	public CRaidDoor(L1Npc template) {
		super(template);
	}

	public void setRaidObject(RaidObject obj){
		_raidObj = obj;
	}
	
	public RaidObject getRaidObject(){
		return _raidObj;
	}
	
	@Override
	public void onTalkAction(L1PcInstance pc){
		if(_raidObj == null)
			return;
		
		_raidObj.doorMove(pc);
	}
}
