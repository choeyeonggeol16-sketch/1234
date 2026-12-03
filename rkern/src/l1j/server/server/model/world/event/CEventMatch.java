package l1j.server.server.model.world.event;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import l1j.server.server.model.character.combat.arena.CombatEGameType;
import l1j.server.server.model.character.combat.arena.CombatObserver;
import l1j.server.server.model.character.combat.arena.loader.CombatLoadManager;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Starts a scheduled match. CombatObserver owns the game, participants and rewards. */
public final class CEventMatch extends CEvent_World {
    private final CombatEGameType gameType;
    private AtomicReference<CombatObserver> active = new AtomicReference<>();
    private volatile boolean accepting;
    private long startedThrough = Long.MIN_VALUE;

    public CEventMatch(CombatEGameType gameType, List<TimePeriodInfo> periods) {
        super("match:" + gameType.name(), Type.ET_MATCH, periods);
        this.gameType = gameType;
    }

    public CombatObserver GetObserver() {
        if (!accepting || CEventManager.getInstance().GetEvent(GetEventId()) != this) return null;
        final CombatObserver observer = active.get();
        return observer == null || observer.is_closed() ? null : observer;
    }

    @Override
    protected long Init(long now) {
        accepting = true;
        return now;
    }

    @Override
    protected void Stop() { accepting = false; }

    @Override
    protected boolean ShouldBeRegistered() { return gameType != CombatEGameType.NONE; }

    @Override
    protected void Reload(CEvent previous) {
        final CEventMatch match = (CEventMatch) previous;
        active = match.active;
        startedThrough = match.startedThrough;
    }

    @Override
    protected long DoTickAction(long now) {
        final State state = InEventTime(now);
        if (!state.open() || state.lastOpening() <= startedThrough) return state.next();
        final CombatObserver previous = active.get();
        if (previous != null && !previous.is_closed()) {
            startedThrough = state.lastOpening();
            return state.next();
        }
        final CombatObserver observer = CombatLoadManager.getInstance().execute_observer(gameType);
        if (observer == null) return Math.min(state.next(), now + 1_000L);
        startedThrough = state.lastOpening();
        active.set(observer);
        final String close = state.period().closedMessage();
        final AtomicReference<CombatObserver> current = active;
        observer.add_quit_listener(ignored -> {
            if (current.compareAndSet(observer, null) && close != null) SC_PacketBox.broadcastGreen(close);
            return null;
        });
        final String open = state.period().openedMessage();
        if (open != null) {
            SC_SystemMessage.broadcast(open);
            SC_PacketBox.broadcastGreen(open);
        }
        return state.next();
    }
}
