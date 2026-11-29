package l1j.server.server.model.world.event;

import java.util.List;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;

/** Owns the operating state for every timed entry to one field. */
public final class CFieldCycle extends CEvent_World {
    private final short[] maps;
    private final String destination;
    private volatile Opening opening;
    private volatile Object lastClosure;
    private TimePeriodInfo announced;
    private long openedThrough = Long.MIN_VALUE;
    private long closedThrough = Long.MIN_VALUE;

    private record Opening(Object identity, long openedAt, long closesAt) {}

    CFieldCycle(String id, short[] maps, String destination, List<TimePeriodInfo> periods) {
        super(id, Type.ET_WORLD, periods);
        this.maps = maps.clone();
        this.destination = destination;
    }

    public Object OpenToken() {
        return openTokenAt(System.currentTimeMillis());
    }

    Object openTokenAt(long now) {
        final Opening state = opening;
        return state != null && now >= state.openedAt() && now < state.closesAt() ? state.identity() : null;
    }

    public boolean IsOpen() { return OpenToken() != null; }

    public boolean Accepts(Object token) {
        return token != null && CEventManager.getInstance().GetEvent(GetEventId()) instanceof CFieldCycle current
                && current.OpenToken() == token;
    }

    @Override
    protected void Reload(CEvent previous) {
        final CFieldCycle old = (CFieldCycle) previous;
        opening = old.opening;
        lastClosure = old.lastClosure;
        announced = old.announced;
        openedThrough = old.openedThrough;
        closedThrough = old.closedThrough;
        final long now = now();
        final State next = InEventTime(now);
        if (next.open() && (opening != null || next.lastOpening() > closedThrough)) {
            lastClosure = null;
            if (opening != null) {
                if (sameOpening(opening, now))
                    opening = new Opening(opening.identity(), opening.openedAt(), next.openUntil());
                else opening = null;
            }
        } else if (opening != null) opening = new Opening(opening.identity(), opening.openedAt(), 0L);
    }

    @Override
    protected long DoTickAction(long now) {
        final State state = InEventTime(now);
        final Opening old = opening;
        final boolean continuing = old != null && state.open() && sameOpening(old, now);
        if (state.open() && (continuing || state.lastOpening() > closedThrough)) {
            lastClosure = null;
            opening = continuing ? new Opening(old.identity(), old.openedAt(), state.openUntil())
                    : new Opening(new Object(), state.lastOpening(), state.openUntil());
            if (!continuing && state.lastOpening() > openedThrough) {
                announceOpen(state.period().openedMessage());
            }
            openedThrough = Math.max(openedThrough, state.lastOpening());
            announced = state.period();
        } else if (old != null) {
            lastClosure = old.identity();
            opening = null;
            closedThrough = Math.max(closedThrough, openedThrough);
            final String message = announced == null || announced.closedMessage() == null
                    ? destination + "이(가) 종료되었습니다." : announced.closedMessage();
            SC_PacketBox.broadcastGreen(message);
            for (short mapId : maps) {
                final L1Map source = L1WorldMap.getInstance().findMap(mapId);
                if (source == null) continue;
                for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayers(source))
                    evacuate(pc, source, old.identity());
            }
        }
        return state.next();
    }

    private boolean sameOpening(Opening old, long now) {
        return old.closesAt() > 0L && now >= old.openedAt() && IsContinuous(old.closesAt(), now);
    }

    private static void announceOpen(String message) {
        if (message == null || message.isEmpty()) return;
        SC_SystemMessage.broadcast(message);
        SC_PacketBox.broadcastGreen(message);
    }

    private boolean ownsClosure(Object identity) {
        return identity != null && CEventManager.getInstance().GetEvent(GetEventId()) instanceof CFieldCycle current
                && current.lastClosure == identity && !current.IsOpen();
    }

    private void evacuate(L1PcInstance pc, L1Map source, Object identity) {
        final var session = pc.getNetConnection();
        if (session == null || !session.isCurrentCharacter(pc)) return;
        evacuate(pc, source, identity, session, pc.getSessionStamp());
    }

    private void evacuate(L1PcInstance pc, L1Map source, Object identity,
            CUserSocket session, int stamp) {
        if (pc.getMap() != source || pc.getNetConnection() != session || pc.getSessionStamp() != stamp
                || !session.isCurrentCharacter(pc) || !ownsClosure(identity)) return;
        final Runnable action = () -> {
            if (pc.getMap() != source || pc.getSessionStamp() != stamp || !ownsClosure(identity)) return;
            if (pc.TeleportImmediately(33432, 32806, 4) || pc.TeleportImmediately(33436, 32812, 4))
                SC_SkillSound.send(pc, pc.getId(), 491);
        };
        if (!CIOThreadCallback.getInstance().completeSession(session, action))
            CWorldWork.schedule(() -> evacuate(pc, source, identity, session, stamp), 100L);
    }

    /** A paid entry admitted before closure may finish its receipt on a later owner turn. */
    public void OnArrival(L1PcInstance pc, L1Map source, Object token) {
        if (ownsClosure(token)) evacuate(pc, source, token);
    }

    @Override
    protected void Stop() {
        opening = null;
        lastClosure = null;
    }
}
