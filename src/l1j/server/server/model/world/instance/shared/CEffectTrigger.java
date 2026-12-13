package l1j.server.server.model.world.instance.shared;

import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_MoveChar;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;

public class CEffectTrigger extends CWorldObject{

	public static CEffectTrigger newInstance(int identity, int sprite, int action, int x, int y, short map_id){
		CEffectTrigger trigger = new CEffectTrigger();
		trigger.set_identity(identity);
		trigger.set_sprite(sprite);
		trigger.set_action(action);
		trigger.setId(IdFactory.getInstance().nextId());
		trigger.setX(x);
		trigger.setY(y);
		trigger.setMap(map_id);
		CWorld.getInstance().storeAndEnterWorld(trigger);
        try (var neighbors = CWorld.getInstance().GetRecognizeUsers(trigger)) {
            for (int index = 0; index < neighbors.size(); index++) {
                final User pc = neighbors.get(index);
                trigger.onPerceive(pc);
            }
        }
		return trigger;
	}

	private static final long serialVersionUID = 1L;
	private int m_identity;
	private int m_sprite;
	private int m_action;

	private CEffectTrigger(){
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
        broadcastEffect(world, SC_MoveChar.nativeWriter(getId(), x, y, h));
    }

    public void do_action(int action){
        final var wire = SC_DoActionGFX.nativeWriter(getId(), action);
        broadcastEffect(CWorld.getInstance(), wire);
    }

    private void broadcastEffect(CWorld world, CSharedBroadcast.NativeWireWriter wire) {
        final int radius = Config.PC_RECOGNIZE_RANGE;
        // Match getRecognizePlayer: only -1 means screen range here.
        if (radius < -1) return;
        final var recipients = world.borrowVisiblePlayerFast(this, radius);
        try {
            CSharedBroadcast.sendWrittenRecipientsBestEffort(recipients, wire);
        } finally {
            world.releaseVisiblePlayerFast(recipients);
        }
    }

	@Override
	public void onPerceive(User perceivedFrom) {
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
            try (var neighbors = CWorld.getInstance().GetNeighborUsers(this, -1)) {
                for (int index = 0; index < neighbors.size(); index++) {
                    final User pc = neighbors.get(index);
                    if (pc == null) continue;
                    pc.removeKnownObject(this);
                    CSharedBroadcast.sendRecipient(shared, pc);
                }
            }
        }
    }
}
