package l1j.server.server.model;

import l1j.server.server.shared.CObjectHash;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.locks.StampedLock;
import java.util.function.BiPredicate;

import gnu.trove.list.array.TLongArrayList;
import gnu.trove.map.hash.TIntIntHashMap;
import gnu.trove.map.hash.TLongObjectHashMap;
import gnu.trove.procedure.TLongProcedure;

import l1j.server.Config;
import l1j.server.server.model.Instance.CGuardian;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.action.CCreatureController;
import l1j.server.server.model.world.trap.CWorldTrap;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.broadcast.CTLMFilter;
import l1j.server.server.model.npc.CIceMan;
import l1j.server.server.model.npc.ai.NpcEventFactory;

import static l1j.server.server.types.Point.SCREEN_RADIUS;

/**
 * Concurrent canonical 8x8 world map. No CIO shard replica, spatial delta pipe,
 * external MPSC queue, or timer-dependent AOI drain.
 *
 * Mutations complete under the original object monitor + 32 striped locks.
 * Sight candidate snapshots are collected under short read locks and submitted
 * after releasing those locks to each PC's CCreatureController serializer.
 * PC move broadcasts can read a separate snapshot of player memberships.
 */
public final class LocalWorldMap {

    private static final int CELL_SHIFT = 3;
    private static final int CELL_SIZE = 1 << CELL_SHIFT;
    private static final int CELL_MASK = 0xffff;
    static final int MAP_MASK = 0xffff;
    private static final int COORDINATE_MASK = 0xffffff;
    private static final int MAX_TILE = ((CELL_MASK + 1) << CELL_SHIFT) - 1;
    private static final int SMALL_QUERY_CELLS = 256;
    private static final int CHARACTER_PAGE_SIZE = 64;
    private static final int DELTA_VIEW_ENTER = 4;
    private static final int DELTA_VIEW_LEAVE = 5;
    private static final int DELTA_VIEW_MOVE = 6;
    private static final int DELTA_VIEW_WALK = 7;
    static final long NO_POSITION = -1L;
    private static final int CANONICAL_STRIPE_COUNT = 32;
    private static final int CANONICAL_STRIPE_MASK = CANONICAL_STRIPE_COUNT - 1;
    private static final int UNLIMITED = Integer.MAX_VALUE;
    static final int RETAINED_SCAN_SIZE = 512;
    private static final ThreadLocal<IdentityHashMap<CWorldObject, Boolean>> SCAN_SEEN =
            ThreadLocal.withInitial(IdentityHashMap::new);
    private static final ThreadLocal<QueryIds> SCAN_IDS = ThreadLocal.withInitial(QueryIds::new);
    private static final ThreadLocal<CellQuery> CELL_QUERY = ThreadLocal.withInitial(CellQuery::new);

    private static final class CanonicalStripe {
        final StampedLock lock = new StampedLock();
        final TLongObjectHashMap<CellBucket> cells = new TLongObjectHashMap<>(64);
        // Only touched under the stripe write lock. Published player snapshots
        // own their arrays and never refer to the bucket itself.
        CellBucket spare;
    }

    private final CanonicalStripe[] _canonical =
            new CanonicalStripe[CANONICAL_STRIPE_COUNT];

    static final int MOVE_BROADCAST_LIMIT = 1024;
    private static final int MOVE_SCREEN_CELLS = ((SCREEN_RADIUS * 2 + CELL_SIZE - 1) >> CELL_SHIFT) + 1;
    private static final User[] MOVE_CELL_OVERSIZED = new User[0];
    private final CUserMapDensity playerDensity = new CUserMapDensity();
    private final ConcurrentHashMap<MoveCellKey, User[]> _moveBroadcastCells = new ConcurrentHashMap<>();
    private final ThreadLocal<MoveBroadcastScan> _moveBroadcastScans =
            ThreadLocal.withInitial(MoveBroadcastScan::new);

    /** Directory keys never change. Each reader reuses a probe that is never inserted. */
    private static final class MoveCellKey {
        long packed;

        MoveCellKey(long packed) { this.packed = packed; }

        @Override
        public int hashCode() { return Long.hashCode(packed); }

        @Override
        public boolean equals(Object other) {
            return other instanceof MoveCellKey key && packed == key.packed;
        }
    }

    private static final class MoveBroadcastScan {
        final MoveCellKey probe = new MoveCellKey(0);
        final long[] keys = new long[MOVE_SCREEN_CELLS * MOVE_SCREEN_CELLS];
        final User[][] snapshots = new User[keys.length][];
        boolean inUse;
    }

    private static final class SightScratch {
        final ArrayList<CWorldObject> viewers = new ArrayList<>(32);
        final ArrayList<CWorldObject> objects = new ArrayList<>(64);
        boolean inUse;
    }
    private final ThreadLocal<SightScratch> _sightScratch =
            ThreadLocal.withInitial(SightScratch::new);

    // Unlike the legacy single queryNearbyReusable buffer, this scoped
    // snapshot survives callbacks that recursively query nearby objects.
    private static final class NearbyFrame {
        @SuppressWarnings("unchecked")
        ArrayList<CWorldObject>[] slots =
                (ArrayList<CWorldObject>[]) new ArrayList<?>[4];
        int depth;
    }
    private final ThreadLocal<NearbyFrame> _nearbyFrames =
            ThreadLocal.withInitial(NearbyFrame::new);

    /** Borrow a reentrant thread-local snapshot; release in finally. */
    public List<CWorldObject> borrowNearby(CWorldObject origin, int radius) {
        return borrowNearby(origin, radius, UNLIMITED);
    }

    /** Borrow at most the first limit distinct nearby objects in cell order. */
    public List<CWorldObject> borrowNearby(CWorldObject origin, int radius, int limit) {
        final NearbyFrame frame = _nearbyFrames.get();
        final int depth = frame.depth;
        final ArrayList<CWorldObject> result = borrowObjects(frame);
        try {
            queryNearby(origin, radius, limit, result);
            return result;
        } catch (RuntimeException | Error failure) {
            result.clear();
            frame.depth = depth;
            throw failure;
        }
    }

    private static ArrayList<CWorldObject> borrowObjects(NearbyFrame frame) {
        final int depth = frame.depth;
        if (depth == frame.slots.length)
            frame.slots = Arrays.copyOf(frame.slots, depth << 1);
        ArrayList<CWorldObject> result = frame.slots[depth];
        if (result == null) {
            result = new ArrayList<>(64);
            frame.slots[depth] = result;
        }
        frame.depth = depth + 1;
        return result;
    }

    public void releaseNearby(List<CWorldObject> result) {
        final NearbyFrame frame = _nearbyFrames.get();
        final int depth = frame.depth - 1;
        if (depth < 0 || frame.slots[depth] != result)
            throw new IllegalStateException("AOI nearby release out of order");
        frame.depth = depth;
        if (result.size() > RETAINED_SCAN_SIZE) frame.slots[depth] = null;
        result.clear();
    }

    private static volatile long _lastPosWarn;

    public LocalWorldMap() {
        for (int i = 0; i < CANONICAL_STRIPE_COUNT; i++) {
            _canonical[i] = new CanonicalStripe();
        }
    }

    public int getCellCount() {
        int total = 0;
        for (CanonicalStripe stripe : _canonical) {
            final long stamp = stripe.lock.readLock();
            try {
                total += stripe.cells.size();
            } finally {
                stripe.lock.unlockRead(stamp);
            }
        }
        return total;
    }

    static boolean isSanePosition(int mapId, int x, int y) {
        return mapId >= 0 && mapId < MAP_MASK && x >= 0 && x <= MAX_TILE && y >= 0 && y <= MAX_TILE;
    }
    private static void warnBadPosition(CWorldObject obj) {
        final long now = System.currentTimeMillis();
        if (now - _lastPosWarn > 10_000L) {
            _lastPosWarn = now;
            System.out.println("[LocalWorldMap] invalid coordinates: id="
                    + obj.getId() + " map=" + obj.getMapId()
                    + " x=" + obj.getX() + " y=" + obj.getY());
        }
    }
    private static long packedKey(int mapId, int cellX, int cellY) {
        return (((long) mapId & 0xffffffffL) << 32)
                | (((long) cellX & CELL_MASK) << 16)
                | ((long) cellY & CELL_MASK);
    }
    private static int canonicalStripeIndex(long key) {
        long z = key;
        z ^= z >>> 33;
        z *= 0xff51afd7ed558ccdL;
        z ^= z >>> 33;
        z *= 0xc4ceb9fe1a85ec53L;
        z ^= z >>> 33;
        return (int) z & CANONICAL_STRIPE_MASK;
    }
    private CanonicalStripe canonicalStripe(long key) {
        return _canonical[canonicalStripeIndex(key)];
    }
    private static int toCell(int coordinate) {
        return coordinate >> CELL_SHIFT;
    }
    private static int getCellRange(int radius) {
        return radius <= 0 ? 0 : (Math.min(radius, MAX_TILE) + CELL_SIZE - 1) >> CELL_SHIFT;
    }
    static long packPosition(int mapId, int x, int y) {
        return (((long) mapId & MAP_MASK) << 48)
                | (((long) x & COORDINATE_MASK) << 24)
                | ((long) y & COORDINATE_MASK);
    }
    static int positionMap(long packed) { return (int) (packed >>> 48) & MAP_MASK; }
    static int positionX(long packed) { return (int) (packed >>> 24) & COORDINATE_MASK; }
    static int positionY(long packed) { return (int) packed & COORDINATE_MASK; }
    static int clusterCell(int tile) { return tile == COORDINATE_MASK ? -1 : toCell(tile); }
    static int clusterTile(int cell) { return cell < 0 || cell > CELL_MASK ? COORDINATE_MASK : cell << CELL_SHIFT; }

    static long publishedPosition(CWorldObject object) {
        final long position = object.clusterPosition();
        return positionMap(position) == MAP_MASK || positionX(position) > MAX_TILE
                || positionY(position) > MAX_TILE ? NO_POSITION : position;
    }

    /** Call under the object monitor when pairing this generation with its published tile. */
    static CMap publishedTerrain(CWorldObject object) {
        return object.clusterTerrain();
    }

    private static final class CellBucket {

        private static final int OBJECT_INIT_CAPACITY = 4;
        private static final int PLAYER_INIT_CAPACITY = 4;

        private CWorldObject[] _objects = new CWorldObject[OBJECT_INIT_CAPACITY];
        private int _objectCount;
        private int _groundCount; // item objects + NPC lookup tiles

        private User[] _players;
        private int _playerCount;
        private int _playerRevision;
        private MoveCellKey _moveBroadcastKey;


        // On L1 maps the usual 8x8 cell is sparse: keep its compact linear array.
        // Only dense cells build an allocation-free int -> array-slot index.
        private static final int DENSE_THRESHOLD = 128;
        private static final int DENSE_RELEASE = 96;
        private int[] _denseSlots;
        // One bit per dense array slot, updated under the existing stripe lock.
        // The order is the canonical array order, not ID or insertion order.
        private long[] _nonGroundSlots;

        private void markDenseSlot(int index, CWorldObject object) {
            final long bit = 1L << (index & 63);
            if (object == null || isGroundEntry(object)) _nonGroundSlots[index >>> 6] &= ~bit;
            else _nonGroundSlots[index >>> 6] |= bit;
        }

        private long[] nonGroundMask() {
            // A plain scan wins when most objects still need to be read.
            return _groundCount > (_objectCount >>> 1) ? _nonGroundSlots : null;
        }

        private int findObjectSlot(int id) {
            final int[] dense = _denseSlots;
            if (dense == null) {
                for (int i = 0; i < _objectCount; i++) {
                    if (_objects[i].getId() == id) {
                        return i;
                    }
                }
                return -1;
            }

            final int mask = dense.length - 1;
            int pos = CObjectHash.mix32(id) & mask;
            int entry;
            while ((entry = dense[pos]) != 0) {
                final int index = entry - 1;
                if (_objects[index].getId() == id) {
                    return index;
                }
                pos = (pos + 1) & mask;
            }
            return -1;
        }

        private void buildDenseIndex(int minCapacity) {
            int capacity = 128;
            while (capacity < minCapacity) {
                capacity <<= 1;
            }
            final int[] dense = new int[capacity];
            // The dense ID index grows before its load exceeds one half.
            final long[] mask = new long[(capacity >>> 1) / Long.SIZE];
            for (int i = 0; i < _objectCount; i++) {
                insertDenseEntry(dense, i + 1, _objects[i].getId());
                if (!isGroundEntry(_objects[i])) mask[i >>> 6] |= 1L << (i & 63);
            }
            _nonGroundSlots = mask;
            _denseSlots = dense;
        }

        private static void insertDenseEntry(int[] dense, int entry, int id) {
            final int mask = dense.length - 1;
            int pos = CObjectHash.mix32(id) & mask;
            while (dense[pos] != 0) {
                pos = (pos + 1) & mask;
            }
            dense[pos] = entry;
        }

        private void removeDenseEntry(int id) {
            final int[] dense = _denseSlots;
            final int mask = dense.length - 1;
            int pos = CObjectHash.mix32(id) & mask;
            while (dense[pos] != 0 && _objects[dense[pos] - 1].getId() != id) {
                pos = (pos + 1) & mask;
            }
            if (dense[pos] == 0) {
                return;
            }

            // Back-shift by reinserting the following probe cluster; no
            // tombstone objects or long-lived deleted entries.
            dense[pos] = 0;
            pos = (pos + 1) & mask;
            while (dense[pos] != 0) {
                final int entry = dense[pos];
                dense[pos] = 0;
                insertDenseEntry(dense, entry, _objects[entry - 1].getId());
                pos = (pos + 1) & mask;
            }
        }

        private void updateDenseSlot(int id, int updatedIndex) {
            final int[] dense = _denseSlots;
            final int mask = dense.length - 1;
            int pos = CObjectHash.mix32(id) & mask;
            while (dense[pos] != 0) {
                if (_objects[dense[pos] - 1].getId() == id) {
                    dense[pos] = updatedIndex + 1;
                    return;
                }
                pos = (pos + 1) & mask;
            }
            throw new IllegalStateException("missing spatial index object: " + id);
        }

        private void addUnsafe(CWorldObject obj) {
            if (_denseSlots != null) {
                addDenseUnsafe(obj);
                return;
            }

            // Preserve the original flat-array hot path for sparse 2D cells.
            final int id = obj.getId();
            for (int i = 0; i < _objectCount; i++) {
                if (_objects[i].getId() == id) {
                    final CWorldObject existing = _objects[i];
                    if (existing != obj
                            && CWorld.getInstance().findObject(id) != obj) {
                        return;
                    }
                    replaceGroundCount(existing, obj);
                    _objects[i] = obj;
                    removePlayerByIdUnsafe(id);
                    if (obj instanceof User) {
                        addPlayerUnsafe((User) obj);
                    }
                    return;
                }
            }

            if (_objectCount == _objects.length) {
                final CWorldObject[] grown = new CWorldObject[_objects.length << 1];
                System.arraycopy(_objects, 0, grown, 0, _objectCount);
                _objects = grown;
            }
            _objects[_objectCount++] = obj;
            if (isGroundEntry(obj)) _groundCount++;
            if (_objectCount == DENSE_THRESHOLD) {
                buildDenseIndex(_objectCount * 2);
            }
            if (obj instanceof User) {
                addPlayerUnsafe((User) obj);
            }
        }

        private void addDenseUnsafe(CWorldObject obj) {
            final int id = obj.getId();
            final int index = findObjectSlot(id);
            if (index >= 0) {
                final CWorldObject existing = _objects[index];
                if (existing != obj && CWorld.getInstance().findObject(id) != obj) {
                    return;
                }
                replaceGroundCount(existing, obj);
                _objects[index] = obj;
                markDenseSlot(index, obj);
                removePlayerByIdUnsafe(id);
                if (obj instanceof User) {
                    addPlayerUnsafe((User) obj);
                }
                return;
            }

            if (_objectCount == _objects.length) {
                final CWorldObject[] grown = new CWorldObject[_objects.length << 1];
                System.arraycopy(_objects, 0, grown, 0, _objectCount);
                _objects = grown;
            }
            final int newSlot = _objectCount++;
            _objects[newSlot] = obj;
            if (isGroundEntry(obj)) _groundCount++;
            final int[] dense = _denseSlots;
            if (_objectCount * 2 > dense.length) {
                buildDenseIndex(_objectCount * 2);
            } else {
                insertDenseEntry(dense, newSlot + 1, id);
                markDenseSlot(newSlot, obj);
            }
            if (obj instanceof User) {
                addPlayerUnsafe((User) obj);
            }
        }

        // Player AOI ignores ground tile buckets, but NPCs still need them.
        // Count both tile buckets and items as ground-only cell entries so
        // a stationary viewport can skip an entire crowded 8x8 tile cell.
        private static boolean isGroundEntry(CWorldObject object) {
            return object instanceof CItem
                    || object instanceof CGroundInventory;
        }

        private void replaceGroundCount(CWorldObject previous, CWorldObject current) {
            if (isGroundEntry(previous)) _groundCount--;
            if (isGroundEntry(current)) _groundCount++;
        }

        private void addPlayerUnsafe(User pc) {
            User[] players = _players;

            if (players == null) {
                players = new User[PLAYER_INIT_CAPACITY];
                _players = players;
            } else if (_playerCount == players.length) {
                final User[] grown = new User[players.length << 1];
                System.arraycopy(players, 0, grown, 0, _playerCount);
                players = grown;
                _players = grown;
            }

            players[_playerCount++] = pc;
            _playerRevision++;
        }

        private void removeUnsafe(CWorldObject obj) {
            if (obj == null) {
                return;
            }
            if (_denseSlots != null) {
                removeDenseUnsafe(obj);
                return;
            }

            // The short scan beats a hash lookup for ordinary sparse cells.
            for (int i = 0; i < _objectCount; i++) {
                if (_objects[i] == obj) {
                    if (isGroundEntry(obj)) _groundCount--;
                    final int last = --_objectCount;
                    _objects[i] = _objects[last];
                    _objects[last] = null;
                    break;
                }
            }
            if (obj instanceof User) {
                removePlayerUnsafe((User) obj);
            }
            trimObjectCapacity();
        }

        private void removeDenseUnsafe(CWorldObject obj) {
            final int index = findObjectSlot(obj.getId());
            if (index >= 0 && _objects[index] == obj) {
                if (isGroundEntry(obj)) _groundCount--;
                final int last = _objectCount - 1;
                removeDenseEntry(obj.getId());
                if (index != last) {
                    updateDenseSlot(_objects[last].getId(), index);
                }
                _objectCount = last;
                _objects[index] = _objects[last];
                _objects[last] = null;
                if (_objectCount < DENSE_RELEASE) {
                    _denseSlots = null;
                    _nonGroundSlots = null;
                } else if (_denseSlots.length >= (long) _objectCount * 8L) {
                    // Dense item piles can shrink to a handful of objects:
                    // release the oversized id-index before the cell retires.
                    buildDenseIndex(_objectCount << 1);
                } else {
                    if (index != last) markDenseSlot(index, _objects[index]);
                    markDenseSlot(last, null);
                }
                trimObjectCapacity();
            }
            if (obj instanceof User) {
                removePlayerUnsafe((User) obj);
            }
        }

        /** Shrink only after a 4x occupancy drop; never allocate on reads/moves. */
        private void trimObjectCapacity() {
            final int capacity = _objects.length;
            if (capacity <= 32 || _objectCount > (capacity >>> 2)) return;
            final int reduced = Math.max(32, capacity >>> 1);
            final CWorldObject[] compact = new CWorldObject[reduced];
            System.arraycopy(_objects, 0, compact, 0, _objectCount);
            _objects = compact;
        }

        private void trimPlayerCapacity() {
            final User[] players = _players;
            if (players == null) return;
            if (_playerCount == 0) {
                _players = null;
            } else if (players.length > 16 && _playerCount <= (players.length >>> 2)) {
                final User[] compact = new User[Math.max(16, players.length >>> 1)];
                System.arraycopy(players, 0, compact, 0, _playerCount);
                _players = compact;
            }
        }

        private void removePlayerUnsafe(User pc) {
            final User[] players = _players;
            if (players == null || pc == null) {
                return;
            }

            for (int i = 0; i < _playerCount; i++) {
                if (players[i] == pc) {
                    final int last = --_playerCount;
                    players[i] = players[last];
                    players[last] = null;
                    _playerRevision++;
                            break;
                }
            }

            trimPlayerCapacity();
        }

        private void removePlayerByIdUnsafe(int id) {
            final User[] players = _players;
            if (players == null) {
                return;
            }

            for (int i = 0; i < _playerCount; i++) {
                if (players[i].getId() == id) {
                    final int last = --_playerCount;
                    players[i] = players[last];
                    players[last] = null;
                    _playerRevision++;
                            break;
                }
            }

            trimPlayerCapacity();
        }

        private boolean isEmptyUnsafe() {
            return _objectCount == 0;
        }

    }

    // A null mask keeps sparse cells and full-object queries on a linear scan.
    // Clamp to the page boundary as a visitor can change the cell between pages.
    private static int nextSlot(long[] mask, int from, int end) {
        if (mask == null || from >= end) return from;
        int word = from >>> 6;
        long bits = mask[word] & (-1L << (from & 63));
        while (bits == 0) {
            if (++word > ((end - 1) >>> 6)) return end;
            bits = mask[word];
        }
        return Math.min(end, (word << 6) + Long.numberOfTrailingZeros(bits));
    }

    private void addToStripeUnsafe(
            CanonicalStripe stripe,
            long key,
            CWorldObject obj) {

        CellBucket cell = stripe.cells.get(key);
        if (cell == null) {
            cell = stripe.spare;
            if (cell == null) cell = new CellBucket();
            else stripe.spare = null;
            stripe.cells.put(key, cell);
        }
        final int before = cell._playerRevision;
        cell.addUnsafe(obj);
        if (cell._playerRevision != before) publishMoveBroadcastCell(key, cell);
    }

    private void removeFromStripeUnsafe(
            CanonicalStripe stripe,
            long key,
            CWorldObject obj) {

        final CellBucket cell = stripe.cells.get(key);
        if (cell == null) {
            return;
        }

        final int before = cell._playerRevision;
        cell.removeUnsafe(obj);
        if (cell._playerRevision != before) publishMoveBroadcastCell(key, cell);
        if (cell.isEmptyUnsafe()) {
            // Trove may reallocate all three arrays on every last removal
            // from a tiny table. Reset it in place once it is already small.
            if (stripe.cells.size() == 1 && stripe.cells.capacity() <= 8) stripe.cells.clear();
            else stripe.cells.remove(key);
            // Removal nulls each vacated slot. Never retain a crowded cell's
            // backing arrays, a player membership, or a published movement key.
            if (stripe.spare == null && cell._objects.length <= 8 && cell._denseSlots == null
                    && cell._players == null && cell._playerCount == 0 && cell._groundCount == 0
                    && cell._moveBroadcastKey == null) {
                cell._playerRevision = 0;
                stripe.spare = cell;
            }
        }
    }

    /** Called under the same stripe write lock as the canonical membership change. */
    private void publishMoveBroadcastCell(long key, CellBucket cell) {
        if (cell._playerCount == 0) {
            if (cell._moveBroadcastKey != null) {
                _moveBroadcastCells.remove(cell._moveBroadcastKey);
                playerDensity.clear(key);
                cell._moveBroadcastKey = null;
            }
            return;
        }
        final boolean firstPlayer = cell._moveBroadcastKey == null;
        if (firstPlayer) cell._moveBroadcastKey = new MoveCellKey(key);
        final User[] players = cell._playerCount <= MOVE_BROADCAST_LIMIT
                ? Arrays.copyOf(cell._players, cell._playerCount) : MOVE_CELL_OVERSIZED;
        _moveBroadcastCells.put(cell._moveBroadcastKey, players);
        if (firstPlayer) playerDensity.set(key);
    }

    private void canonicalAdd(long key, CWorldObject obj) {
        final CanonicalStripe stripe = canonicalStripe(key);
        final long stamp = stripe.lock.writeLock();
        try {
            addToStripeUnsafe(stripe, key, obj);
        } finally {
            stripe.lock.unlockWrite(stamp);
        }
    }

    private void canonicalRemove(long key, CWorldObject obj) {
        final CanonicalStripe stripe = canonicalStripe(key);
        final long stamp = stripe.lock.writeLock();
        try {
            removeFromStripeUnsafe(stripe, key, obj);
        } finally {
            stripe.lock.unlockWrite(stamp);
        }
    }

    private static long cellKey(long position) {
        return packedKey(positionMap(position), toCell(positionX(position)), toCell(positionY(position)));
    }

    private static long livePosition(CWorldObject object, CMap terrain) {
        final int map = terrain.getId(), x = object.getX(), y = object.getY();
        if (isSanePosition(map, x, y)) return packPosition(map, x, y);
        warnBadPosition(object);
        return NO_POSITION;
    }

    /** Caller holds the object monitor, ahead of the stripe locks. */
    private void commitPosition(CWorldObject object, long previous, long current, CMap terrain) {
        final long oldKey = previous == NO_POSITION ? NO_POSITION : cellKey(previous);
        final long newKey = current == NO_POSITION ? NO_POSITION : cellKey(current);
        object.publishClusterPosition(current, current == NO_POSITION ? null : terrain);
        if (oldKey == newKey) return;
        if (oldKey != NO_POSITION) canonicalRemove(oldKey, object);
        if (newKey != NO_POSITION) canonicalAdd(newKey, object);
    }

    /** Exact viewer -> tile predicate, matching Point.isInScreen and canSeeObject. */
    private static boolean groundVisibleAt(long position, CWorldObject tile, int radius) {
        if (position == NO_POSITION || positionMap(position) != tile.getMapId()) return false;
        return visibleAt(position, tile.getX(), tile.getY(), radius);
    }

    private static boolean visibleAt(long viewerPosition, int x, int y, int radius) {
        final int dx = x - positionX(viewerPosition);
        final int dy = y - positionY(viewerPosition);
        if (radius != -1) return Math.max(Math.abs(dx), Math.abs(dy)) <= radius;
        return insideScreen(dx, dy);
    }

    /** Point.isInScreen uses an asymmetric 20–22 tile border. */
    private static boolean insideScreen(int dx, int dy) {
        final int distance = Math.abs(dx) + Math.abs(dy);
        if (distance <= 19) return true;
        if (distance > SCREEN_RADIUS) return false;
        final int shifted = Math.abs(dx + 20) + Math.abs(dy + 20);
        return shifted >= 23 && shifted <= 56;
    }

    /** Same map/screen predicate as the unbounded radius=-1 object query. */
    public boolean isPublishedScreenNeighbor(CMap map, int x, int y, int originId, CWorldObject candidate) {
        if (map == null || candidate == null || candidate.getId() == originId
                || candidate.getMap() != map || publishedTerrain(candidate) != map
                || publishedPosition(candidate) == NO_POSITION) return false;
        return insideScreen(candidate.getX() - x, candidate.getY() - y);
    }

    private static int minAxisDistance(int value, int lo, int hi) {
        return Math.max(0, Math.max(lo - value, value - hi));
    }

    private static int maxAxisDistance(int value, int lo, int hi) {
        return Math.max(Math.abs(lo - value), Math.abs(hi - value));
    }

    /** 0: entirely outside, 1: entirely inside, -1: test boundary tiles. */
    private static int groundCellSight(long position, int map, int cx, int cy, int radius) {
        if (position == NO_POSITION || positionMap(position) != map) return 0;
        final int x = positionX(position), y = positionY(position);
        final int lx = cx << CELL_SHIFT, ly = cy << CELL_SHIFT;
        final int hx = lx + CELL_SIZE - 1, hy = ly + CELL_SIZE - 1;
        final int nearX = minAxisDistance(x, lx, hx), nearY = minAxisDistance(y, ly, hy);
        final int farX = maxAxisDistance(x, lx, hx), farY = maxAxisDistance(y, ly, hy);
        if (radius != -1) {
            if (Math.max(nearX, nearY) > radius) return 0;
            return Math.max(farX, farY) <= radius ? 1 : -1;
        }
        final int nearest = nearX + nearY, farthest = farX + farY;
        if (nearest > SCREEN_RADIUS) return 0;
        if (farthest <= 19) return 1;
        final int nearShift = minAxisDistance(x - 20, lx, hx) + minAxisDistance(y - 20, ly, hy);
        final int farShift = maxAxisDistance(x - 20, lx, hx) + maxAxisDistance(y - 20, ly, hy);
        if (nearest > 19 && (farShift < 23 || nearShift > 56)) return 0;
        if (farthest <= SCREEN_RADIUS && nearShift >= 23 && farShift <= 56) return 1;
        return -1;
    }

    private static boolean unchangedGroundCell(long oldPos, long newPos,
            int map, int cx, int cy, int radius) {
        if (oldPos == newPos) return true;
        final int oldSight = groundCellSight(oldPos, map, cx, cy, radius);
        return oldSight >= 0 && oldSight == groundCellSight(newPos, map, cx, cy, radius);
    }

    private void collectSightRect(int mapId, int minX, int maxX,
            int minY, int maxY, int skipMapId,
            int skipMinX, int skipMaxX, int skipMinY, int skipMaxY,
            boolean playersOnly, boolean groundDelta, long oldPos, long newPos,
            int radius, ArrayList<CWorldObject> result) {
        if (mapId == skipMapId && minX >= skipMinX && maxX <= skipMaxX
                && minY >= skipMinY && maxY <= skipMaxY) return;
        final int start = result.size();
        boolean indexed = playersOnly;
        for (;;) {
            if (useGrid(indexed, minX, minY, maxX, maxY)) {
                for (int cx = minX; cx <= maxX; cx++) {
                    final int first = firstY(indexed, mapId, cx, minY, maxY);
                    for (int cy = first; cy <= maxY; cy++) {
                        collectSightCell(packedKey(mapId, cx, cy), mapId, cx, cy, skipMapId,
                                skipMinX, skipMaxX, skipMinY, skipMaxY,
                                playersOnly, groundDelta, oldPos, newPos, radius, result);
                    }
                }
                return;
            }
            final long[] stamps = indexed ? playerDensity.beginScan() : null;
            final TLongArrayList keys = occupiedCellKeys(mapId, minX, minY, maxX, maxY, indexed);
            for (int i = 0; i < keys.size(); i++) {
                final long key = keys.getQuick(i);
                collectSightCell(key, mapId, (int) (key >>> 16) & CELL_MASK, (int) key & CELL_MASK,
                        skipMapId, skipMinX, skipMaxX, skipMinY, skipMaxY,
                        playersOnly, groundDelta, oldPos, newPos, radius, result);
            }
            if (!indexed || playerDensity.unchanged(stamps)) return;
            // Preserve the previous rectangle and retry just this one, once.
            result.subList(start, result.size()).clear();
            indexed = false;
        }
    }

    private void collectSightCell(long key, int mapId, int cx, int cy,
            int skipMapId, int skipMinX, int skipMaxX, int skipMinY, int skipMaxY,
            boolean playersOnly, boolean groundDelta, long oldPos, long newPos,
            int radius, ArrayList<CWorldObject> result) {
        if (mapId == skipMapId
                && CTLMFilter.insideRectangle(
                        cx, cy, skipMinX, skipMaxX, skipMinY, skipMaxY)) return;
        final CanonicalStripe stripe = canonicalStripe(key);
        final long stamp = stripe.lock.readLock();
        try {
            final CellBucket cell = stripe.cells.get(key);
            if (cell == null) return;
            if (playersOnly) {
                final User[] players = cell._players;
                if (players != null) {
                    for (int i = 0; i < cell._playerCount; i++) {
                        final User player = players[i];
                        if (player != null && cellKey(publishedPosition(player)) == key) result.add(player);
                    }
                }
            } else {
                // Interior ground-only cells have no sight work. In mixed
                // cells preserve creature reconciliation, but visit ground
                // item objects only on the exact old/new tile difference.
                final boolean sameGroundSight = groundDelta && cell._groundCount != 0
                        && unchangedGroundCell(oldPos, newPos, mapId, cx, cy, radius);
                if (sameGroundSight && cell._groundCount == cell._objectCount) return;
                final CWorldObject[] objects = cell._objects;
                final long[] mask = sameGroundSight ? cell.nonGroundMask() : null;
                final int size = cell._objectCount;
                for (int i = nextSlot(mask, 0, size); i < size; i = nextSlot(mask, i + 1, size)) {
                    final CWorldObject candidate = objects[i];
                    if (candidate == null || candidate instanceof CGroundInventory) continue;
                    if (candidate instanceof User && cellKey(publishedPosition(candidate)) != key) continue;
                    if (groundDelta && candidate instanceof CItem
                            && (sameGroundSight || groundVisibleAt(oldPos, candidate, radius)
                                    == groundVisibleAt(newPos, candidate, radius))) continue;
                    result.add(candidate);
                }
            }
        } finally {
            stripe.lock.unlockRead(stamp);
        }
    }

    private void collectSightCandidates(long oldPos, long newPos,
            int radius, boolean playersOnly, boolean groundDelta, ArrayList<CWorldObject> result) {
        result.clear();
        final int range = getCellRange(radius < 0 ? SCREEN_RADIUS : radius);
        int oldMap = -1;
        int oldMinX = 1, oldMaxX = 0, oldMinY = 1, oldMaxY = 0;
        if (oldPos != NO_POSITION) {
            oldMap = positionMap(oldPos);
            final int cx = toCell(positionX(oldPos));
            final int cy = toCell(positionY(oldPos));
            oldMinX = Math.max(0, cx - range);
            oldMaxX = Math.min(CELL_MASK, cx + range);
            oldMinY = Math.max(0, cy - range);
            oldMaxY = Math.min(CELL_MASK, cy + range);
            collectSightRect(oldMap, oldMinX, oldMaxX, oldMinY, oldMaxY,
                    Integer.MIN_VALUE, 1, 0, 1, 0, playersOnly, groundDelta, oldPos, newPos, radius, result);
        }
        if (newPos != NO_POSITION) {
            final int map = positionMap(newPos);
            final int cx = toCell(positionX(newPos));
            final int cy = toCell(positionY(newPos));
            collectSightRect(map, Math.max(0, cx - range), Math.min(CELL_MASK, cx + range),
                    Math.max(0, cy - range), Math.min(CELL_MASK, cy + range),
                    oldMap, oldMinX, oldMaxX, oldMinY, oldMaxY,
                    playersOnly, groundDelta, oldPos, newPos, radius, result);
        }
    }

    /** Same synchronous read that the mover's inline sight action would make. */
    private static boolean unchangedOwnedSight(User viewer, CWorldObject observed,
            CCreatureController controller, long before, long after, CMap terrain, int radius,
            int sightEpoch, int sessionStamp) {
        if (!(observed instanceof User || observed instanceof CNPC)) return false;
        final long position = publishedPosition(observed);
        if (position == NO_POSITION || publishedTerrain(observed) != terrain || observed.getMap() != terrain) return false;
        final int x = positionX(position), y = positionY(position);
        if (observed.getX() != x || observed.getY() != y
                || !visibleAt(after, x, y, radius) || !visibleAt(before, x, y, radius)) return false;

        // Unknown or unadmitted objects, and ordinary objects becoming hidden,
        // must reach reconciliation at their original point in the loop.
        return viewer.knownsObject(observed) && publishedPosition(observed) == position
                && publishedTerrain(observed) == terrain
                && controller.IsExecutingActor(viewer)
                && viewer.getMap() == terrain && publishedPosition(viewer) == after
                && viewer.getX() == positionX(after) && viewer.getY() == positionY(after)
                && viewer.groundSightEpoch() == sightEpoch && viewer.getSessionStamp() == sessionStamp
                && !viewer.isLogoutStarted() && Config.PC_RECOGNIZE_RANGE == radius
                && (observed instanceof CNPC npc
                        ? npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_NONE && !npc.isDestroyed()
                        : !((User) observed).isLogoutStarted());
    }

    private void LookNeighbor(int op, long oldPosition,
            long newPosition, CWorldObject object, CMap unchangedTerrain, long steppedAtNanos) {
        // Tile inventories remain spatial for NPC/pet looting, but they are
        // never sent as player AOI objects. Only their CItem entries are.
        if (object == null || object instanceof CGroundInventory) return;
        final SightScratch local = _sightScratch.get();
        // Nested notifications cannot overwrite the outer candidate list.
        final SightScratch scratch = local.inUse ? new SightScratch() : local;
        scratch.inUse = true;
        try {
            final int radius = Config.PC_RECOGNIZE_RANGE;
            final boolean leaving = op == DELTA_VIEW_LEAVE;
            final boolean checkKnownScreenEntry = op == DELTA_VIEW_MOVE && radius != -1;
            final CMonster movedMonster = checkKnownScreenEntry
                    && object instanceof CMonster monster && monster.getTarget() == null ? monster : null;
            collectSightCandidates(oldPosition, newPosition, radius,
                    true, false, scratch.viewers);
            for (int i = 0, n = scratch.viewers.size(); i < n; i++) {
                final CWorldObject viewer = scratch.viewers.get(i);
                if (viewer != null && viewer != object) {
                    final User pc = (User) viewer;
                    if (movedMonster != null && (unchangedTerrain == null
                            || !visibleAt(publishedPosition(pc), positionX(oldPosition), positionY(oldPosition), -1))) {
                        NpcEventFactory.retryKnownAggression(movedMonster, pc, true);
                    }
                    pc.getCreatureController().ReconcileSight(object, leaving);
                }
            }
            // When the moved object is itself a player, also reconcile that
            // player's known objects. Never involve CIO shard affinity.
            if (object instanceof User pc && publishedPosition(pc) != NO_POSITION) {
                // Movement between two established positions changes only the
                // ground sight boundary. Login, leave and map resets retain full
                // reconciliation; rejected SENDs retain the existing repair path.
                final int sightEpoch = pc.groundSightEpoch();
                final boolean samePublishedScene = unchangedTerrain != null && pc.getMap() == unchangedTerrain
                        && publishedPosition(pc) == newPosition;
                final boolean walking = op == DELTA_VIEW_WALK && samePublishedScene;
                final boolean groundDelta = (op == DELTA_VIEW_MOVE || op == DELTA_VIEW_WALK)
                        && samePublishedScene && (sightEpoch & 1) != 0;
                final CCreatureController controller = pc.getCreatureController();
                final boolean ownedWalk = walking && groundDelta
                        && !pc.needsGroundSightRepair() && controller.IsExecutingActor(pc);
                final int sessionStamp = ownedWalk ? pc.getSessionStamp() : 0;
                collectSightCandidates(oldPosition, newPosition, radius,
                        false, groundDelta, scratch.objects);
                for (int i = 0, n = scratch.objects.size(); i < n; i++) {
                    final CWorldObject candidate = scratch.objects.get(i);
                    if (candidate == null || candidate == pc) continue;
                    if ((walking || checkKnownScreenEntry) && candidate instanceof CMonster monster) {
                        if (walking && monster instanceof CIceMan iceMan) {
                            iceMan.onPlayerWalk(pc, unchangedTerrain, positionX(oldPosition),
                                    positionY(oldPosition), positionX(newPosition), positionY(newPosition),
                                    steppedAtNanos);
                        }
                        final boolean enteredScreen = radius != -1 && (!samePublishedScene
                                || !visibleAt(oldPosition, monster.getX(), monster.getY(), -1));
                        if (walking || enteredScreen) {
                            NpcEventFactory.retryKnownAggression(monster, pc, enteredScreen);
                        }
                    }
                    if (!(ownedWalk && unchangedOwnedSight(pc, candidate, controller,
                            oldPosition, newPosition, unchangedTerrain, radius, sightEpoch, sessionStamp))) {
                        controller.ReconcileSight(candidate, leaving);
                    }
                }
                // A failed ground SEND is repaired on the next real movement,
                // not by a recursive refresh that could spin on a full socket.
                if (pc.needsGroundSightRepair())
                    controller.RefreshSight();
            }
        } finally {
            if (scratch == local && (scratch.viewers.size() > RETAINED_SCAN_SIZE
                    || scratch.objects.size() > RETAINED_SCAN_SIZE)) _sightScratch.remove();
            scratch.viewers.clear();
            scratch.objects.clear();
            scratch.inUse = false;
        }
    }

    /** Canonical registration while caller may hold world/identity locks. */
    long enterSilently(CWorldObject object) {
        if (object == null) return NO_POSITION;
        synchronized (object) {
            final long previous = publishedPosition(object);
            final CMap previousTerrain = publishedTerrain(object);
            final CMap terrain = object.getMap();
            final long current = livePosition(object, terrain);
            commitPosition(object, previous, current, terrain);
            return previousTerrain == terrain && previous != NO_POSITION && current != NO_POSITION
                    && cellKey(previous) == cellKey(current)
                    ? NO_POSITION : current;
        }
    }

    public void enter(CWorldObject object) {
        reconcileEnter(object, enterSilently(object));
    }

    void reconcileEnter(CWorldObject object, long position) {
        if (position != NO_POSITION) LookNeighbor(DELTA_VIEW_ENTER, NO_POSITION, position, object, null, 0L);
    }

    /** Return the last published tile so the caller can notify after its outer locks. */
    long leaveSilently(CWorldObject object) {
        if (object == null) return NO_POSITION;
        synchronized (object) {
            final long previous = publishedPosition(object);
            commitPosition(object, previous, NO_POSITION, null);
            return previous;
        }
    }

    public void leave(CWorldObject object) {
        reconcileLeave(object, leaveSilently(object));
    }

    void reconcileLeave(CWorldObject object, long position) {
        if (position != NO_POSITION) LookNeighbor(DELTA_VIEW_LEAVE, position, NO_POSITION, object, null, 0L);
    }

    public void relocate(CWorldObject object) {
        relocateSilently(object);
    }

    long relocateSilently(CWorldObject object) {
        if (object == null) return NO_POSITION;
        synchronized (object) {
            final CMap terrain = object.getMap();
            final long current = livePosition(object, terrain);
            commitPosition(object, publishedPosition(object), current, terrain);
            return current;
        }
    }

    /** Caller holds the PC monitor and has admitted the destination in the world map. */
    long movePcSilently(User pc, int x, int y, CMap terrain) {
        final long current = packPosition(terrain.getId(), x, y);
        final long from = cellKey(publishedPosition(pc));
        final long to = cellKey(current);
        if (from == to) {
            publishPcMove(pc, x, y, terrain, current);
            return current;
        }

        final CanonicalStripe source = canonicalStripe(from);
        final CanonicalStripe destination = canonicalStripe(to);
        final long stamp = destination.lock.writeLock();
        try {
            addToStripeUnsafe(destination, to, pc);
            publishPcMove(pc, x, y, terrain, current);
            if (source == destination) removeFromStripeUnsafe(source, from, pc);
        } finally {
            destination.lock.unlockWrite(stamp);
        }
        // A source reader filters against the new live position until this
        // removal finishes. Never acquire a second stripe while holding one.
        if (source != destination) canonicalRemove(from, pc);
        return current;
    }

    private static void publishPcMove(CWorldObject object, int x, int y, CMap terrain, long position) {
        if (object.getMap() == terrain) object.SetPos(x, y);
        else object.SetPos(x, y, terrain);
        object.publishClusterPosition(position, terrain);
    }

    public void relocate(CWorldObject object, int oldMap, int oldX, int oldY) {
        if (object == null) return;
        final long previous, current;
        final CMap unchangedTerrain;
        synchronized (object) {
            previous = publishedPosition(object);
            final CMap before = publishedTerrain(object);
            current = relocateSilently(object);
            unchangedTerrain = before == publishedTerrain(object) ? before : null;
        }
        reconcileMove(object, previous, current, unchangedTerrain);
    }

    void reconcileMove(CWorldObject object, long previous, long current, CMap unchangedTerrain) {
        if (previous == NO_POSITION) reconcileEnter(object, current);
        else if (current == NO_POSITION) reconcileLeave(object, previous);
        else LookNeighbor(DELTA_VIEW_MOVE, previous, current, object, unchangedTerrain, 0L);
    }

    /** Ordinary PC walk after CWorld committed occupancy and the two published tiles. */
    void reconcileWalk(User pc, long previous, long current, CMap terrain, long steppedAtNanos) {
        if (previous == NO_POSITION || current == NO_POSITION) reconcileMove(pc, previous, current, terrain);
        else LookNeighbor(DELTA_VIEW_WALK, previous, current, pc, terrain, steppedAtNanos);
    }

    /** Trap movement needs one tile and one stable priority, without an AOI result allocation. */
    public CWorldTrap findArmedTrapAt(CMap map, int x, int y) {
        if (map == null || !isSanePosition(map.getId(), x, y)) return null;
        final long key = packedKey(map.getId(), toCell(x), toCell(y));
        final long position = packPosition(map.getId(), x, y);
        final CanonicalStripe stripe = canonicalStripe(key);
        final long stamp = stripe.lock.readLock();
        try {
            final CellBucket cell = stripe.cells.get(key);
            if (cell == null) return null;
            CWorldTrap first = null;
            final long[] mask = cell.nonGroundMask();
            final int size = cell._objectCount;
            for (int i = nextSlot(mask, 0, size); i < size; i = nextSlot(mask, i + 1, size)) {
                if (cell._objects[i] instanceof CWorldTrap trap && trap.isTriggerable()
                        && trap.isEnable() && publishedTerrain(trap) == map && publishedPosition(trap) == position
                        && (first == null || Integer.compareUnsigned(trap.getId(), first.getId()) < 0)) {
                    first = trap;
                }
            }
            return first;
        } finally {
            stripe.lock.unlockRead(stamp);
        }
    }

    public List<CWorldObject> queryNearby(CWorldObject origin, int radius) {
        final ArrayList<CWorldObject> result = new ArrayList<>(radius <= 0 ? 8 : 32);
        queryNearby(origin, radius, result);
        return result;
    }

    public void queryNearby(CWorldObject origin, int radius, List<CWorldObject> result) {
        queryNearby(origin, radius, UNLIMITED, result);
    }

    public void queryNearby(CWorldObject origin, int radius, int limit, List<CWorldObject> result) {
        collectObjectsAround(origin, radius < 0 ? -1 : radius, limit, result);
    }

    /** Snapshot only matching helper templates. AI checks run after the stripe lock is released. */
    public List<CWorldObject> borrowClanHelpers(CNPC source, int radius, int family, boolean includeGuardians) {
        final ArrayList<CWorldObject> result = borrowObjects(_nearbyFrames.get());
        try {
            if (family <= 0) return result;
            final CellQuery scan = beginNearby(source, radius);
            if (scan == null) return result;
            try {
                scan.family = family;
                scan.includeGuardians = includeGuardians;
                scan.objects = result;
                scanCells(scan.map.getId(), scan, null, null);
            } finally {
                scan.release();
            }
            finishQuery(result, result);
            return result;
        } catch (RuntimeException | Error failure) {
            releaseNearby(result);
            throw failure;
        }
    }

    /** Visit characters in canonical order, in bounded pages. The visitor runs
     * outside all grid locks and returns true to stop. Movers may be seen twice,
     * so only the visitor's accepted, distinct targets count toward its limit. */
    public <T> void visitNearbyCharacters(CWorldObject origin, int radius, T context,
            BiPredicate<T, CCreature> visitor) {
        if (visitor == null) throw new NullPointerException("visitor");
        final CellQuery scan = beginNearby(origin, radius);
        if (scan == null) return;
        try {
            scan.objects = borrowObjects(_nearbyFrames.get());
            try {
                scanCells(scan.map.getId(), scan, context, visitor);
            } finally {
                releaseNearby(scan.objects);
            }
        } finally {
            scan.release();
        }
    }

    private static CellQuery beginNearby(CWorldObject origin, int radius) {
        if (origin == null) return null;
        final int x = origin.getX(), y = origin.getY();
        final long range = radius < 0 ? SCREEN_RADIUS : radius;
        return beginQuery(origin.getMap(), x - range, y - range, x + range, y + range, origin, x, y, radius < 0);
    }

    /** Legacy visible-object semantics use only -1 for screen distance. */
    public void collectVisibleObjects(CWorldObject origin, int radius, List<CWorldObject> result) {
        collectObjectsAround(origin, radius, UNLIMITED, result);
    }

    private void collectObjectsAround(CWorldObject origin, int radius, int limit, List<CWorldObject> result) {
        result.clear();
        if (origin == null || radius < -1 || limit <= 0) return;
        final List<CWorldObject> target = lockedDestination(result);
        queryRadius(origin.getMap(), origin.getX(), origin.getY(), origin, radius, false, target, null, limit);
        if (limit == UNLIMITED) finishQuery(result, target);
        else copyQueryResult(result, target);
    }

    public void queryPoint(CLocation center, int radius, List<CWorldObject> result) {
        if (center == null || radius < 0) {
            result.clear();
            return;
        }
        queryPoint(center.getMap(), center.getX(), center.getY(), radius, result);
    }

    void queryPoint(CMap map, int x, int y, int radius, List<CWorldObject> result) {
        result.clear();
        if (radius < 0) return;
        final List<CWorldObject> target = lockedDestination(result);
        queryRadius(map, x, y, null, radius, false, target, null, UNLIMITED);
        finishQuery(result, target);
    }

    /** Inclusive tile bounds on the exact map generation. */
    public void queryRectangle(CMap map, int minX, int minY, int maxX, int maxY, List<CWorldObject> result) {
        result.clear();
        final List<CWorldObject> target = lockedDestination(result);
        scanRectangle(map, minX, minY, maxX, maxY, null, 0, 0, false, false, target, null, UNLIMITED);
        finishQuery(result, target);
    }

    /** Borrow the same inclusive rectangle snapshot using the existing reentrant nearby frames. */
    public List<CWorldObject> borrowRectangle(CMap map, int minX, int minY, int maxX, int maxY) {
        final ArrayList<CWorldObject> result = borrowObjects(_nearbyFrames.get());
        try {
            queryRectangle(map, minX, minY, maxX, maxY, result);
            return result;
        } catch (RuntimeException | Error failure) {
            releaseNearby(result);
            throw failure;
        }
    }

    ArrayList<CWorldObject> queryLine(CMap map, CWorldObject source, CWorldObject target) {
        final ArrayList<CWorldObject> result = new ArrayList<>();
        collectLine(map, source, target, result, false);
        return result;
    }

    ArrayList<CWorldObject> borrowLine(CMap map, CWorldObject source, CWorldObject target) {
        final ArrayList<CWorldObject> result = borrowObjects(_nearbyFrames.get());
        try {
            collectLine(map, source, target, result, true);
            return result;
        } catch (RuntimeException | Error failure) {
            releaseNearby(result);
            throw failure;
        }
    }

    private void collectLine(CMap map, CWorldObject source, CWorldObject target,
            ArrayList<CWorldObject> result, boolean borrowed) {
        if (source.getMap() != map) return;
        final int x0 = source.getX(), y0 = source.getY(), x1 = target.getX(), y1 = target.getY();
        if (source.getMap() != map || target.getMap() != map) return;
        scanRectangle(map, Math.min(x0, x1), Math.min(y0, y1), Math.max(x0, x1), Math.max(y0, y1),
                null, 0, 0, false, false, result, null, UNLIMITED);
        final int rectangleSize = result.size();
        finishQuery(result, result);

        final long dx = Math.abs((long) x1 - x0), dy = Math.abs((long) y1 - y0);
        final int sx = x1 >= x0 ? 1 : -1, sy = y1 >= y0 ? 1 : -1;
        final boolean xMajor = dx >= dy;
        final long major = xMajor ? dx : dy, minor = xMajor ? dy : dx;
        int kept = 0;
        for (int i = 0; i < result.size(); i++) {
            final CWorldObject object = result.get(i);
            if (object.getMap() != map || object.equals(source)) continue;
            final long stepX = ((long) object.getX() - x0) * sx;
            final long stepY = ((long) object.getY() - y0) * sy;
            final long along = xMajor ? stepX : stepY;
            if (along < 0L || along > major) continue;
            // Match the direction-dependent Bresenham half-step over the full int span.
            final long across = major == 0L ? 0L
                    : Long.divideUnsigned(along * minor + major / 2L, major);
            if ((xMajor ? stepY : stepX) == across) result.set(kept++, object);
        }
        for (int i = result.size() - 1; i >= kept; i--) result.remove(i);
        // A narrow line can leave a large rectangle's backing array behind.
        if (borrowed && rectangleSize > RETAINED_SCAN_SIZE && kept <= RETAINED_SCAN_SIZE)
            result.trimToSize();
    }

    ArrayList<CWorldObject> queryBox(CMap map, CWorldObject origin, int heading, int width, int height) {
        final ArrayList<CWorldObject> result = new ArrayList<>();
        collectBox(map, origin, heading, width, height, result, false);
        return result;
    }

    ArrayList<CWorldObject> borrowBox(CMap map, CWorldObject origin, int heading, int width, int height) {
        final ArrayList<CWorldObject> result = borrowObjects(_nearbyFrames.get());
        try {
            collectBox(map, origin, heading, width, height, result, true);
            return result;
        } catch (RuntimeException | Error failure) {
            releaseNearby(result);
            throw failure;
        }
    }

    private void collectBox(CMap map, CWorldObject origin, int heading, int width, int height,
            ArrayList<CWorldObject> result, boolean borrowed) {
        if (width < 0 || height < 0) throw new IllegalArgumentException("Negative visibility box size");
        if (heading < 0 || heading >= 8) throw new ArrayIndexOutOfBoundsException(heading);

        final int x = origin.getX(), y = origin.getY();
        if (origin.getMap() != map) return;
        // The rotated box is additionally bounded by Chebyshev distance.
        queryRectangle(map, Math.clamp((long) x - height, Integer.MIN_VALUE, Integer.MAX_VALUE),
                Math.clamp((long) y - height, Integer.MIN_VALUE, Integer.MAX_VALUE),
                Math.clamp((long) x + height, Integer.MIN_VALUE, Integer.MAX_VALUE),
                Math.clamp((long) y + height, Integer.MIN_VALUE, Integer.MAX_VALUE), result);

        final int rectangleSize = result.size();
        final double angle = ((heading + 6) & 7) * Math.PI / 4;
        final double cos = Math.cos(angle), sin = Math.sin(angle);
        int kept = 0;
        for (int i = 0; i < result.size(); i++) {
            final CWorldObject object = result.get(i);
            if (object.getMap() != map || object.equals(origin)) continue;
            final long dx = (long) object.getX() - x;
            final long dy = (long) object.getY() - y;
            if (dx == 0L && dy == 0L) {
                result.set(kept++, object);
                continue;
            }
            if (Math.max(Math.abs(dx), Math.abs(dy)) > height) continue;
            final long forward = Math.round(dx * cos + dy * sin);
            final long lateral = Math.round(-dx * sin + dy * cos);
            if (forward > 0L && lateral >= -width && lateral <= width)
                result.set(kept++, object);
        }
        for (int i = result.size() - 1; i >= kept; i--) result.remove(i);
        if (borrowed && rectangleSize > RETAINED_SCAN_SIZE && kept <= RETAINED_SCAN_SIZE)
            result.trimToSize();
    }

    public List<User> queryNearbyPlayers(CWorldObject origin, int radius) {
        final ArrayList<User> result = new ArrayList<>(radius <= 0 ? 8 : 16);
        queryNearbyPlayers(origin, radius, result);
        return result;
    }

    public void queryNearbyPlayers(CWorldObject origin, int radius, List<User> result) {
        collectVisiblePlayers(origin, radius < 0 ? -1 : radius, result);
    }

    public void collectVisiblePlayers(CWorldObject origin, int radius, List<User> result) {
        result.clear();
        if (origin == null || radius < -1) return;
        final List<User> target = lockedDestination(result);
        queryRadius(origin.getMap(), origin.getX(), origin.getY(), origin, radius, true, null, target, UNLIMITED);
        finishQuery(result, target);
    }

    void collectCanonicalMoveBroadcastPlayers(CWorldObject origin, List<User> result) {
        collectVisiblePlayers(origin, -1, result);
    }

    /**
     * Candidate lookup for PC movement broadcasts. The caller uses the canonical query
     * on false. Live tiles and the cell snapshots are checked around the scan because
     * a cross-cell move can temporarily appear in both cells.
     */
    boolean collectMoveBroadcastPlayers(CWorldObject origin, List<User> result) {
        result.clear();
        if (!(origin instanceof User) || result.getClass() != ArrayList.class) return false;
        final CMap map = origin.getMap();
        final long originTile = origin.publishedTileOn(map);
        if (originTile == CWorldObject.NO_PUBLISHED_TILE) return false;
        final int x = CWorldObject.tileX(originTile);
        final int y = CWorldObject.tileY(originTile);
        final int minCellX = toCell(Math.max(0, x - SCREEN_RADIUS));
        final int minCellY = toCell(Math.max(0, y - SCREEN_RADIUS));
        final int maxCellX = toCell(Math.min(MAX_TILE, x + SCREEN_RADIUS));
        final int maxCellY = toCell(Math.min(MAX_TILE, y + SCREEN_RADIUS));
        final MoveBroadcastScan scan = _moveBroadcastScans.get();
        if (scan.inUse) return false; // Nested callers keep the outer snapshot intact.
        final QueryIds seen = scanIds(MOVE_BROADCAST_LIMIT, 64);
        scan.inUse = true;
        int cellCount = 0;
        boolean accepted = false;
        try {
            for (int cx = minCellX; cx <= maxCellX; cx++) {
                for (int cy = minCellY; cy <= maxCellY; cy++) {
                    final long key = packedKey(map.getId(), cx, cy);
                    scan.probe.packed = key;
                    final User[] players = _moveBroadcastCells.get(scan.probe);
                    scan.keys[cellCount] = key;
                    scan.snapshots[cellCount++] = players;
                    if (players == null) continue;
                    if (players == MOVE_CELL_OVERSIZED) return false;
                    for (User candidate : players) {
                        final int id = candidate.getId();
                        if (id == origin.getId()) continue;
                        final CMap candidateMap = candidate.getMap();
                        // Membership is installed in the destination before the
                        // live tile during a teleport. A different numeric map
                        // or cell can therefore be an in-flight arrival.
                        if (candidateMap == null || candidateMap.getId() != map.getId()) return false;
                        final long tile = candidate.publishedTileOn(candidateMap);
                        if (tile == CWorldObject.NO_PUBLISHED_TILE) return false;
                        final int px = CWorldObject.tileX(tile);
                        final int py = CWorldObject.tileY(tile);
                        if (toCell(px) != cx || toCell(py) != cy) return false;
                        if (candidateMap != map || !insideScreen(px - x, py - y)) continue;
                        if (id <= 0 || result.size() == MOVE_BROADCAST_LIMIT || seen.putIfAbsent(id, 0) >= 0) return false;
                        result.add(candidate);
                    }
                }
            }
            for (int i = 0; i < cellCount; i++) {
                scan.probe.packed = scan.keys[i];
                if (_moveBroadcastCells.get(scan.probe) != scan.snapshots[i]) return false;
            }
            accepted = origin.publishedTileOn(map) == originTile;
            return accepted;
        } finally {
            Arrays.fill(scan.snapshots, 0, cellCount, null);
            seen.release();
            scan.inUse = false;
            if (!accepted) result.clear();
        }
    }

    public List<User> queryScreenPlayers(CWorldObject origin) {
        return queryNearbyPlayers(origin, -1);
    }

    public void queryScreenPlayers(CWorldObject origin, List<User> result) {
        queryNearbyPlayers(origin, -1, result);
    }

    public boolean hasNearbyPlayer(CWorldObject origin, int radius) {
        return origin != null && queryRadius(origin.getMap(), origin.getX(), origin.getY(), origin,
                radius < 0 ? -1 : radius, true, null, null, UNLIMITED);
    }

    /** Resurrection uses numeric map IDs and all live PCs, including non-occupying ones. */
    boolean hasOtherLivingPlayerAt(CWorld world, int mapId, int x, int y, int excludedId) {
        if (!isSanePosition(mapId, x, y)) return false;
        final long key = packedKey(mapId, toCell(x), toCell(y));
        final CanonicalStripe stripe = canonicalStripe(key);
        final long stamp = stripe.lock.readLock();
        try {
            final CellBucket cell = stripe.cells.get(key);
            if (cell == null) return false;
            for (int i = 0; i < cell._playerCount; i++) {
                final User pc = cell._players[i];
                if (pc.getId() != excludedId && !pc.isDead() && pc.getMapId() == mapId
                        && pc.isSamePoint(x, y) && world.isOnlinePlayer(pc)) return true;
            }
            return false;
        } finally {
            stripe.lock.unlockRead(stamp);
        }
    }

    private boolean queryRadius(CMap map, int x, int y, CWorldObject origin, int radius, boolean playersOnly,
            List<CWorldObject> objects, List<User> players, int limit) {
        final boolean screen = radius == -1;
        final long range = screen ? SCREEN_RADIUS : radius;
        return scanRectangle(map, x - range, y - range, x + range, y + range,
                origin, x, y, screen, playersOnly, objects, players, limit);
    }

    private boolean scanRectangle(CMap map, long minX, long minY, long maxX, long maxY,
            CWorldObject origin, int originX, int originY, boolean screen, boolean playersOnly,
            List<CWorldObject> objects, List<User> players, int limit) {
        final CellQuery scan = beginQuery(map, minX, minY, maxX, maxY, origin, originX, originY, screen);
        if (scan == null) return false;
        scan.playersOnly = playersOnly;
        scan.objects = objects;
        scan.players = players;
        try {
            if (limit != UNLIMITED) {
                scan.limit = limit;
                scan.ids = scanIds(limit, 16);
            }
            final boolean stopped = scanCells(map.getId(), scan, null, null);
            scan.resolveDeferredDuplicates();
            return stopped;
        } finally {
            scan.release();
        }
    }

    private static CellQuery beginQuery(CMap map, long minX, long minY, long maxX, long maxY,
            CWorldObject origin, int originX, int originY, boolean screen) {
        if (map == null) return null;
        final int mapId = map.getId();
        if (mapId < 0) return null;
        minX = Math.max(0L, minX);
        minY = Math.max(0L, minY);
        maxX = Math.min(MAX_TILE, maxX);
        maxY = Math.min(MAX_TILE, maxY);
        if (minX > maxX || minY > maxY) return null;

        final int originId = origin == null ? 0 : origin.getId();
        final CellQuery local = CELL_QUERY.get();
        final CellQuery scan = local.map == null ? local : new CellQuery();
        scan.map = map;
        scan.minX = (int) minX;
        scan.minY = (int) minY;
        scan.maxX = (int) maxX;
        scan.maxY = (int) maxY;
        scan.excludesOrigin = origin != null;
        scan.originId = originId;
        scan.originX = originX;
        scan.originY = originY;
        scan.screen = screen;
        return scan;
    }

    private <T> boolean scanCells(int mapId, CellQuery scan, T context, BiPredicate<T, CCreature> visitor) {
        final int minX = toCell(scan.minX), minY = toCell(scan.minY);
        final int maxX = toCell(scan.maxX), maxY = toCell(scan.maxY);
        // Presence checks have no encounter order. A player sharing the
        // origin cell resolves a busy NPC check before traversing the screen.
        if (scan.playersOnly && scan.players == null && minX != maxX
                && scan.originX >= scan.minX && scan.originX <= scan.maxX
                && scan.originY >= scan.minY && scan.originY <= scan.maxY
                && scanCell(packedKey(mapId, toCell(scan.originX), toCell(scan.originY)),
                        scan, context, visitor)) return true;

        boolean indexed = scan.playersOnly;
        for (;;) {
            if (useGrid(indexed, minX, minY, maxX, maxY)) {
                for (int x = minX; x <= maxX; x++) {
                    final int first = firstY(indexed, mapId, x, minY, maxY);
                    for (int y = first; y <= maxY; y++) {
                        if (scanCell(packedKey(mapId, x, y), scan, context, visitor)) return true;
                    }
                }
                return false;
            }
            final long[] stamps = indexed ? playerDensity.beginScan() : null;
            final TLongArrayList keys = occupiedCellKeys(mapId, minX, minY, maxX, maxY, indexed);
            for (int i = 0, size = keys.size(); i < size; i++) {
                if (scanCell(keys.getQuick(i), scan, context, visitor)) return true;
            }
            if (!indexed || playerDensity.unchanged(stamps)) return false;
            // A player could have moved to a previously player-free cell.
            // No callbacks have run on this player-only branch.
            if (scan.players != null) scan.players.clear();
            indexed = false;
        }
    }

    // Skip an empty column or its empty prefix. Once a populated cell is
    // found, walk the rest directly so busy streets pay only one index probe.
    private int firstY(boolean indexed, int mapId, int x, int minY, int maxY) {
        return indexed && maxY - minY >= 2
                ? playerDensity.nextY(packedKey(mapId, x, minY), maxY) : minY;
    }

    private boolean useGrid(boolean playersOnly, int minX, int minY, int maxX, int maxY) {
        final long area = (long) (maxX - minX + 1) * (maxY - minY + 1);
        // Only broad rectangles pay to inspect occupancy. Ordinary local lookups never scan the map.
        return area <= SMALL_QUERY_CELLS || area <= (playersOnly ? _moveBroadcastCells.size() : getCellCount());
    }

    private TLongArrayList occupiedCellKeys(int mapId, int minX, int minY, int maxX, int maxY, boolean playersOnly) {
        // Avoid enumerating empty cells for a range wider than the populated index.
        final TLongArrayList keys = new TLongArrayList();
        final TLongProcedure collect = key -> {
            if ((int) (key >>> 32) == mapId
                    && CTLMFilter.insideRectangle((int) (key >>> 16) & CELL_MASK, (int) key & CELL_MASK,
                            minX, maxX, minY, maxY)) keys.add(key);
            return true;
        };
        if (playersOnly) {
            // Include oversized cells too. Only keys are needed for the ordered
            // walk, and scanCell reads current members under the canonical lock.
            for (MoveCellKey key : _moveBroadcastCells.keySet()) collect.execute(key.packed);
            keys.sort();
            return keys;
        }
        for (CanonicalStripe stripe : _canonical) {
            final long stamp = stripe.lock.readLock();
            try {
                stripe.cells.forEachKey(collect);
            } finally {
                stripe.lock.unlockRead(stamp);
            }
        }
        keys.sort();
        return keys;
    }

    private <T> boolean scanCell(long key, CellQuery scan, T context, BiPredicate<T, CCreature> visitor) {
        final CanonicalStripe stripe = canonicalStripe(key);
        if (visitor != null) return scan.visitCharacters(stripe, key, context, visitor);
        final long stamp = stripe.lock.readLock();
        try {
            final CellBucket cell = stripe.cells.get(key);
            return cell != null && scan.collect(cell);
        } finally {
            stripe.lock.unlockRead(stamp);
        }
    }

    private static final class CellQuery {
        CMap map;
        int minX, minY, maxX, maxY;
        int originId, originX, originY;
        boolean excludesOrigin, screen, playersOnly, includeGuardians;
        int family;
        List<CWorldObject> objects;
        List<User> players;
        int limit;
        QueryIds ids;
        IdentityHashMap<CWorldObject, Boolean> references;
        ArrayList<CWorldObject> deferredDuplicates;

        void release() {
            map = null;
            objects = null;
            players = null;
            playersOnly = includeGuardians = false;
            family = 0;
            clearLimit();
        }

        private boolean inside(int x, int y) {
            return CTLMFilter.insideRectangle(x, y, minX, maxX, minY, maxY)
                    && (!screen || insideScreen(x - originX, y - originY));
        }

        private boolean matchesFamily(CWorldObject candidate) {
            if (!(candidate instanceof CMonster)
                    && !(includeGuardians && candidate instanceof CGuardian)) return false;
            final var template = ((CNPC) candidate).getNpcTemplate();
            return template != null && template.get_family() == family && template.get_agrofamily() > 0;
        }

        private <T> boolean visitCharacters(CanonicalStripe stripe, long key, T context,
                BiPredicate<T, CCreature> visitor) {
            // Never chase newly appended entries in a busy cell. Limit raw slots
            // per lock acquisition in mixed cells. Skip ground-only cells outright.
            int offset = 0, end = Integer.MAX_VALUE;
            do {
                final long stamp = stripe.lock.readLock();
                try {
                    final CellBucket cell = stripe.cells.get(key);
                    if (cell == null || cell._objectCount == cell._groundCount) return false;
                    end = Math.min(end, cell._objectCount);
                    final int next = Math.min(end, offset + CHARACTER_PAGE_SIZE);
                    final long[] mask = cell.nonGroundMask();
                    for (int i = nextSlot(mask, offset, next); i < next; i = nextSlot(mask, i + 1, next)) {
                        final CWorldObject candidate = cell._objects[i];
                        if (candidate instanceof CCreature) objects.add(candidate);
                    }
                    offset = next;
                } finally {
                    stripe.lock.unlockRead(stamp);
                }
                for (int i = 0, n = objects.size(); i < n; i++) {
                    final CCreature candidate = (CCreature) objects.get(i);
                    if (candidate.getId() == originId) continue;
                    final long tile = candidate.publishedTileOn(map);
                    if (tile != CWorldObject.NO_PUBLISHED_TILE
                            && inside(CWorldObject.tileX(tile), CWorldObject.tileY(tile))
                            && visitor.test(context, candidate)) return true;
                }
                objects.clear();
            } while (offset < end);
            return false;
        }

        boolean collect(CellBucket cell) {
            final CWorldObject[] candidates = playersOnly ? cell._players : cell._objects;
            final int size = playersOnly ? cell._playerCount : cell._objectCount;
            final long[] mask = family != 0 && !playersOnly ? cell.nonGroundMask() : null;
            for (int i = 0; i < size; i++) {
                if (mask != null) {
                    i = nextSlot(mask, i, size);
                    if (i >= size) break;
                }
                final CWorldObject candidate = candidates[i];
                if (candidate.getMap() != map || (excludesOrigin && candidate.getId() == originId)) continue;
                if (family != 0 && !matchesFamily(candidate)) continue;
                if (!inside(candidate.getX(), candidate.getY())) continue;
                if (ids != null) {
                    if (collectLimited(candidate)) return true;
                } else if (objects != null) objects.add(candidate);
                else if (players != null) players.add((User) candidate);
                else return true;
            }
            return false;
        }

        private boolean collectLimited(CWorldObject candidate) {
            final int size = objects.size();
            final boolean full = size == limit;
            final int id = candidate.getId();
            if (id > 0) {
                final int previous = full ? ids.get(id) : ids.putIfAbsent(id, size);
                if (previous >= 0) {
                    if (objects.get(previous) != candidate) {
                        if (deferredDuplicates == null) deferredDuplicates = new ArrayList<>(2);
                        deferredDuplicates.add(candidate);
                        return full && allSelectedIdsPublished();
                    }
                    return false;
                }
                if (full) return false;
            } else {
                if (full) return false;
                if (references == null) references = limit <= RETAINED_SCAN_SIZE
                        ? scanReferences(limit) : new IdentityHashMap<>();
                if (references.put(candidate, Boolean.TRUE) != null) return false;
            }
            objects.add(candidate);
            return size + 1 == limit && allSelectedIdsPublished();
        }

        private boolean allSelectedIdsPublished() {
            // A removed identity already in the prefix can be replaced by a later cell.
            resolveDeferredDuplicates();
            for (int i = 0; i < objects.size(); i++) {
                final CWorldObject candidate = objects.get(i);
                if (candidate.getId() > 0 && publishedPosition(candidate) == NO_POSITION) return false;
            }
            return true;
        }

        void resolveDeferredDuplicates() {
            if (deferredDuplicates == null) return;
            for (int i = 0; i < deferredDuplicates.size(); i++) {
                final CWorldObject candidate = deferredDuplicates.get(i);
                final int previous = ids.get(candidate.getId());
                if (previous >= 0 && publishedPosition(objects.get(previous)) == NO_POSITION
                        && publishedPosition(candidate) != NO_POSITION) objects.set(previous, candidate);
            }
        }

        void clearLimit() {
            if (ids != null) {
                ids.release();
                ids = null;
            }
            if (references != null) {
                references.clear();
                references = null;
            }
            deferredDuplicates = null;
        }
    }

    private static <T> List<T> lockedDestination(List<T> result) {
        // Custom list methods may enter world code, so call them without a stripe lock.
        return result.getClass() == ArrayList.class ? result : new ArrayList<>();
    }

    private static <T extends CWorldObject> void finishQuery(List<T> result, List<T> target) {
        final int size = target.size();
        if (size > 1) {
            // A concurrent move or replacement may appear in two different cells.
            final QueryIds ids = scanIds(size, size);
            IdentityHashMap<CWorldObject, Boolean> seen = null;
            try {
                int write = 0;
                for (int read = 0; read < size; read++) {
                    final T candidate = target.get(read);
                    final int id = candidate.getId();
                    if (id > 0) {
                        final int previous = ids.putIfAbsent(id, write);
                        if (previous >= 0) {
                            if (publishedPosition(target.get(previous)) == NO_POSITION
                                    && publishedPosition(candidate) != NO_POSITION) target.set(previous, candidate);
                            continue;
                        }
                    } else {
                        if (seen == null) seen = scanReferences(size);
                        if (seen.put(candidate, Boolean.TRUE) != null) continue;
                    }
                    if (write != read) target.set(write, candidate);
                    write++;
                }
                if (write < size) target.subList(write, size).clear();
            } finally {
                ids.release();
                if (seen != null) seen.clear();
            }
        }
        copyQueryResult(result, target);
    }

    private static <T> void copyQueryResult(List<T> result, List<T> target) {
        if (target != result) {
            for (T entry : target) result.add(entry);
        }
    }

    /**
     * Each word holds a positive ID, a 16-bit scan generation and its first
     * result index. Advancing the generation avoids clearing a crowd-sized
     * table on every small scan. No world references survive a query.
     */
    private static final class QueryIds {
        private static final int MAX_IDS = 2048; // At most 4096 longs per worker.
        private static final int INDEX_MASK = 0xffff;
        private long[] words;
        private int generation;
        private boolean inUse;
        private TIntIntHashMap overflow;

        void begin(int maximum, int initialSize) {
            if (maximum > MAX_IDS) {
                // A huge limit may still select only a few objects.
                overflow = new TIntIntHashMap(initialSize, 0.5f, 0, -1);
            } else {
                if (words == null || words.length < maximum * 2) {
                    words = new long[Math.max(16, Integer.highestOneBit(maximum * 2 - 1) << 1)];
                }
                generation += 1 << 16;
                if (generation == 0) {
                    Arrays.fill(words, 0L);
                    generation = 1 << 16;
                }
            }
            inUse = true;
        }

        int get(int id) {
            return putIfAbsent(id, -1);
        }

        int putIfAbsent(int id, int index) {
            if (overflow != null)
                return index < 0 ? overflow.get(id) : overflow.putIfAbsent(id, index);
            final long[] entries = words;
            final int mask = entries.length - 1;
            int slot = CObjectHash.mix32(id) & mask;
            for (;;) {
                final long entry = entries[slot];
                if (((int) entry & ~INDEX_MASK) != generation) {
                    if (index >= 0)
                        entries[slot] = ((long) id << 32) | Integer.toUnsignedLong(generation | index);
                    return -1;
                }
                if ((int) (entry >>> 32) == id) return (int) entry & INDEX_MASK;
                slot = (slot + 1) & mask;
            }
        }

        void release() {
            overflow = null;
            inUse = false;
        }
    }

    private static QueryIds scanIds(int maximum, int initialSize) {
        final QueryIds local = SCAN_IDS.get();
        final QueryIds ids = local.inUse ? new QueryIds() : local;
        ids.begin(maximum, initialSize);
        return ids;
    }

    private static IdentityHashMap<CWorldObject, Boolean> scanReferences(int size) {
        final IdentityHashMap<CWorldObject, Boolean> cached = SCAN_SEEN.get();
        return size <= RETAINED_SCAN_SIZE && cached.isEmpty() ? cached : new IdentityHashMap<>(size);
    }

    /** Compatibility entry point. Use borrowNearby/releaseNearby for a scoped reusable list. */
    public List<CWorldObject> queryNearbyReusable(CWorldObject origin, int radius) {
        return queryNearby(origin, radius);
    }
}
