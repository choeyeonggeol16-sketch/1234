package l1j.server.server.model.world.instance.shared;

import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_MoveChar;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;

public class EffectTriggerInstance extends CWorldObject{

	public static EffectTriggerInstance newInstance(int identity, int sprite, int action, int x, int y, short map_id){
		EffectTriggerInstance trigger = new EffectTriggerInstance();
		trigger.set_identity(identity);
		trigger.set_sprite(sprite);
		trigger.set_action(action);
		trigger.setId(IdFactory.getInstance().nextId());
		trigger.setX(x);
		trigger.setY(y);
		trigger.setMap(map_id);
		CWorld.getInstance().storeAndEnterWorld(trigger);
		for (L1PcInstance pc : CWorld.getInstance().getRecognizePlayer(trigger)) {
			trigger.onPerceive(pc);
		}
		return trigger;
	}

	private static final long serialVersionUID = 1L;
	private int m_identity;
	private int m_sprite;
	private int m_action;

	private EffectTriggerInstance(){
		super();
	}
	public int get_identity(){
		return m_identity;
	}
	public void set_identity(int identity){
		m_identity = identity;
	}
	public int get_sprite(){
		return m_sprite;
	}
	public void set_sprite(int sprite){
		m_sprite = sprite;
	}
	public int get_action(){
		return m_action;
	}
	public void set_action(int action){
		m_action = action;
	}
	public int get_long_location() {
		int pt = (getX() << 16) & 0xffff0000;
		pt |= (getY() & 0x0000ffff);
		return pt;
	}
	public int get_long_location_reverse() {
		int pt = (getY() << 16) & 0xffff0000;
		pt |= (getX() & 0x0000ffff);
		return pt;
	}

	public void do_move(int x, int y, int h){
        final CWorld world = CWorld.getInstance();
        if (!world.moveVisibleObject(this, x, y, getMap())) return;
        final l1j.server.server.model.network.core.broadcast.CSharedBroadcast.NativeWireWriter wire = SC_MoveChar.nativeWriter(getId(), x, y, h);
        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(
                world.getRecognizePlayer(this), wire);
    }

	public void do_action(int action){
        final l1j.server.server.model.network.core.broadcast.CSharedBroadcast.NativeWireWriter wire = SC_DoActionGFX.nativeWriter(getId(), action);
        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenRecipientsBestEffort(
                CWorld.getInstance().getRecognizePlayer(this), wire);
    }

	

	@Override
	public void onPerceive(L1PcInstance perceivedFrom) {
		if(perceivedFrom == null)
			return;

		perceivedFrom.addKnownObject(this);
		SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(perceivedFrom, this);
	}

	public void dispose(){
        CWorld.getInstance().removeVisibleObject(this);
        CWorld.getInstance().removeObject(this);
        try (var shared = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                SC_RemoveObject.nativeWriter(getId()),
                Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayer(this)) {
                if (pc == null) continue;
                pc.removeKnownObject(this);
                l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared, pc);
            }
        }
    }
}
