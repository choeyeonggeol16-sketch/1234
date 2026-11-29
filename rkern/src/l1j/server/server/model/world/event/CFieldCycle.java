package l1j.server.server.model.world.event;

import java.util.List;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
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
    private TimePeriodInfo announced;
    private long openedThrough = Long.MIN_VALUE;
    private long closedThrough = Long.MIN_VALUE;

    private record Opening(Object identity, long closesAt) {}

    CFieldCycle(String id, short[] maps, String destination, List<TimePeriodInfo> periods) {
        super(id, Type.ET_WORLD, periods);
        this.maps = maps.clone();
        this.destination = destination;
    }

    public Object OpenToken() {
        final Opening state = opening;
        return state != null && System.currentTimeMillis() < state.closesAt() ? state.identity() : null;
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
        announced = old.announced;
        openedThrough = old.openedThrough;
        closedThrough = old.closedThrough;
        old.opening = null;
        final State next = InEventTime(now());
        if (opening != null && next.open())
            opening = new Opening(opening.identity(), next.openUntil());
        else if (opening != null)
            opening = new Opening(opening.identity(), 0L);
    }

    @Override
    protected long DoTickAction(long now) {
        final State state = InEventTime(now);
        final Opening old = opening;
        if (state.open() && (old != null || state.lastOpening() > closedThrough)) {
            opening = new Opening(old == null ? new Object() : old.identity(), state.openUntil());
            if (old == null && state.lastOpening() > openedThrough) {
                announceOpen(state.period().openedMessage());
            }
            openedThrough = Math.max(openedThrough, state.lastOpening());
            announced = state.period();
        } else if (old != null) {
            opening = null;
            closedThrough = Math.max(closedThrough, openedThrough);
            final String message = announced == null || announced.closedMessage() == null
                    ? destination + "이(가) 종료되었습니다." : announced.closedMessage();
            SC_PacketBox.broadcastGreen(message);
            for (short mapId : maps) {
                final L1Map source = L1WorldMap.getInstance().findMap(mapId);
                if (source == null) continue;
                for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayers(source)) evacuate(pc, source);
            }
        }
        return state.next();
    }

    private static void announceOpen(String message) {
        if (message == null || message.isEmpty()) return;
        SC_SystemMessage.broadcast(message);
        SC_PacketBox.broadcastGreen(message);
    }

    private void evacuate(L1PcInstance pc, L1Map source) {
        final var session = pc.getNetConnection();
        if (session == null || !session.isCurrentCharacter(pc)) return;
        final int stamp = pc.getSessionStamp();
        final Runnable action = () -> {
            if (pc.getMap() != source || pc.getSessionStamp() != stamp
                    || CEventManager.getInstance().GetEvent(GetEventId()) != this || IsOpen()) return;
            if (pc.TeleportImmediately(33432, 32806, 4) || pc.TeleportImmediately(33436, 32812, 4))
                SC_SkillSound.send(pc, pc.getId(), 491);
        };
        if (!CIOThreadCallback.getInstance().completeSession(session, action)) {
            CWorldWork.schedule(() -> {
                if (pc.getNetConnection() == session && pc.getSessionStamp() == stamp && pc.getMap() == source
                        && CEventManager.getInstance().GetEvent(GetEventId()) == this && !IsOpen())
                    CIOThreadCallback.getInstance().completeSession(session, action);
            }, 100L);
        }
    }

    /** A paid entry admitted before closure may finish its receipt on a later owner turn. */
    public void OnArrival(L1PcInstance pc, L1Map source, Object token) {
        if (Accepts(token)) return;
        if (CEventManager.getInstance().GetEvent(GetEventId()) instanceof CFieldCycle current)
            current.evacuate(pc, source);
    }

    @Override
    protected void Stop() { opening = null; }
}
