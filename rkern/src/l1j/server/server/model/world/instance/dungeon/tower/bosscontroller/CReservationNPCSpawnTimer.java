package l1j.server.server.model.world.instance.dungeon.tower.bosscontroller;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_DisplayEffect;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.model.world.instance.dungeon.tower.DominanceBoss;
import l1j.server.server.model.world.instance.dungeon.tower.DominanceDataLoader;

/** Owns the existing Dominance calendar, leaving encounter execution to the floor. */
public final class CReservationNPCSpawnTimer extends CEvent {
    private static final Logger LOG = Logger.getLogger(CReservationNPCSpawnTimer.class.getName());
    private static final String ID = "dominance-boss-calendar";
    private final ZoneId zone = ZoneId.systemDefault();
    private final NavigableMap<Integer, List<DominanceBoss>> minutes = new TreeMap<>();
    private static final long RETRY_MS = 1_000L;
    private record Due(long at, List<DominanceBoss> bosses) {}
    private record Target(int floor, int npcId, int mapId, int x, int y) {
        static Target of(DominanceBoss boss) {
            return new Target(boss.getBossNum(), boss.getNpcId(), boss.getMapId(), boss.getMapX(), boss.getMapY());
        }
    }

    private Due next;
    private long evaluatedThrough = Long.MIN_VALUE;
    private final Map<Target, Attempt> outstanding = new ConcurrentHashMap<>();

    private CReservationNPCSpawnTimer(List<DominanceBoss> rows) {
        super(ID, Type.ET_SPAWN, true);
        for (DominanceBoss boss : rows) {
            if (boss.getBossTime() == null) continue;
            if (boss.getBossNum() < 1 || boss.getBossNum() > 11)
                throw new IllegalArgumentException("Invalid Dominance floor: " + boss.getBossNum());
            for (int[] time : boss.getBossTime()) {
                if (time[0] < 0 || time[0] > 23 || time[1] < 0 || time[1] > 59)
                    throw new IllegalArgumentException("Invalid Dominance boss time: " + boss.getBossNum());
                var due = minutes.computeIfAbsent(time[0] * 60 + time[1], ignored -> new ArrayList<>());
                if (!due.contains(boss)) due.add(boss);
            }
        }
    }

    public static void Start() { ReloadSchedule(DominanceDataLoader.getList(), () -> {}); }

    public static boolean ReloadSchedule(List<DominanceBoss> rows, Runnable publish) {
        final var event = new CReservationNPCSpawnTimer(rows);
        return CEventManager.getInstance().ReloadAll(ID, event.minutes.isEmpty() ? List.of() : List.of(event), publish);
    }

    @Override protected long Init(long now) {
        if (next == null)
            next = nextOpening(Math.max(now - Math.floorMod(now, 60_000L), evaluatedThrough + 1L));
        return outstanding.isEmpty() ? next.at() : Math.min(now, next.at());
    }

    @Override protected void Reload(CEvent previous) {
        final var old = (CReservationNPCSpawnTimer) previous;
        evaluatedThrough = old.evaluatedThrough;
        if (old.next != null && old.next.at() <= System.currentTimeMillis()) {
            final Due sameSlot = nextOpening(old.next.at());
            if (sameSlot.at() == old.next.at()) next = sameSlot;
        }
        for (var entry : old.outstanding.entrySet()) {
            final Attempt attempt = entry.getValue();
            final Due due = nextOpening(attempt.at);
            if (due.at() == attempt.at && due.bosses().stream().anyMatch(boss -> Target.of(boss).equals(entry.getKey())))
                outstanding.put(entry.getKey(), attempt);
        }
    }

    @Override protected void ReplacedBy(CEvent replacement) {
        final var next = (CReservationNPCSpawnTimer) replacement;
        for (var entry : outstanding.entrySet()) {
            if (next.outstanding.get(entry.getKey()) != entry.getValue()) entry.getValue().Cancel();
        }
        outstanding.clear();
    }

    @Override protected void Stop() {
        for (Attempt attempt : outstanding.values()) attempt.Cancel();
        outstanding.clear();
        next = null;
    }

    @Override protected long DoTickAction(long now) {
        outstanding.values().removeIf(Attempt::IsComplete);
        if (next.at() <= now) {
            final Due due = next;
            for (DominanceBoss boss : due.bosses())
                outstanding.computeIfAbsent(Target.of(boss), ignored -> new Attempt(due.at(), boss));
            // Keep each accepted due's targets until actual publication. For
            // untouched windows retain the existing policy of skipping missed minutes.
            evaluatedThrough = due.at();
            next = nextOpening(Math.max(now + 1L, due.at() + 1L));
        }
        for (Attempt attempt : outstanding.values()) attempt.Dispatch();
        return outstanding.isEmpty() ? next.at() : Math.min(next.at(), now + RETRY_MS);
    }

    private Due nextOpening(long atOrAfter) {
        final var day = Instant.ofEpochMilli(atOrAfter).atZone(zone).toLocalDate();
        for (int offset = 0; offset <= 1; offset++) {
            final var date = day.plusDays(offset);
            long first = Long.MAX_VALUE;
            final var bosses = new ArrayList<DominanceBoss>();
            for (var entry : minutes.entrySet()) {
                final int minute = entry.getKey();
                final long target = date.atTime(minute / 60, minute % 60).atZone(zone).toInstant().toEpochMilli();
                if (target < atOrAfter || target > first) continue;
                if (target < first) {
                    first = target;
                    bosses.clear();
                }
                for (DominanceBoss boss : entry.getValue()) {
                    if (!bosses.contains(boss)) bosses.add(boss);
                }
            }
            if (!bosses.isEmpty()) return new Due(first, bosses);
        }
        throw new IllegalStateException("No future Dominance boss date");
    }

    static final class Attempt {
        private final long at;
        private final DominanceBoss boss;
        private final Target target;
        private Future<?> encounter;
        private L1Map terrain;
        private long retryAt;
        private int failures;
        private boolean queued;
        private volatile boolean published;
        private boolean cancelled;
        private boolean announced;

        Attempt(long at, DominanceBoss boss) {
            this.at = at;
            this.boss = boss;
            target = Target.of(boss);
        }

        boolean IsComplete() { return published; }

        synchronized void Dispatch() {
            if (published || cancelled || queued || (encounter != null && !encounter.isDone())
                    || (failures != 0 && System.nanoTime() - retryAt < 0)) return;
            queued = true;
            if (!CInstanceWork.tryExecute(this::Start)) queued = false;
        }

        private synchronized void Start() {
            queued = false;
            if (published || cancelled || !IsCurrent()) return;
            try {
                final var map = L1WorldMap.getInstance().findMap(boss.getMapId());
                if (map == null) throw new IllegalStateException("Missing Dominance map " + boss.getMapId());
                terrain = map;
                if (CDominanceSpawn.HasLiveBoss(boss.getNpcId(), map)) {
                    published = true;
                    return;
                }
                final int floor = boss.getBossNum();
                if (floor == 11) {
                    encounter = new DominanceFloorLv11(boss.getNpcId(), boss.getMapX(), boss.getMapY(),
                            boss.getMapId()).Start(this);
                } else {
                    encounter = new CDominanceFloor(this, floor).Start();
                }
                announce();
            } catch (RuntimeException failure) {
                failures++;
                retryAt = System.nanoTime() + TimeUnit.SECONDS.toNanos(1L << Math.min(failures - 1, 4));
                LOG.log(Level.WARNING, "Dominance encounter dispatch failed: " + boss.getBossNum(), failure);
            }
        }

        synchronized L1NpcInstance Publish(int action) {
            if (cancelled || published || !IsCurrent()) return null;
            final var npc = CDominanceSpawn.Publish(boss.getNpcId(), boss.getMapX(), boss.getMapY(),
                    Terrain(), 0, action, true);
            published = true;
            return npc;
        }

        synchronized L1Map Terrain() {
            if (cancelled || Thread.currentThread().isInterrupted() || !IsCurrent()
                    || L1WorldMap.getInstance().findMap(boss.getMapId()) != terrain)
                throw new IllegalStateException("Dominance encounter terrain retired: " + boss.getMapId());
            return terrain;
        }

        private boolean IsCurrent() {
            return CEventManager.getInstance().GetEvent(ID) instanceof CReservationNPCSpawnTimer current
                    && current.outstanding.get(target) == this;
        }

        synchronized void Cancel() {
            if (published) return;
            cancelled = true;
            if (encounter != null) encounter.cancel(true);
        }

        private void announce() {
            if (announced || Config.STANDBY_SERVER) return;
            announced = true;
            if (boss.isMentuse()) {
                SC_SystemMessage.broadcast(boss.getMent());
                SC_PacketBox.broadcastGreen(boss.getMent());
            }
            if (boss.isAllEffect() && boss.getEffectNum() > 0)
                CSharedBroadcast.sendWrittenAllPlayableBestEffort(SC_DisplayEffect.nativeWriter(boss.getEffectNum()));
        }
    }
}
