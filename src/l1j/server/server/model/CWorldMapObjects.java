package l1j.server.server.model;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collection;
import java.util.List;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.concurrent.atomic.AtomicReferenceArray;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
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

    private static final int MONSTERS = 0, OTHER_NPCS = 1, ITEMS = 2, TILES = 3;

    private static final class MapMembers {
        final CIntRegistry<CWorldObject> objects = new CIntRegistry<>();
        volatile CIntRegistry<User> players;
        final AtomicIntegerArray counts = new AtomicIntegerArray(4);

        // A single counter per relevant map membership transition. Movement on
        // the same map and all spatial queries bypass this accounting.
        void Record(CWorldObject actor, int delta) {
            if (actor instanceof CItem) counts.getAndAdd(ITEMS, delta);
            else if (actor instanceof CMonster) counts.getAndAdd(MONSTERS, delta);
            else if (actor instanceof CNPC) counts.getAndAdd(OTHER_NPCS, delta);
            else if (actor instanceof CGroundInventory) counts.getAndAdd(TILES, delta);
        }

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

    // Only the highest ten values per dimension are retained during a report.
    // Equal scores keep the lower ID because pages are read in ascending order.
    private static final class TopMaps {
        private static final int LIMIT = 10, STRIDE = 7;
        private final int[] rows = new int[LIMIT * STRIDE];
        private int size;

        void Add(int score, int id, int users, int npcs, int monsters, int items, int tiles) {
            if (score <= 0) return;
            int index = size;
            while (index > 0 && rows[(index - 1) * STRIDE] < score) --index;
            if (index == LIMIT) return;
            if (size < LIMIT) ++size;
            final int pos = index * STRIDE;
            if (index + 1 < size)
                System.arraycopy(rows, pos, rows, pos + STRIDE, (size - index - 1) * STRIDE);
            rows[pos] = score;
            rows[pos + 1] = id;
            rows[pos + 2] = users;
            rows[pos + 3] = npcs;
            rows[pos + 4] = monsters;
            rows[pos + 5] = items;
            rows[pos + 6] = tiles;
        }

        void Report(StringBuilder out, String title) {
            out.append('\n').append(title).append("    맵 / 유저 / 전체 NPC / 몬스터 / 바닥 아이템 / 바닥 칸\n");
            if (size == 0) out.append("해당 맵 없음\n");
            for (int pos = 0; pos < size * STRIDE; pos += STRIDE) {
                out.append("맵 ").append(rows[pos + 1]);
                for (int col = 2; col < STRIDE; ++col) out.append(" / ").append(rows[pos + col]);
                out.append('\n');
            }
        }
    }

    /** Never walk a registry, acquire an actor lock, or create a cold map. */
    void ReportDistribution(StringBuilder out) {
        final TopMaps npcTop = new TopMaps(), itemTop = new TopMaps(), monsterTop = new TopMaps();
        int active = 0;
        long users = 0, npcs = 0, monsters = 0, items = 0, tiles = 0;
        for (int p = 0; p < pages.length(); p++) {
            final var page = pages.get(p);
            if (page == null) continue;
            for (int s = 0; s < PAGE_SIZE; s++) {
                final MapMembers members = page.get(s);
                if (members == null || members.objects.isEmpty()) continue;
                final int id = (p << PAGE_BITS) + s;
                final CIntRegistry<User> roster = members.players;
                final int u = roster == null ? 0 : roster.size();
                final int m = members.counts.get(MONSTERS);
                final int n = members.counts.get(OTHER_NPCS) + m;
                final int i = members.counts.get(ITEMS);
                final int t = members.counts.get(TILES);
                active++;
                users += u;
                npcs += n;
                monsters += m;
                items += i;
                tiles += t;
                npcTop.Add(n, id, u, n, m, i, t);
                itemTop.Add(i, id, u, n, m, i, t);
                if (u > 0) monsterTop.Add(m, id, u, n, m, i, t);
            }
        }
        out.append("\n맵 분포    점유 맵 ").append(active).append(" · 유저 ").append(users)
                .append(" · 전체 NPC ").append(npcs).append(" (몬스터 ").append(monsters)
                .append(") · 바닥 아이템 ").append(items).append(" · 바닥 칸 ").append(tiles)
                .append("\n맵에 표시된 아이템은 묶음당 1개로 집계합니다. NPC 수는 AI 실행 여부와 무관합니다.\n");
        npcTop.Report(out, "NPC 상위 10");
        itemTop.Report(out, "아이템 상위 10");
        monsterTop.Report(out, "유저가 있는 맵의 몬스터 상위 10");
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
        else members.Record(object, -1);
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
            if (previous != object) {
                map.put(id, object);
                if (previous != null) members.Record(previous, -1);
                members.Record(object, 1);
            }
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
