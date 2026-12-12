package l1j.server.server.model.world.instance.raid.compensator;

import l1j.server.server.model.Instance.User;

public class GiveItemCompensator implements CompensatorElement{
	private int _itemid;
	private int _count;
	
	public GiveItemCompensator(int itemid, int count){
		_itemid = itemid;
		_count	= count;
	}
	
	@Override
	public void compensate(Object obj) {
		if(_itemid < 0 || _count < 0)
			return;
		
		User pc = (User)obj;
		pc.getInventory().CreateOrAddItem(_itemid, _count, 0);
	}
}
