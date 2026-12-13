// 함정의 탐지와 효과 표시, 발동에 필요한 공통 동작을 정의한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.world.trap;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import l1j.server.server.utils.Dice;

public abstract class CTrap {
	protected final int _id;
	protected final int _gfxId;
	protected final boolean _isDetectionable;

	public CTrap(CWorldTrapInfo info) {
		this(info.id(), info.gfxId(), info.detectable());
	}

	public CTrap(int id, int gfxId, boolean detectionable) {
		_id = id;
		_gfxId = gfxId;
		_isDetectionable = detectionable;
	}

	static final class CTrapDice extends Dice {
		private final int _base;
		private final int _diceCount;

		CTrapDice(CWorldTrapInfo info) {
			super(info.dice());
			_base = info.base();
			_diceCount = info.diceCount();
		}

		int rollEffect(CTrap trap, CWorldObject trapObj) {
			trap.sendEffect(trapObj);
			return roll(_diceCount) + _base;
		}
	}

	public int getId() {
		return _id;
	}

	public boolean isDetectionable() {
		return _isDetectionable;
	}

	public int getGfxId() {
		return _gfxId;
	}

	protected void sendEffect(CWorldObject trapObj) {
		if (getGfxId() == 0) {
			return;
		}
		long effect = SC_EffectLocation.pack(trapObj.getX(), trapObj.getY(), getGfxId());

		CSharedBroadcast.sendWrittenRecipientsBestEffort(
				CWorld.getInstance().getRecognizePlayer(trapObj),
				SC_EffectLocation.nativeWriter((int) (effect >> 32) & 0xffff,
						(int) (effect >> 16) & 0xffff, (int) effect & 0xffff));
	}

	public abstract void Activate(User trodFrom, CWorldObject trapObj);

	public void OnDetected(User caster, CWorldObject trapObj) {
		if (_isDetectionable) {
			sendEffect(trapObj);
		}
	}

}
