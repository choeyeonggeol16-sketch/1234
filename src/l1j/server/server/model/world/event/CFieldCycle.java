package l1j.server.server.model.world.event;

import java.util.List;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Owns the operating state for every timed entry to one field. */
public final class CFieldCycle extends CEvent_World {
    private final short[] maps;
    private final String destination;
    private volatile Opening opening;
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

    public boolean Accepts(Object token, int mapId) {
        return token != null && CEventManager.getInstance().GetEvent(GetEventId()) instanceof CFieldCycle current
                && current.containsMap(mapId) && current.OpenToken() == token;
    }

    boolean IsOpenOn(int mapId) { return containsMap(mapId) && IsOpen(); }

    private boolean containsMap(int mapId) {
        for (short map : maps) if (map == mapId) return true;
        return false;
    }

    @Override
    protected void Reload(CEvent previous) {
        final CFieldCycle old = (CFieldCycle) previous;
        opening = old.opening;
        announced = old.announced;
        openedThrough = old.openedThrough;
        closedThrough = old.closedThrough;
        final long now = now();
        final State next = InEventTime(now);
        opening = opening != null && next.open() && sameOpening(opening, now)
                ? new Opening(opening.identity(), opening.openedAt(), next.openUntil()) : null;
    }

    @Override
    protected void ReplacedBy(CEvent replacement) {
        final CFieldCycle current = (CFieldCycle) replacement;
        if (opening == null) return;
        if (current.opening == null) {
            close();
            return;
        }
        for (short mapId : maps) {
            if (!current.containsMap(mapId)) CFieldReturn.Request(L1WorldMap.getInstance().findMap(mapId));
        }
    }

    @Override
    protected long DoTickAction(long now) {
        final State state = InEventTime(now);
        final Opening old = opening;
        final boolean continuing = old != null && state.open() && sameOpening(old, now);
        if (state.open() && (continuing || state.lastOpening() > closedThrough)) {
            opening = continuing ? new Opening(old.identity(), old.openedAt(), state.openUntil())
                    : new Opening(new Object(), state.lastOpening(), state.openUntil());
            if (!continuing) {
                for (short mapId : maps) CFieldReturn.Reopen(L1WorldMap.getInstance().findMap(mapId));
                final boolean shouldAnnounce = state.lastOpening() > openedThrough;
                openedThrough = Math.max(openedThrough, state.lastOpening());
                announced = state.period();
                if (shouldAnnounce) announceOpen(state.period().openedMessage());
            }
            announced = state.period();
        } else if (old != null) {
            closedThrough = Math.max(closedThrough, openedThrough);
            close();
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

    private void close() {
        opening = null;
        for (short mapId : maps) CFieldReturn.Request(L1WorldMap.getInstance().findMap(mapId));
        final String message = announced == null || announced.closedMessage() == null
                ? destination + "이(가) 종료되었습니다." : announced.closedMessage();
        SC_PacketBox.broadcastGreen(message);
    }

    /** A paid entry admitted before closure may finish its receipt on a later owner turn. */
    public void OnArrival(L1PcInstance pc, L1Map source, Object token) {
        if (token != null && pc.getMap() == source && !Accepts(token, source.getId())) CFieldReturn.Request(source);
    }

    @Override
    protected void Deactivate() {
        if (opening != null) close();
    }

    @Override
    protected void Stop() {
        opening = null;
    }
}
