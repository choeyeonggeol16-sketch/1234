package l1j.server.server.model.world.event;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;

/** A field map keeps its return obligation even after its event registration retires. */
final class CFieldReturn {
    private static final Logger LOG = Logger.getLogger(CFieldReturn.class.getName());
    private static final ConcurrentHashMap<L1Map, CFieldReturn> PENDING = new ConcurrentHashMap<>();
    private static volatile boolean stopped;

    private final L1Map source;
    private final AtomicInteger inFlight = new AtomicInteger();
    private volatile long requests;

    private CFieldReturn(L1Map source) { this.source = source; }

    static void Request(L1Map source) {
        if (source == null || stopped || fieldOpen(source)) return;
        final CFieldReturn closure = PENDING.compute(source, (map, existing) -> {
            if (stopped || fieldOpen(map)) return null;
            final CFieldReturn next = existing != null ? existing : new CFieldReturn(map);
            next.requests++;
            return next;
        });
        if (closure != null) {
            if (stopped) PENDING.remove(source, closure);
            else closure.submit();
        }
    }

    static void Reopen(L1Map map) {
        if (map != null) PENDING.remove(map);
    }

    static void Retry() {
        if (stopped || PENDING.isEmpty()) return;
        for (CFieldReturn closure : PENDING.values()) closure.submit();
    }

    static void Stop() {
        stopped = true;
        PENDING.clear();
    }

    private static boolean fieldOpen(L1Map map) {
        return L1WorldMap.getInstance().findMap(map.getId()) == map
                && CEventManager.getInstance().IsFieldOpen(map.getId());
    }

    private boolean active() {
        return !stopped && PENDING.get(source) == this && !fieldOpen(source);
    }

    private void submit() {
        if (!inFlight.compareAndSet(0, 1)) return;
        boolean admitted = false;
        try {
            admitted = CWorldWork.tryExecute(this::scan);
        } finally {
            if (!admitted) inFlight.decrementAndGet();
        }
    }

    private void scan() {
        final long version = requests;
        boolean remaining = false;
        try {
            if (!active()) return;
            for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayers(source)) {
                final CUserSocket session = pc.getNetConnection();
                if (pc.getMap() == source && session != null && session.isCurrentCharacter(pc)) {
                    remaining = true;
                    evacuate(pc, session, pc.getSessionStamp(), pc.teleportTimerEpoch());
                }
            }
        } catch (RuntimeException | LinkageError failure) {
            remaining = true;
            LOG.log(Level.WARNING, "Timed field return scan failed on map " + source.getId(), failure);
        } finally {
            if (!remaining) PENDING.computeIfPresent(source, (map, closure) ->
                    closure == this && requests == version ? null : closure);
            inFlight.decrementAndGet();
        }
    }

    private void evacuate(L1PcInstance pc, CUserSocket session, int stamp, int movement) {
        inFlight.incrementAndGet();
        CIOThreadCallback.getInstance().completeSession(session, () -> {
            if (!active() || pc.getMap() != source || pc.getNetConnection() != session
                    || pc.getSessionStamp() != stamp || pc.teleportTimerEpoch() != movement
                    || pc.isItemTransferBusy()) return;
            if (pc.TeleportImmediately(33432, 32806, 4) || pc.TeleportImmediately(33436, 32812, 4))
                SC_SkillSound.send(pc, pc.getId(), 491);
        }, failure -> inFlight.decrementAndGet());
    }
}
