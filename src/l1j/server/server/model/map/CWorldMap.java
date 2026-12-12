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

public class CWorldMap {
	private static final class Holder {
		private static final CWorldMap INSTANCE = new CWorldMap();
	}
    private static final int PAGE_SHIFT = 8;
    private static final int PAGE_SIZE = 1 << PAGE_SHIFT;
    private final AtomicReferenceArray<AtomicReferenceArray<CMap>> maps =
            new AtomicReferenceArray<>((Short.MAX_VALUE >>> PAGE_SHIFT) + 1);
    private final Map<Integer, CMap> extendedMaps = new ConcurrentHashMap<>();
    // Present from reservation until retirement. Protects new zones even from
    // older callers whose removal API carries only a numeric map ID.
    private final IntOpenHashSet zoneIds = new IntOpenHashSet();

	public static CWorldMap getInstance() {
		return Holder.INSTANCE;
	}

    private CWorldMap() {
        this(MapReader.getDefaultReader());
    }

    CWorldMap(MapReader reader) {
        try {
            final Map<Integer, CMap> maps = reader.read();
            if (maps == null) throw new IllegalStateException("Map reader returned no world map data");
            loadMaps(maps);
        } catch (IOException failure) {
            throw new IllegalStateException("Failed to load world maps", failure);
        }
    }

    CWorldMap(Map<Integer, CMap> initialMaps) {
        loadMaps(initialMaps);
    }

    private void loadMaps(Map<Integer, CMap> initialMaps) {
        initialMaps.forEach((id, terrain) -> replaceMap(id, Objects.requireNonNull(terrain)));
    }

    public CMap getMap(short mapId) {
        final CMap map = findMap(mapId);
        return map == null ? CMap.newNull() : map;
    }

    public CMap findMap(int mapId) {
        if (mapId < 0 || mapId > Short.MAX_VALUE) return extendedMaps.get(mapId);
        final var page = maps.get(mapId >>> PAGE_SHIFT);
        return page == null ? null : page.get(mapId & (PAGE_SIZE - 1));
    }

    /** Writers hold zoneIds after construction. Readers need only the published map slot. */
    private CMap replaceMap(int mapId, CMap terrain) {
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
    public CMap findMapForZoneBorrow(int mapId) {
        synchronized (zoneIds) {
            return findMap(mapId);
        }
    }

    /** Reserve a free ID, then copy terrain outside the publication monitor. */
    public CMap tryCloneMap(int templateId, int instanceId) {
        if (instanceId < 0 || instanceId > Short.MAX_VALUE)
            throw new IllegalArgumentException("Instance map ID outside protocol range: " + instanceId);
        final CMap source = requireMap(templateId);
        synchronized (zoneIds) {
            if (findMap(instanceId) != null || !zoneIds.add(instanceId)) return null;
        }

        boolean published = false;
        try {
            final CMap clone = source.copyMap(instanceId);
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
    public boolean removeMap(CMap expected) {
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

    private CMap requireMap(int mapId) {
        final CMap map = findMap(mapId);
        if (map == null) throw new IllegalArgumentException("Unknown map template: " + mapId);
        return map;
    }

    public void cloneMap(int targetId, int newId) {
        cloneMapAndGet(targetId, newId);
    }

    public CMap cloneMapAndGet(int targetId, int newId) {
        final CMap copy = requireMap(targetId).copyMap(newId);
        addMap(copy);
        return copy;
    }

    public void addMap(CMap map) {
        final int id = map.getId();
        final CMap previous;
        synchronized (zoneIds) {
            if ((zoneIds.contains(id) || CInstantZoneManager.destination(id) != null) && findMap(id) != map)
                throw new IllegalStateException("Map ID belongs to an instance zone: " + id);
            previous = replaceMap(id, map);
            if (previous != map) retireOccupancy(previous);
        }
        if (previous != null && previous != map) CWorldTrapDB.retireTerrain(previous);
    }

    public void removeMap(int mapId) {
        final CMap previous;
        synchronized (zoneIds) {
            if (zoneIds.contains(mapId) || CInstantZoneManager.destination(mapId) != null) return;
            previous = replaceMap(mapId, null);
            retireOccupancy(previous);
        }
        if (previous != null) CWorldTrapDB.retireTerrain(previous);
    }

    private static void retireOccupancy(CMap map) {
        if (map != null) WorldCollisionHash.getInstance().retireMap(map);
    }
}
