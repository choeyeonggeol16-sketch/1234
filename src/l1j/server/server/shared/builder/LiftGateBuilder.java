// 개폐식 문을 생성하고 속성을 지정한다.
package l1j.server.server.shared.builder;

import l1j.server.server.IdFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.world.instance.shared.CLiftGate;

public class LiftGateBuilder{
	private int 	_gfx;

	public LiftGateBuilder setGfx(int gfx){
		_gfx = gfx;
		return this;
	}

	public CLiftGate build(int x, int y, short mapid) {
		return build(x, y, mapid, true, 3);
	}

	public CLiftGate build(int x, int y, short mapid, boolean isWidth, int weight) {
		CLiftGate lift = new CLiftGate(IdFactory.getInstance().nextId(), _gfx, x, y, 2, mapid, isWidth, weight);
		CWorld.getInstance().storeAndEnterWorld(lift);
		lift.up();
		return lift;
	}

	public CLiftGate build(int gfxId, int x, int y, short mapid) {
		return build(gfxId, x, y, mapid, true, 3);
	}

	public CLiftGate build(int gfxId, int x, int y, short mapid, boolean isWidth, int weight) {
		CLiftGate lift = new CLiftGate(IdFactory.getInstance().nextId(), gfxId, x, y, 2, mapid, isWidth, weight);
		CWorld.getInstance().storeAndEnterWorld(lift);
		lift.up();
		return lift;
	}
}
