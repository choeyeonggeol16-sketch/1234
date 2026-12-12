package l1j.server.server.model.world.instance.raid.util;

import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.templates.CNPCClassConst;

@SuppressWarnings("serial")
public class CRaidPoison extends CNPC{
	private CMonster 	_owner;
	public CRaidPoison(CNPCClassConst template){
		super(template);
	}
	
	public void setOwner(CMonster owner){
		_owner = owner;
	}
	
	public CMonster getOwner(){
		return _owner;
	}
	
	@Override
	public void deleteMe() {
		_destroyed = true;
		if (getInventory() != null) {
			getInventory().clearItems();
		}
		allTargetClear();
		_master = null;
		CWorld.getInstance().removeVisibleObject(this);
		CWorld.getInstance().removeObject(this);
		try (var shared = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
				SC_RemoveObject.nativeWriter(getId()),
				Integer.MIN_VALUE, Integer.MAX_VALUE)) {
			for (User pc : CWorld.getInstance().getRecognizePlayer(this)) {
				if (pc == null) {
					continue;
				}
				pc.removeKnownObject(this);
				l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared, pc);
			}
		}
		removeAllKnownObjects();
	}
	
}
