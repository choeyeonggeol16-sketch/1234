package l1j.server.server.model.item.treasure;

import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.utils.BytesOutputStream;

public class CTreasureChest extends CWorldObject {
	private static final long 	serialVersionUID 	= 1L;
	public static final int 	CHEST_OPEN 			= 28;
	public static final int 	CHEST_CLOSE 		= 29;

	public static final int		CHEST_GRADE_LOWEST	= 0;
	public static final int		CHEST_GRADE_LOW		= 1;
	public static final int		CHEST_GRADE_MIDDLE	= 2;
	public static final int		CHEST_GRADE_HIGH	= 3;
	public static final int		CHEST_GRADE_HIGHEST	= 4;


	private String						_name;
	private int 						_gfx;
	private int 						_act;
	private int 						_heading;
	private byte[]						_worldPutBody;
	private TreasureChestOpenFilter	_ofilter;
	private TreasureChestAttackFilter	_afilter;
	private TreasureChestCompensator	_compensator;

	public CTreasureChest(int id, String name, int gfx, int x, int y, int h, short mapId,
			TreasureChestOpenFilter ofilter, TreasureChestAttackFilter afilter, TreasureChestCompensator compensator){
		this(id, name, gfx, x, y, h, mapId, CHEST_CLOSE, ofilter, afilter, compensator);
	}

	public CTreasureChest(int id, String name, int gfx, int x, int y, int h, short mapId, int act,
			TreasureChestOpenFilter ofilter, TreasureChestAttackFilter afilter, TreasureChestCompensator compensator){
		super();
		setId(id);
		setX(x);
		setY(y);
		setMap(mapId);
		_name		= name;
		_heading	= h;
		_gfx 		= gfx;
		_act		= act;
		_ofilter	= ofilter;
		_afilter	= afilter;
		_compensator= compensator;
		_worldPutBody = serialize();
	}

	public int getHeading(){
		return _heading;
	}

	public int getGfx(){
		return _gfx;
	}

	public int getAction(){
		return _act;
	}

	public boolean isClose(){
		return _act == CHEST_CLOSE;
	}

	public boolean isOpen(){
		return _act == CHEST_OPEN;
	}

	@Override
	public void onPerceive(User perceivedFrom) {
		if(perceivedFrom == null)
			return;

		perceivedFrom.addKnownObject(this);

		final byte[] body = _worldPutBody;
		if(body != null)
			SC_WorldPutObject.get(perceivedFrom.getNetConnection(), body);
	}

	public final void open(User pc){
		boolean isDestroy;
		synchronized(this){
			if(isOpen())
				return;

			if(_ofilter == null || !_ofilter.isFilter(pc)){
				_act = CHEST_OPEN;
				isDestroy = false;
			}else{
				if(_afilter == null || _afilter.isFilter(pc))
					return;
				_act = CHEST_OPEN;
				isDestroy = true;
			}
		}
		dispose(isDestroy);
	}

	public final void attack(User pc){
		synchronized(this){
			if(isOpen())
				return;

			if(_afilter == null || _afilter.isFilter(pc))
				return;
			_act = CHEST_OPEN;
		}
		dispose(true);
	}

	public void dispose(){
		CWorld.getInstance().removeVisibleObject(this);
		CWorld.getInstance().removeObject(this);
		_worldPutBody = null;
		remove();
		_ofilter 		= null;
		_afilter 		= null;
		_compensator 	= null;
	}

	public void dispose(boolean isDestroy){
		CWorld.getInstance().removeVisibleObject(this);
		CWorld.getInstance().removeObject(this);
		_worldPutBody = null;
		CWorldWork.execute(() -> {
			showOpen();
			if (isDestroy) {
				showBlackCloud();
				scheduleOpenedDisposal();
			} else {
				showCloud();
				if (CWorldWork.schedule(this::compensateOpenedChest, 300L) == null)
					compensateOpenedChest();
			}
		});
	}

	private void compensateOpenedChest() {
		try {
			final var compensator = _compensator;
			if (compensator != null) compensator.compensate(this);
		} finally {
			scheduleOpenedDisposal();
		}
	}

	private void scheduleOpenedDisposal() {
		if (CWorldWork.schedule(this::dispose, 300L) == null) dispose();
	}

	private void remove() {
        try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                SC_RemoveObject.nativeWriter(getId()),Integer.MIN_VALUE,Integer.MAX_VALUE);
            var viewers = CWorld.getInstance().GetNeighborUsers(this, -1)) {
            for (int i = 0; i < viewers.size(); i++) {
                final User pc = viewers.get(i);
                if(pc==null)continue;
                pc.removeKnownObject(this);
                final var client=pc.getNetConnection();
                if(client!=null && client.isConnected()) {
                    final var socket=client;
                    if(socket!=null && socket.isClientConnected())
                        shared.send(socket,pc.getId());
                }
            }
        }
    }
	private void showOpen(){
        l1j.server.server.model.network.core.broadcast.CSharedBroadcast
                .BroadcastToNeighbor(this, -1,
                        SC_DoActionGFX.nativeWriter(getId(), CHEST_OPEN));
    }

	private void showCloud(){
		showCloud(12157);
	}

	private void showBlackCloud(){
		showCloud(12158);
	}

	private void showCloud(int i){
        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenNestedVisibleBestEffort(
                this,SC_SkillSound.nativeWriter(getId(),i));
    }

	public byte[] serialize(){
		BytesOutputStream s = new BytesOutputStream(256);
		byte[] 				b = null;
		try{
			s.write(0x08);				// point
			s.writePoint(getX(), getY());
			s.write(0x10);				// objectnumber
			s.writeBit(getId());
			s.write(0x18); 				// objectsprite
			s.writeBit(_gfx);
			s.write(0x20); 				// action
			s.writeBit(_act);
			s.write(0x28); 				// direction
			s.writeBit(_heading);
			s.write(0x30); 				// lightRadius
			s.writeBit(15);
			s.write(0x38); 				// objectcount
			s.write(1);
			s.write(0x40); 				// alignment(lawful)
			s.writeBit(0);
			s.write(0x4A);				// desc
			s.writeS2(_name);
			writeStaticWorldObjectTail(s);
			b = s.toArray();
		}catch(Exception e){
			e.printStackTrace();
		}finally{
			if(s != null){
				s.close();
				s.dispose();
				s = null;
			}
		}
		return b;
	}

	private static int _instanceType = -1;
	@Override
	public int getObjectTypeMask(){
		return _instanceType == -1 ? _instanceType = super.getObjectTypeMask() | CObjectType.TREASURE_CHEST : _instanceType;
	}
}
