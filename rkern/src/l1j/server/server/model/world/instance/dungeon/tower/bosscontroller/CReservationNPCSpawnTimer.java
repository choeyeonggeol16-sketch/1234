package l1j.server.server.model.world.instance.dungeon.tower.bosscontroller;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CWorld;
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
    private record Due(long at, List<DominanceBoss> bosses) {}
    private Due next;
    private long dispatched = Long.MIN_VALUE;

    private CReservationNPCSpawnTimer(List<DominanceBoss> rows) {
        super(ID, Type.ET_SPAWN, true);
        for (DominanceBoss boss : rows) {
            if (boss.getBossTime() == null) continue;
            for (int[] time : boss.getBossTime()) {
                if (time[0] < 0 || time[0] > 23 || time[1] < 0 || time[1] > 59)
                    throw new IllegalArgumentException("Invalid Dominance boss time: " + boss.getBossNum());
                var due = minutes.computeIfAbsent(time[0] * 60 + time[1], ignored -> new ArrayList<>());
                if (!due.contains(boss)) due.add(boss);
            }
        }
    }

    public static void Start() {
        final var event = new CReservationNPCSpawnTimer(DominanceDataLoader.getList());
        if (!event.minutes.isEmpty()) CEventManager.getInstance().Reload(event);
    }

    @Override protected long Init(long now) {
        next = nextOpening(Math.max(now - Math.floorMod(now, 60_000L), dispatched + 1L));
        return next.at();
    }

    @Override protected void Reload(CEvent previous) {
        dispatched = ((CReservationNPCSpawnTimer) previous).dispatched;
    }

    @Override protected long DoTickAction(long now) {
        if (next.at() > now) return next.at();
        final Due due = next;
        if (!CInstanceWork.tryExecute(() -> {
            if (CEventManager.getInstance().GetEvent(ID) != this) return;
            for (DominanceBoss boss : due.bosses()) {
                try {
                    if (CWorld.getInstance().getNpcsByTemplateId(boss.getNpcId()).stream()
                            .noneMatch(npc -> npc.getMapId() == boss.getMapId() && !npc.isDead()))
                        spawn(boss);
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Dominance boss dispatch failed: " + boss.getBossNum(), failure);
                }
            }
        })) return now + 1_000L;
        dispatched = due.at();
        next = nextOpening(Math.max(now + 1L, due.at() + 1L));
        return next.at();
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

    private static void spawn(DominanceBoss boss) {
        final int id = boss.getNpcId(), x = boss.getMapX(), y = boss.getMapY(), map = boss.getMapId();
        final boolean announce = boss.isMentuse(), effect = boss.isAllEffect();
        final String text = boss.getMent();
        final int sound = boss.getEffectNum();
        switch (boss.getBossNum()) {
            case 1 -> new DominanceFloorLv1(id, x, y, map, announce, text, effect, sound).Start();
            case 2 -> new DominanceFloorLv2(id, x, y, map, announce, text, effect, sound).Start();
            case 3 -> new DominanceFloorLv3(id, x, y, map, announce, text, effect, sound).Start();
            case 4 -> new DominanceFloorLv4(id, x, y, map, announce, text, effect, sound).Start();
            case 5 -> new DominanceFloorLv5(id, x, y, map, announce, text, effect, sound).Start();
            case 6 -> new DominanceFloorLv6(id, x, y, map, announce, text, effect, sound).Start();
            case 7 -> new DominanceFloorLv7(id, x, y, map, announce, text, effect, sound).Start();
            case 8 -> new DominanceFloorLv8(id, x, y, map, announce, text, effect, sound).Start();
            case 9 -> new DominanceFloorLv9(id, x, y, map, announce, text, effect, sound).Start();
            case 10 -> new DominanceFloorLv10(id, x, y, map, announce, text, effect, sound).Start();
            case 11 -> new DominanceFloorLv11(id, x, y, map, announce, text, effect, sound).Start();
            default -> LOG.warning("Unknown Dominance floor " + boss.getBossNum());
        }
    }
}
