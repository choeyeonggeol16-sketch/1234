// 함정의 발동 조건을 주기적으로 확인하고 발견 시 표시를 처리한다.
package l1j.server.server.model.Instance;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.CSpawnUtil;
import l1j.server.server.utils.IntRange;

public class CMobTrap extends CNPC {

	private static final long serialVersionUID = 1L;

	private static Logger _log = Logger.getLogger(CMobTrap.class.getName());

	public CMobTrap(CNPCClassConst template) {
		super(template);
	}

	private static final int TRAP_TICK_MS = 500;
	private static final int TIMER_TRAP_TICK = 0x54524150;
	private boolean AIStart;
	private int trapGeneration;

	@Override
	public void onPerceive(User perceivedFrom) {
		if (perceivedFrom == null) return;

		if (SC_WorldPutObject.get(perceivedFrom.getNetConnection(), this)) {
			perceivedFrom.addKnownObject(this);
		}
		startTrapAI();
	}

	private synchronized void startTrapAI() {
		if (AIStart || isDestroyed()) return;
		AIStart = true;
		if (++trapGeneration == 0) ++trapGeneration;
		scheduleTrapTick();
	}

	private void scheduleTrapTick() {
		if (!CIOThreadCallback.getInstance().tryScheduleNpcTimer(
				this, TIMER_TRAP_TICK, trapGeneration, TRAP_TICK_MS)) {
			AIStart = false;
			_log.warning("Trap AI schedule rejected npc=" + getId());
		}
	}

	@Override
	public void TimerExpired(int timerId, int generation) {
		if (timerId != TIMER_TRAP_TICK) {
			super.TimerExpired(timerId, generation);
			return;
		}
		synchronized (this) {
			if (generation != trapGeneration || !AIStart) return;
			if (isDestroyed()) {
				AIStart = false;
				return;
			}
		}
		boolean finished = true;
		try {
			finished = onTrapAi();
		} catch (RuntimeException e) {
			_log.log(Level.WARNING, "Trap AI failed npc=" + getId(), e);
		}
		synchronized (this) {
			if (finished || isDestroyed()) AIStart = false;
			else scheduleTrapTick();
		}
	}

	private boolean onTrapAi() {
        final var grid = CWorld.getInstance().getClusterGrid();
        final int range = Config.PC_RECOGNIZE_RANGE;
        if (range < -1 || !grid.hasNearbyPlayer(this, range)) return true;
        if (!grid.hasNearbyPlayer(this, 0)) return false;
        final int count = IntRange.random(1) + 3;
        final int[] moblist = { 7000056, 7000057, 7000058, 7000059, 7000060 };
        for (int i = 0; i < count; i++) {
            CSpawnUtil.spawn5(getX(), getY(), getMapId(), 5, moblist[IntRange.random(moblist.length)], 4, false);
        }
        deleteMe();
        return true;
    }
}
