package l1j.server.server.model.map;

import java.io.IOException;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReferenceArray;

import it.unimi.dsi.fastutil.ints.IntOpenHashSet;

import l1j.server.MapReader;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.world.trap.CWorldTrapDB;

public class L1WorldMap {
	private static final class Holder {
		private static final L1WorldMap INSTANCE = new L1WorldMap();
	}
    private static final int PAGE_SHIFT = 8;
    private static final int PAGE_SIZE = 1 << PAGE_SHIFT;
    private final AtomicReferenceArray<AtomicReferenceArray<L1Map>> maps =
            new AtomicReferenceArray<>((Short.MAX_VALUE >>> PAGE_SHIFT) + 1);
    private final Map<Integer, L1Map> extendedMaps = new ConcurrentHashMap<>();
    // Present from reservation until retirement. Protects new zones even from
    // older callers whose removal API carries only a numeric map ID.
    private final IntOpenHashSet zoneIds = new IntOpenHashSet();

	public static L1WorldMap getInstance() {
		return Holder.INSTANCE;
	}

    private L1WorldMap() {
        this(MapReader.getDefaultReader());
    }

    L1WorldMap(MapReader reader) {
        try {
            final Map<Integer, L1Map> maps = reader.read();
            if (maps == null) throw new IllegalStateException("Map reader returned no world map data");
            loadMaps(maps);
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to load world maps", failure);
        }
    }

    L1WorldMap(Map<Integer, L1Map> initialMaps) {
        loadMaps(initialMaps);
    }

    private void loadMaps(Map<Integer, L1Map> initialMaps) {
        initialMaps.forEach((id, terrain) -> replaceMap(id, Objects.requireNonNull(terrain)));
    }

    public L1Map getMap(short mapId) {
        final L1Map map = findMap(mapId);
        return map == null ? L1Map.newNull() : map;
    }

    public L1Map findMap(int mapId) {
        if (mapId < 0 || mapId > Short.MAX_VALUE) return extendedMaps.get(mapId);
        final var page = maps.get(mapId >>> PAGE_SHIFT);
        return page == null ? null : page.get(mapId & (PAGE_SIZE - 1));
    }

    /** Writers hold zoneIds after construction. Readers need only the published map slot. */
    private L1Map replaceMap(int mapId, L1Map terrain) {
        if (mapId < 0 || mapId > Short.MAX_VALUE)
            return terrain == null ? extendedMaps.remove(mapId) : extendedMaps.put(mapId, terrain);
        final int index = mapId >>> PAGE_SHIFT;
        var page = maps.get(index);
        if (page == null) {
            if (terrain == null) return null;
            page = new AtomicReferenceArray<>(PAGE_SIZE);
            maps.set(index, page);
        }
        return page.getAndSet(mapId & (PAGE_SIZE - 1), terrain);
    }

    /** The instance owner is reserved before borrowing. Wait for any legacy
     * writer that passed its owner check before that reservation. */
    public L1Map findMapForZoneBorrow(int mapId) {
        synchronized (zoneIds) {
            return findMap(mapId);
        }
    }

    /** Reserve a free ID, then copy terrain outside the publication monitor. */
    public L1Map tryCloneMap(int templateId, int instanceId) {
        if (instanceId < 0 || instanceId > Short.MAX_VALUE)
            throw new IllegalArgumentException("Instance map ID outside protocol range: " + instanceId);
        final L1Map source = requireMap(templateId);
        synchronized (zoneIds) {
            if (findMap(instanceId) != null || !zoneIds.add(instanceId)) return null;
        }

        boolean published = false;
        try {
            final L1Map clone = source.copyMap(instanceId);
            if (clone == null || clone == source || clone.getId() != instanceId)
                throw new IllegalStateException("Invalid copy of map " + templateId);
            synchronized (zoneIds) {
                replaceMap(instanceId, clone);
                published = true;
            }
            return clone;
        } finally {
            if (!published) {
                synchronized (zoneIds) { zoneIds.remove(instanceId); }
            }
        }
    }

    /** Retire only this generation of a zone created with tryCloneMap. */
    public boolean removeMap(L1Map expected) {
        if (expected == null) return false;
        final int id = expected.getId();
        synchronized (zoneIds) {
            if (!zoneIds.contains(id) || findMap(id) != expected) return false;
            replaceMap(id, null);
            // Unpublish the old terrain before detaching its occupancy. A
            // lazy lookup may now fail, but cannot recreate the old state.
            retireOccupancy(expected);
            zoneIds.remove(id);
        }
        CWorldTrapDB.retireTerrain(expected);
        return true;
    }

    private L1Map requireMap(int mapId) {
        final L1Map map = findMap(mapId);
        if (map == null) throw new IllegalArgumentException("Unknown map template: " + mapId);
        return map;
    }

    public void cloneMap(int targetId, int newId) {
        cloneMapAndGet(targetId, newId);
    }

    public L1Map cloneMapAndGet(int targetId, int newId) {
        final L1Map copy = requireMap(targetId).copyMap(newId);
        addMap(copy);
        return copy;
    }

    public void addMap(L1Map map) {
        final int id = map.getId();
        final L1Map previous;
        synchronized (zoneIds) {
            if ((zoneIds.contains(id) || CInstantZoneManager.destination(id) != null) && findMap(id) != map)
                throw new IllegalStateException("Map ID belongs to an instance zone: " + id);
            previous = replaceMap(id, map);
            if (previous != map) retireOccupancy(previous);
        }
        if (previous != null && previous != map) CWorldTrapDB.retireTerrain(previous);
    }

    public void removeMap(int mapId) {
        final L1Map previous;
        synchronized (zoneIds) {
            if (zoneIds.contains(mapId) || CInstantZoneManager.destination(mapId) != null) return;
            previous = replaceMap(mapId, null);
            retireOccupancy(previous);
        }
        if (previous != null) CWorldTrapDB.retireTerrain(previous);
    }

    private static void retireOccupancy(L1Map map) {
        if (map != null) WorldCollisionHash.getInstance().retireMap(map);
    }
}
