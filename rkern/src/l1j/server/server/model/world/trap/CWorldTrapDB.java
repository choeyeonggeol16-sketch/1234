package l1j.server.server.model.world.trap;

import java.sql.SQLException;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Location;
import l1j.server.server.model.L1Object;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.types.Point;

public class CWorldTrapDB {
    private static final Logger LOG = Logger.getLogger(CWorldTrapDB.class.getName());
    private static volatile CWorldTrapDB instance;

    // Null values are armed traps or bases. Non-null values own a cooldown.
    private final IdentityHashMap<CWorldTrap, Respawn> traps = new IdentityHashMap<>();
    private final IdentityHashMap<L1Map, Integer> trapCounts = new IdentityHashMap<>();
    private volatile Set<L1Map> trapMaps = Set.of();
    private volatile ArrayDeque<Respawn> rejected;
    private volatile boolean stopped;
    private TrapSet snapshot;

    private record Placement(int id, int template, L1Map terrain, int x, int y,
            int radiusX, int radiusY, int count, int span) {}

    private record TrapSet(Map<Integer, CWorldTrapInfo> definitions, List<Placement> placements) {}

    // One statement also keeps the legacy MyISAM spawn table in the same read
    // boundary as the InnoDB definitions. The unmatched branch detects orphans.
    private static final String LOAD_SQL = """
            SELECT t.*, s.id AS spawn_id, s.mapId, s.locX, s.locY, s.locRndX, s.locRndY, s.count, s.span
            FROM trap t LEFT JOIN spawnlist_trap s ON s.trapId=t.id
            UNION ALL
            SELECT t.*, s.id AS spawn_id, s.mapId, s.locX, s.locY, s.locRndX, s.locRndY, s.count, s.span
            FROM spawnlist_trap s LEFT JOIN trap t ON s.trapId=t.id
            WHERE t.id IS NULL
            ORDER BY spawn_id, id
            """;

    public static CWorldTrapDB getInstance() {
        if (instance == null) {
            synchronized (CWorldTrapDB.class) {
                if (instance == null && !Reload()) instance = new CWorldTrapDB();
            }
        }
        return instance;
    }

    public static synchronized boolean Reload() {
        final Map<Integer, CWorldTrapInfo> definitions = new HashMap<>();
        final Map<Integer, CTrap> effects = new HashMap<>();
        final List<Placement> placements = new ArrayList<>();
        final Set<Integer> spawnIds = new HashSet<>();
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var statement = connection.prepareStatement(LOAD_SQL);
                var rows = statement.executeQuery()) {
            while (rows.next()) {
                final int id = rows.getInt("id");
                if (rows.wasNull()) throw invalid("Missing definition for placement " + rows.getInt("spawn_id"));
                if (!definitions.containsKey(id)) {
                    CWorldTrapInfo info = CWorldTrapInfo.read(rows, id);
                    definitions.put(id, info);
                    effects.put(id, createEffect(info));
                }
                final int spawnId = rows.getInt("spawn_id");
                if (rows.wasNull()) continue;
                final int mapId = rows.getInt("mapId");
                final L1Map terrain = L1WorldMap.getInstance().findMap(mapId);
                final int x = rows.getInt("locX"), y = rows.getInt("locY");
                final int radiusX = rows.getInt("locRndX"), radiusY = rows.getInt("locRndY");
                final int count = rows.getInt("count"), span = rows.getInt("span");
                if (spawnId <= 0 || !spawnIds.add(spawnId) || terrain == null || terrain.isNull() || !terrain.isInMap(x, y)
                        || radiusX < 0 || radiusX > 65535 || radiusY < 0 || radiusY > 65535
                        || count < 0 || count > 10000 || span < 0)
                    throw invalid("Invalid placement " + spawnId + " on map " + mapId);
                placements.add(new Placement(spawnId, id, terrain, x, y, radiusX, radiusY, count, span));
            }

        } catch (SQLException | IllegalArgumentException error) {
            LOG.log(Level.WARNING, "World trap reload rejected", error);
            return false;
        }

        final TrapSet loaded = new TrapSet(Map.copyOf(definitions), List.copyOf(placements));
        final CWorldTrapDB old = instance;
        if (old != null && loaded.equals(old.snapshot)) return true;

        final CWorldTrapDB replacement = new CWorldTrapDB();
        try {
            for (Placement spawn : placements) {
                final L1Location location = new L1Location(spawn.x(), spawn.y(), spawn.terrain());
                final Point radius = new Point(spawn.radiusX(), spawn.radiusY());
                for (int i = 0; i < spawn.count(); i++)
                    replacement.stage(new CWorldTrap(IdFactory.getInstance().nextId(), effects.get(spawn.template()),
                            location, radius, spawn.span()));
                replacement.stage(new CWorldTrap(IdFactory.getInstance().nextId(), location));
            }
        } catch (RuntimeException error) {
            replacement.stop();
            LOG.log(Level.WARNING, "Could not stage world traps", error);
            return false;
        }

        replacement.snapshot = loaded;
        if (old != null) old.stop();
        replacement.traps.keySet().forEach(CWorldTrap::enableTrap);
        instance = replacement;
        return true;
    }

    private void stage(CWorldTrap trap) {
        if (!publishTrap(trap, false)) throw invalid("Terrain changed or trap could not be registered: " + trap.getId());
    }

    private static IllegalArgumentException invalid(String reason) {
        return new IllegalArgumentException(reason);
    }

    private static CTrap createEffect(CWorldTrapInfo info) {
        if (info.id() <= 0 || info.gfxId() < 0) throw invalid("Invalid trap definition " + info.id());
        return switch (info.type()) {
            case "L1DamageTrap", "L1HealingTrap", "L1PetRaceTrap" -> {
                if (info.dice() < 0 || info.diceCount() < 0) throw invalid("Invalid dice for trap " + info.id());
                yield switch (info.type()) {
                    case "L1DamageTrap" -> new L1DamageTrap(info);
                    case "L1HealingTrap" -> new L1HealingTrap(info);
                    default -> new L1PetRaceTrap(info);
                };
            }
            case "L1PoisonTrap" -> {
                if (!Set.of("d", "s", "p").contains(info.poisonType()) || info.poisonDelay() < 0
                        || info.poisonTime() < 0 || info.poisonDamage() < 0)
                    throw invalid("Invalid poison for trap " + info.id());
                yield new L1PoisonTrap(info);
            }
            case "L1MonsterTrap" -> {
                if (info.monsterCount() <= 0 || CObjectDB.GetNPC(info.monsterNpcId()) == null)
                    throw invalid("Invalid NPC for trap " + info.id() + ": " + info.monsterNpcId());
                yield new L1MonsterTrap(info);
            }
            case "L1SkillTrap" -> {
                if (info.skillTimeSeconds() < 0 || CSkillDB.getInstance().getTemplate(info.skillId()) == null)
                    throw invalid("Invalid skill for trap " + info.id() + ": " + info.skillId());
                yield new L1SkillTrap(info);
            }
            case "L1TeleportTrap" -> {
                L1Map destination = L1WorldMap.getInstance().findMap(info.teleportMapId());
                if (destination == null || destination.isNull()
                        || !destination.isInMap(info.teleportX(), info.teleportY()))
                    throw invalid("Invalid teleport destination for trap " + info.id());
                yield new L1TeleportTrap(info);
            }
            default -> throw invalid("Unknown type for trap " + info.id() + ": " + info.type());
        };
    }

    public static synchronized void retireTerrain(L1Map terrain) {
        CWorldTrapDB current = instance;
        if (current == null) return;
        final List<CWorldTrap> retired = new ArrayList<>();
        synchronized (current) {
            for (CWorldTrap trap : current.traps.keySet()) {
                if (trap.getMap() == terrain) retired.add(trap);
            }
        }
        if (!retired.isEmpty()) {
            current.snapshot = null;
            retired.forEach(current::removeTrap);
        }
    }

    private void stop() {
        final List<CWorldTrap> retired;
        synchronized (this) {
            stopped = true;
            retired = new ArrayList<>(traps.keySet());
        }
        retired.forEach(this::removeTrap);
    }

    public void addTrap(CWorldTrap trap) {
        publishTrap(trap, true);
    }

    private boolean publishTrap(CWorldTrap trap, boolean armed) {
        synchronized (trap) {
            synchronized (this) {
                if (stopped || traps.containsKey(trap) || !currentTerrain(trap.getMap())) return false;
                trap.disableTrap();
                traps.put(trap, null);
                if (trap.isTriggerable() && trapCounts.merge(trap.getMap(), 1, Integer::sum) == 1)
                    trapMaps = Set.copyOf(trapCounts.keySet());
            }
            try {
                CWorld.getInstance().addVisibleObject(trap);
                if (trap.isPublishedIn(trap.getMap()) && currentTerrain(trap.getMap())) {
                    if (armed) trap.enableTrap();
                    return true;
                }
            } catch (RuntimeException error) {
                removeTrap(trap);
                throw error;
            }
            removeTrap(trap);
            return false;
        }
    }

    public void removeTrap(CWorldTrap trap) {
        synchronized (trap) {
            synchronized (this) {
                if (!traps.containsKey(trap)) return;
                Respawn cooldown = traps.remove(trap);
                if (trap.isTriggerable()
                        && trapCounts.computeIfPresent(trap.getMap(), (map, count) -> count == 1 ? null : count - 1) == null)
                    trapMaps = Set.copyOf(trapCounts.keySet());
                if (cooldown != null) cooldown.cancel();
                trap.disableTrap();
            }
            CWorld.getInstance().removeVisibleObject(trap);
        }
        trap.clearViewers();
    }

    public void resetAllTraps() {
        final List<CWorldTrap> snapshot;
        synchronized (this) {
            if (stopped) return;
            snapshot = new ArrayList<>(traps.keySet());
        }
        for (CWorldTrap trap : snapshot) {
            if (!trap.isTriggerable()) continue;
            final Respawn reset;
            synchronized (this) {
                if (stopped || !traps.containsKey(trap)) continue;
                Respawn previous = traps.get(trap);
                if (previous != null && previous.applying) {
                    previous.reset = true;
                    continue;
                }
                if (previous != null) previous.cancel();
                reset = new Respawn(trap);
                reset.applying = true;
                reset.reset = true;
                traps.put(trap, reset);
                trap.disableTrap();
            }
            try {
                trap.clearViewers();
            } finally {
                reset.finishEffect();
            }
        }
    }

    public void onPlayerMoved(L1PcInstance player) {
        if (stopped) return;
        L1Map map = player.getMap();
        if (!trapMaps.contains(map)) return;
        int x = player.getX(), y = player.getY();
        CWorldTrap trap;
        while ((trap = CWorld.getInstance().getClusterGrid().findArmedTrapAt(map, x, y)) != null) {
            if (trigger(player, trap, map, x, y, false) || stopped
                    || trap.isEnable() || player.getMap() != map
                    || player.getX() != x || player.getY() != y) return;
        }
    }

    public void OnDetected(L1PcInstance caster) {
        if (stopped) return;
        L1Map map = caster.getMap();
        if (!trapMaps.contains(map)) return;
        int x = caster.getX(), y = caster.getY();
        for (L1Object candidate : CWorld.getInstance().getVisibleObjects(caster)) {
            if (candidate instanceof CWorldTrap trap && trap.isDetectionable())
                trigger(caster, trap, map, x, y, true);
        }
    }

    private boolean trigger(L1PcInstance player, CWorldTrap trap, L1Map map, int x, int y, boolean detection) {
        final Respawn cooldown;
        synchronized (this) {
            if (stopped || !trap.isEnable() || !traps.containsKey(trap) || traps.get(trap) != null
                    || player.getMap() != map || player.getX() != x || player.getY() != y
                    || !trap.isPublishedIn(map) || !currentTerrain(map)
                    || (detection ? !player.getLocation().isInScreen(trap.getLocation())
                            : trap.getX() != x || trap.getY() != y)) return false;
            cooldown = new Respawn(trap);
            cooldown.applying = true;
            traps.put(trap, cooldown);
            trap.disableTrap();
        }
        try {
            // A retired generation cannot start a new effect. An effect that
            // has started runs to completion on the player's existing owner.
            synchronized (this) {
                if (stopped || traps.get(trap) != cooldown || !currentTerrain(map)
                        || !trap.isPublishedIn(map) || player.getMap() != map
                        || player.getX() != x || player.getY() != y) return false;
            }
            if (detection) trap.OnDetected(player);
            else trap.Activate(player);
        } catch (RuntimeException error) {
            LOG.log(Level.WARNING, "World trap effect failed for " + trap.getId(), error);
        } finally {
            try {
                trap.clearViewers();
            } finally {
                cooldown.finishEffect();
            }
        }
        return true;
    }

    /** Existing world maintenance retries a bounded number of refused timer admissions. */
    public static void retryRespawns() {
        CWorldTrapDB current = instance;
        if (current == null || current.rejected == null) return;
        synchronized (current) {
            var queue = current.rejected;
            if (current.stopped || queue == null) return;
            int budget = Math.min(32, queue.size());
            while (budget-- > 0) {
                Respawn next = queue.removeFirst();
                next.retryQueued = false;
                if (current.traps.get(next.trap) == next) next.schedule();
            }
            if (queue.isEmpty()) current.rejected = null;
        }
    }

    private static boolean currentTerrain(L1Map map) {
        return !map.isNull() && L1WorldMap.getInstance().findMap(map.getId()) == map;
    }

    private final class Respawn implements Runnable {
        private final CWorldTrap trap;
        private CServerTimer timer;
        private long deadline;
        private boolean applying;
        private boolean reset;
        private boolean retryQueued;
        private int relocationFailures;

        private Respawn(CWorldTrap trap) {
            this.trap = trap;
        }

        private void finishEffect() {
            synchronized (CWorldTrapDB.this) {
                if (stopped || traps.get(trap) != this) return;
                applying = false;
                if (!reset) {
                    deadline = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(Math.max(0, trap.getSpan()));
                    schedule();
                    return;
                }
            }
            run();
        }

        private void schedule() {
            long delay = TimeUnit.NANOSECONDS.toMillis(deadline - System.nanoTime());
            try {
                timer = CWorldWork.schedule(this, Math.max(1L, delay), this::retry);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Trap timer registration failed for " + trap.getId(), failure);
            }
            if (timer == null) retry();
        }

        private void retry() {
            synchronized (CWorldTrapDB.this) {
                if (stopped || traps.get(trap) != this || retryQueued) return;
                timer = null;
                if (rejected == null) rejected = new ArrayDeque<>();
                rejected.addLast(this);
                retryQueued = true;
            }
        }

        private void cancel() {
            if (timer != null) timer.cancel();
            timer = null;
            if (retryQueued) {
                rejected.remove(this);
                retryQueued = false;
                if (rejected.isEmpty()) rejected = null;
            }
        }

        @Override
        public void run() {
            synchronized (trap) {
                synchronized (CWorldTrapDB.this) {
                    if (stopped || traps.get(trap) != this) return;
                    timer = null;
                    if (currentTerrain(trap.getMap())) {
                        try {
                            if (trap.resetPublishedLocation()) {
                                traps.put(trap, null);
                                trap.enableTrap();
                                return;
                            }
                        } catch (RuntimeException error) {
                            LOG.log(Level.WARNING, "Could not relocate trap " + trap.getId(), error);
                        }
                        if (++relocationFailures < 8) {
                            retry();
                            return;
                        }
                        LOG.warning("Retiring unpublished trap " + trap.getId());
                    }
                }
                removeTrap(trap);
            }
        }
    }
}
