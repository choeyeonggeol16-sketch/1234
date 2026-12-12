package l1j.server.server.model;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicReferenceArray;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;

/** Map-wide membership. The cell index independently serves bounded spatial queries. */
final class CWorldMapObjects {
    private static final int PAGE_BITS = 8;
    private static final int PAGE_SIZE = 1 << PAGE_BITS;
    private final AtomicReferenceArray<AtomicReferenceArray<MapMembers>> pages =
            new AtomicReferenceArray<>((CWorld.MAX_MAP_ID >>> PAGE_BITS) + 1);
    // Some traps and items enter before receiving a factory registration; their IDs
    // must still retire across maps on replacement. Tile inventories are local to a map.
    private final CIntRegistry<CWorldObject> mapOnly = new CIntRegistry<>();
    private final BitSet configured = new BitSet();
    private final CObjectFactory identities;

    private static final class MapMembers {
        final CIntRegistry<CWorldObject> objects = new CIntRegistry<>();
        volatile CIntRegistry<User> players;

        // The actor's factory ID stripe serializes changes to this identity across both
        // registries. Never nest their shared radix write stripes.
        void addPlayer(User pc) {
            var roster = players;
            if (roster == null) {
                synchronized (this) {
                    roster = players;
                    if (roster == null) players = roster = new CIntRegistry<>();
                }
            }
            roster.put(pc.getId(), pc);
        }

        void removePlayer(User pc) {
            var roster = players;
            if (roster != null) roster.remove(pc.getId(), pc);
        }
    }

    private boolean containsPlayer(MapMembers members, User pc, CMap terrain) {
        int id = pc.getId();
        // The factory installs a replacement before it can lock and retire the old actor.
        return LocalWorldMap.publishedTerrain(pc) == terrain && members.objects.get(id) == pc
                && identities.find(id) == pc;
    }

    CWorldMapObjects(Iterable<Integer> configuredMaps, CObjectFactory identities) {
        this.identities = identities;
        for (int id : configuredMaps) {
            if (valid(id)) configured.set(id);
        }
    }

    private static boolean valid(int id) {
        return id >= 0 && id <= CWorld.MAX_MAP_ID;
    }

    private MapMembers slot(int mapId, boolean create) {
        if (!valid(mapId)) return null;
        int pageIndex = mapId >>> PAGE_BITS;
        var page = pages.get(pageIndex);
        if (page == null) {
            if (!create) return null;
            var candidate = new AtomicReferenceArray<MapMembers>(PAGE_SIZE);
            page = pages.compareAndExchange(pageIndex, null, candidate);
            if (page == null) page = candidate;
        }
        int slot = mapId & (PAGE_SIZE - 1);
        var members = page.get(slot);
        if (members == null && create) {
            var candidate = new MapMembers();
            members = page.compareAndExchange(slot, null, candidate);
            if (members == null) members = candidate;
        }
        return members;
    }

    CIntRegistry<CWorldObject> registry(int mapId, boolean create) {
        final var members = slot(mapId, create);
        return members == null ? null : members.objects;
    }

    List<User> players(int mapId, CMap terrain) {
        final var members = slot(mapId, false);
        final var roster = members == null ? null : members.players;
        if (roster == null || roster.isEmpty()) return new ArrayList<>();
        if (terrain == null) terrain = CWorldMap.getInstance().findMap(mapId);
        var result = new ArrayList<User>(roster.size());
        if (terrain != null) {
            for (User pc : roster.values()) {
                if (containsPlayer(members, pc, terrain)) result.add(pc);
            }
        }
        return result;
    }

    boolean hasOtherPlayer(CMap terrain, User except) {
        final var members = slot(terrain.getId(), false);
        final var roster = members == null ? null : members.players;
        if (roster != null && !roster.isEmpty()) {
            for (User pc : roster.values()) {
                if (pc != except && containsPlayer(members, pc, terrain)) return true;
            }
        }
        return false;
    }

    CIntRegistry<CWorldObject> legacyRegistry(int mapId) {
        return registry(mapId, valid(mapId) && configured.get(mapId));
    }

    Collection<CWorldObject> members(int mapId) {
        var map = registry(mapId, false);
        return map == null ? List.of() : map.values();
    }

    boolean remove(CWorldObject object, int mapId) {
        final var members = slot(mapId, false);
        if (members == null || !members.objects.remove(object.getId(), object)) return false;
        if (object instanceof User pc) members.removePlayer(pc);
        return true;
    }

    CWorldObject mapOnlyOwner(int id) {
        return mapOnly.get(id);
    }

    /** All map-only owner changes are made under the same factory page as registration. */
    void rememberMapOnly(CWorldObject object) {
        mapOnly.put(object.getId(), object);
    }

    void forgetMapOnly(CWorldObject object) {
        if (mapOnly.get(object.getId()) == object) mapOnly.remove(object.getId(), object);
    }

    /** Caller holds the actor monitor; identity-registered actors also hold their factory page. */
    boolean enter(CWorldObject object, boolean canonical) {
        int mapId = object.getMapId();
        if (!LocalWorldMap.isSanePosition(mapId, object.getX(), object.getY())) return false;
        return publish(object, mapId, canonical);
    }

    private boolean publish(CWorldObject object, int mapId, boolean canonical) {
        int previousMap = object.getClusterMapId();
        final var members = slot(mapId, true);
        if (members == null) return false;
        final var map = members.objects;
        int id = object.getId();
        final CWorldObject previous;
        synchronized (map.lockForKey(id)) {
            previous = map.get(id);
            if (previous != null && previous != object && (!canonical || previous instanceof CGroundInventory))
                return false;
            if (previous != object) map.put(id, object);
        }
        if (previous != object) {
            if (object instanceof User pc) members.addPlayer(pc);
            else if (previous instanceof User old) members.removePlayer(old);
        }
        if (previousMap != mapId) remove(object, previousMap);
        return true;
    }

    /** Source membership follows the last published position, even after the actor location has changed. */
    boolean move(CWorldObject object, int mapId, int x, int y) {
        int previousMap = object.getClusterMapId();
        return valid(mapId) && LocalWorldMap.isSanePosition(mapId, x, y)
                && (previousMap == mapId || publish(object, mapId, false));
    }

    boolean canMove(CWorldObject object, int mapId) {
        if (!valid(mapId)) return false;
        if (object.getClusterMapId() == mapId) return true;
        final var members = slot(mapId, false);
        final CWorldObject occupant = members == null ? null : members.objects.get(object.getId());
        return occupant == null || occupant == object;
    }
}
