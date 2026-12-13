package l1j.server.server.model.Instance;

import java.io.IOException;
import java.io.ObjectInputStream;
import java.io.ObjectOutputStream;
import java.io.Serializable;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.List;
import java.util.ListIterator;
import java.util.Objects;
import java.util.Spliterator;
import java.util.function.Consumer;
import java.util.function.ToIntFunction;

import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.set.hash.TIntHashSet;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.CItemConstInfo;

/** Intrusive, ordered inventory membership. The list monitor protects only links;
 * never invoke persistence, packets, or callers under it. Existing owner locks
 * still protect item counts, transactions and game state. Snapshot traversal
 * preserves legacy iteration across transfers/removals without copying on writes.
 */
public final class CItemList extends AbstractList<CItem> implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final VarHandle OWNER;
    static {
        try {
            OWNER = MethodHandles.lookup().findVarHandle(CItem.class, "inventoryLinkOwner", CItemList.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
    private transient CItem first, last;
    private transient int size;
    private transient int nextInventoryOrder;
    private transient volatile List<CItem> snapshot;

    public static final boolean AUDIT_PERSISTENCE = Boolean.getBoolean("rkern.inventory.auditDirty");
    private static final CItem[] NO_CANDIDATES = new CItem[0];
    private transient volatile UserInventoryState userState;

    private static final class UserInventoryState {
        // Store a single changed ID inline. On the second ID, insert both
        // into the original map in notification order and keep it until empty.
        private CItem single;
        private int singleId;
        TIntObjectHashMap<CItem> rows;
        long revision;
        CItem firstSelectedArrow;
        CItem firstSelectedSting;

        void changed(CItem item) {
            final int id = item.getId();
            if (rows == null) {
                if (single == null || singleId == id) {
                    single = item;
                    singleId = id;
                    return;
                }
                rows = new TIntObjectHashMap<>();
                rows.put(singleId, single);
                single = null;
            }
            rows.put(id, item);
        }

        boolean contains(int id, CItem item) {
            return rows == null ? singleId == id && single == item : rows.get(id) == item;
        }

        void remove(int id, CItem item) {
            if (!contains(id, item)) return;
            if (rows == null) {
                single = null;
                return;
            }
            rows.remove(id);
            if (rows.isEmpty()) rows = null;
        }

        void clearAmmunition() {
            firstSelectedArrow = null;
            firstSelectedSting = null;
        }
    }

    public void enablePersistenceTracking() { userState = new UserInventoryState(); }

    boolean tracksPersistence() { return userState != null; }

    void notePersistenceObjectIdChange(CItem item, int previousId) {
        assert Thread.holdsLock(this);
        if (userState == null) return;
        userState.remove(previousId, item);
        notePersistenceChange(item);
    }

    synchronized void notePersistenceChange(CItem item) {
        final UserInventoryState candidates = userState;
        if (candidates == null || item.inventoryLinkOwner != this) return;
        candidates.changed(item);
        candidates.revision++;
    }

    public synchronized long persistenceRevision() {
        return userState == null ? 0 : userState.revision;
    }

    public synchronized CItem[] dirtyPersistenceCandidates() {
        final UserInventoryState candidates = userState;
        if (candidates == null) return NO_CANDIDATES;
        if (candidates.rows == null)
            return candidates.single == null ? NO_CANDIDATES : new CItem[] { candidates.single };
        return candidates.rows.values(new CItem[candidates.rows.size()]);
    }

    /** A clean image may retire only if no tracked mutation or SQL acknowledgement overlapped. */
    public synchronized boolean hasMissedPersistenceChange(CItem item, int columns, long revision) {
        final UserInventoryState candidates = userState;
        if (candidates == null || item.inventoryLinkOwner != this || revision != candidates.revision) return false;
        if (columns == 0) {
            candidates.remove(item.getId(), item);
            return false;
        }
        final boolean missed = !candidates.contains(item.getId(), item);
        if (missed) notePersistenceChange(item);
        return missed && columns != 0;
    }

    private static final int INDEX_MIN_SIZE = 8;
    private static final int INDEX_RELEASE_SIZE = 3;
    private static final int INDEX_RECLAIM_MIN_PEAK = 16;
    private static final Object SMALL_LIST = new Object();
    private static final CItem[] NO_ITEMS = new CItem[0];
    private static final Comparator<CItem> INVENTORY_ORDER =
            Comparator.comparingInt(item -> item.inventoryOrder);

    private enum ItemKey {
        CLASS(CItem::getItemId),
        TEMPLATE(item -> item.getItem() == null ? item.getItemId() : item.getItem().getItemId()),
        DESCRIPTION(item -> item.getItem() == null ? 0 : item.getItem().getItemDescId()),
        BLESS(item -> item.getItem() == null ? -1 : item.getItem().getBless()),
        TYPE(item -> item.getItem() == null ? -1 : item.getItem().getType()),
        KIND(item -> item.getItem() == null ? -1 : item.getItem().getType2()),
        OBJECT(CItem::getId);

        final ToIntFunction<CItem> value;
        ItemKey(ToIntFunction<CItem> value) { this.value = value; }
        int of(CItem item) { return value.applyAsInt(item); }
    }

    private static final int INDEX_COUNT = ItemKey.values().length;

    // Lazily built under the existing list monitor. Small NPC or ground
    // inventories need no maps; unique keys store the row directly.
    private transient ItemIndex[] indexes;
    private transient boolean reclaimIndexesWhenSmall;
    private transient boolean distinctTemplateClasses;
    private transient ArrayList<CItem> equipped;
    private transient boolean equippedDirty;

    private static final class ItemIndex {
        private static final class Multiple {
            private CItem[] rows = new CItem[2];
            private int size;

            Multiple(CItem first, CItem second) {
                rows[0] = first;
                size = 1;
                add(second);
            }

            void add(CItem item) {
                int slot = size;
                while (slot > 0 && rows[slot - 1].inventoryOrder > item.inventoryOrder) slot--;
                if (size == rows.length) rows = Arrays.copyOf(rows, size + (size >>> 1));
                if (slot < size) System.arraycopy(rows, slot, rows, slot + 1, size - slot);
                rows[slot] = item;
                size++;
            }

            boolean remove(CItem item) {
                int slot = 0;
                while (slot < size && !item.equals(rows[slot])) slot++;
                if (slot == size) return false;
                final int last = --size;
                if (slot < last) System.arraycopy(rows, slot + 1, rows, slot, last - slot);
                rows[last] = null;
                if (rows.length >= 16 && size > 1 && size <= rows.length / 4)
                    rows = Arrays.copyOf(rows, size * 2);
                return true;
            }
        }

        final ItemKey key;
        final TIntObjectHashMap<Object> buckets;
        private Object cursed;

        ItemIndex(ItemKey key, int capacity) {
            this.key = key;
            buckets = key == ItemKey.BLESS ? null
                    : new TIntObjectHashMap<>(key == ItemKey.TYPE || key == ItemKey.KIND ? 8 : capacity);
        }

        Object get(int id) {
            return buckets == null ? (id == 2 ? cursed : null) : buckets.get(id);
        }

        private void put(int id, Object rows) {
            if (buckets == null) cursed = rows;
            else buckets.put(id, rows);
        }

        void add(CItem item) {
            final int id = key.of(item);
            if (key == ItemKey.BLESS && id != 2) return;
            final Object previous = get(id);
            if (previous == null) {
                put(id, item);
            } else if (previous instanceof Multiple group) {
                group.add(item);
            } else {
                put(id, new Multiple((CItem) previous, item));
            }
        }

        void remove(int id, CItem item) {
            final Object previous = get(id);
            if (previous == item) {
                if (buckets == null) cursed = null;
                else buckets.remove(id);
            } else if (previous instanceof Multiple group && group.remove(item) && group.size == 1) {
                put(id, group.rows[0]);
            }
        }

        void compactIfOversized() {
            if (buckets != null && buckets.capacity() >= 64 && buckets.size() <= buckets.capacity() / 4)
                buckets.compact();
        }

        static CItem at(Object bucket, int index) {
            if (bucket instanceof Multiple group)
                return index < group.size ? group.rows[index] : null;
            return index == 0 ? (CItem) bucket : null;
        }

        static CItem after(Object bucket, int order) {
            if (bucket instanceof Multiple group) {
                int low = 0;
                int high = group.size;
                while (low < high) {
                    final int middle = (low + high) >>> 1;
                    if (group.rows[middle].inventoryOrder <= order) low = middle + 1;
                    else high = middle;
                }
                return at(group, low);
            }
            return bucket instanceof CItem item && item.inventoryOrder > order ? item : null;
        }
    }

    private static void insertInOrder(ArrayList<CItem> rows, CItem item) {
        int i = rows.size();
        while (i != 0 && rows.get(i - 1).inventoryOrder > item.inventoryOrder) i--;
        rows.add(i, item);
    }

    private Object lookup(ItemKey key, int id) {
        ItemIndex index = indexes == null ? null : indexes[key.ordinal()];
        if (index == null) {
            if (size < INDEX_MIN_SIZE) return SMALL_LIST;
            index = new ItemIndex(key, size);
            for (CItem item = first; item != null; item = item.inventoryNext)
                index.add(item);
            index.compactIfOversized();
            if (indexes == null) indexes = new ItemIndex[INDEX_COUNT];
            indexes[key.ordinal()] = index;
            if (size >= INDEX_RECLAIM_MIN_PEAK) reclaimIndexesWhenSmall = true;
        }
        return index.get(id);
    }

    private CItem candidate(Object rows, CItem previous, int index) {
        return rows == SMALL_LIST
                ? (previous == null ? first : previous.inventoryNext) : ItemIndex.at(rows, index);
    }

    // The item setters take this monitor and recheck ownership before calling.
    void lookupKeyChanged(CItem item, int previousClass, CItemConstInfo previousTemplate) {
        if (userState != null) userState.clearAmmunition();
        final int previousTemplateId = previousTemplate == null ? previousClass : previousTemplate.getItemId();
        final int previousDescription = previousTemplate == null ? 0 : previousTemplate.getItemDescId();
        updateIndex(ItemKey.CLASS, previousClass, item);
        updateIndex(ItemKey.TEMPLATE, previousTemplateId, item);
        updateIndex(ItemKey.DESCRIPTION, previousDescription, item);
        updateIndex(ItemKey.BLESS, previousTemplate == null ? -1 : previousTemplate.getBless(), item);
        updateIndex(ItemKey.TYPE, previousTemplate == null ? -1 : previousTemplate.getType(), item);
        updateIndex(ItemKey.KIND, previousTemplate == null ? -1 : previousTemplate.getType2(), item);
        distinctTemplateClasses |= ItemKey.CLASS.of(item) != ItemKey.TEMPLATE.of(item);
    }

    void objectIdChanged(CItem item, int previousId) {
        updateIndex(ItemKey.OBJECT, previousId, item);
    }

    private void updateIndex(ItemKey key, int previous, CItem item) {
        if (indexes == null || previous == key.of(item)) return;
        final ItemIndex index = indexes[key.ordinal()];
        if (index != null) {
            index.remove(previous, item);
            index.add(item);
        }
    }

    synchronized void invalidateLookupAfterDetachedChange() {
        if (userState != null) userState.clearAmmunition();
        clearIndexes();
        distinctTemplateClasses = true;
        carryingWeight = -1L;
    }

    /** Registered rows use the world index. Detached or multi-ID lookups rebuild lazily. */
    public synchronized void invalidateObjectIdIndex() {
        if (indexes == null) return;
        indexes[ItemKey.OBJECT.ordinal()] = null;
        for (ItemIndex index : indexes) if (index != null) return;
        clearIndexes();
    }

    private void clearIndexes() {
        indexes = null;
        reclaimIndexesWhenSmall = false;
    }

    synchronized void invalidateEquippedAfterDetachedChange() {
        equippedDirty = true;
    }

    void equippedChanged(CItem item) {
        if (equippedDirty) return;
        if (item.isEquipped()) {
            if (equipped == null) equipped = new ArrayList<>(4);
            insertInOrder(equipped, item);
        } else if (equipped != null) {
            equipped.remove(item);
            if (equipped.isEmpty()) equipped = null;
        }
    }

    private ArrayList<CItem> equippedRows() {
        if (equippedDirty) {
            equipped = null;
            equippedDirty = false;
            for (CItem item = first; item != null; item = item.inventoryNext)
                if (item.isEquipped()) equippedChanged(item);
        }
        return equipped;
    }

    public synchronized CItem[] GetEquippedItems() {
        final var rows = equippedRows();
        return rows == null ? NO_ITEMS : rows.toArray(CItem[]::new);
    }

    public synchronized CItem GetFirstEquippedByType(int type2, int type) {
        final var rows = equippedRows();
        if (rows == null) return null;
        for (int i = 0; i < rows.size(); i++) {
            final CItem item = rows.get(i);
            if (item.getItem().getType2() == type2 && item.getItem().getType() == type) return item;
        }
        return null;
    }

    public synchronized CItem[] GetEquippedByType(int type2, int type, int slots) {
        final CItem[] result = new CItem[slots];
        final var rows = equippedRows();
        if (rows == null) return result;
        int count = 0;
        for (int i = 0; i < rows.size() && count < slots; i++) {
            final CItem item = rows.get(i);
            if (item.getItem().getType2() == type2 && item.getItem().getType() == type)
                result[count++] = item;
        }
        return result;
    }

    public synchronized int CountEquipped(int type2, int type, Integer grade) {
        final var rows = equippedRows();
        if (rows == null) return 0;
        int count = 0;
        for (int i = 0; i < rows.size(); i++) {
            final CItemConstInfo template = rows.get(i).getItem();
            if (template.getType2() == type2 && template.getType() == type
                    && (grade == null || template.getGrade() == grade)) count++;
        }
        return count;
    }

    public synchronized int CountEquippedByTemplate(int classId, int type2, int type, boolean matchType) {
        final var rows = equippedRows();
        if (rows == null) return 0;
        int count = 0;
        for (int i = 0; i < rows.size(); i++) {
            final CItemConstInfo template = rows.get(i).getItem();
            if (template.getItemId() == classId
                    && (!matchType || template.getType2() == type2 && template.getType() == type)) count++;
        }
        return count;
    }

    public synchronized boolean EnchantEquipped(int classId, int enchant) {
        final var rows = equippedRows();
        if (rows == null) return false;
        for (int i = 0; i < rows.size(); i++) {
            final CItem item = rows.get(i);
            if (item.getItem().getItemId() == classId && item.getEnchantLevel() == enchant) return true;
        }
        return false;
    }

    public synchronized boolean HasAnyEquippedByClassID(int[] ids) {
        final var rows = equippedRows();
        if (rows == null) return false;
        for (int i = 0; i < rows.size(); i++) {
            final int classId = rows.get(i).getItemId();
            for (int id : ids) if (classId == id) return true;
        }
        return false;
    }

    // OFF CInventory::GetCarryingWeight caches the aggregate. Store the raw
    // L1 per-row rounded sum, not the rate-adjusted value. Negative means dirty.
    private transient volatile long carryingWeight;
    private transient volatile long weightEpoch;

    public long GetCarryingWeight() {
        final long epoch = CItemConstInfo.WeightEpoch();
        // Read the publication stamp before its value.
        final long cachedEpoch = weightEpoch;
        final long cached = carryingWeight;
        if (cached >= 0 && cachedEpoch == epoch) return cached;
        return refreshCarryingWeight(false);
    }

    /** Explicit OFF-style validation; rebuild even if the cached value is clean. */
    public long ValidateCarringWeight() { return refreshCarryingWeight(true); }

    /** Rebuild on membership or template-generation changes; no snapshot. */
    private synchronized long refreshCarryingWeight(boolean force) {
        for (;;) {
            final long epoch = CItemConstInfo.WeightEpoch();
            if (!force && carryingWeight >= 0 && weightEpoch == epoch) return carryingWeight;
            long sum = 0;
            for (CItem item = first; item != null; item = item.inventoryNext)
                sum += item.getWeight();
            if (CItemConstInfo.WeightEpoch() != epoch) continue;
            carryingWeight = sum;
            weightEpoch = epoch;
            return sum;
        }
    }

    // Called with this list's existing monitor held by the item setter.
    int weightBeforeChange(CItem item) {
        assert Thread.holdsLock(this);
        return carryingWeight >= 0 && weightEpoch == CItemConstInfo.WeightEpoch()
                ? item.getWeight() : -1;
    }

    void weightChanged(CItem item, int before) {
        assert Thread.holdsLock(this);
        if (before >= 0 && carryingWeight >= 0 && weightEpoch == CItemConstInfo.WeightEpoch())
            carryingWeight += (long) item.getWeight() - before;
        else carryingWeight = -1L;
    }

    // Defensive publication race: a formerly detached setter must invalidate
    // a newly linked destination, without acquiring any other list monitor.
    synchronized void invalidateCarryingWeight() { carryingWeight = -1L; }

    private void claim(CItem item) {
        Objects.requireNonNull(item, "inventory item");
        if (!OWNER.compareAndSet(item, null, this))
            throw new IllegalStateException("Item already linked: " + item.getId());
    }

    private void appendClaimed(CItem item) {
        // Rebase only on integer exhaustion, never on a preset request.
        if (nextInventoryOrder == Integer.MAX_VALUE) {
            nextInventoryOrder = 0;
            for (CItem row = first; row != null; row = row.inventoryNext)
                row.inventoryOrder = nextInventoryOrder++;
        }
        item.inventoryOrder = nextInventoryOrder++;
        item.inventoryPrev = last;
        item.inventoryNext = null;
        if (last == null) first = item;
        else last.inventoryNext = item;
        last = item;
        size++;
        snapshot = null;
        carryingWeight = -1L;
        if (indexes != null) {
            if (size == INDEX_RECLAIM_MIN_PEAK) reclaimIndexesWhenSmall = true;
            for (ItemIndex index : indexes)
                if (index != null) index.add(item);
        }
        if (!distinctTemplateClasses && ItemKey.CLASS.of(item) != ItemKey.TEMPLATE.of(item)) {
            distinctTemplateClasses = true;
            if (userState != null) userState.clearAmmunition();
        }
        if (item.isEquipped()) equippedChanged(item);
        if (userState != null) notePersistenceChange(item);
    }

    /** Reject a still-owned item before any caller changes counts or persistence. */
    public static void requireDetached(CItem item) {
        Objects.requireNonNull(item, "inventory item");
        if (item.inventoryLinkOwner != null)
            throw new IllegalStateException("Item already linked: " + item.getId());
    }

    /** Reconnect snapshots contain new, detached objects. Claim ALL before
     * changing old membership, so a rejected row cannot empty the container. */
    public List<CItem> replaceDetached(Collection<? extends CItem> items) {
        final CItem[] rows = items.toArray(new CItem[0]);
        synchronized (this) {
            final List<CItem> previous = snapshotLocked();
            int claimed = 0;
            try {
                for (; claimed < rows.length; claimed++) claim(rows[claimed]);
            } catch (RuntimeException | Error e) {
                while (claimed != 0) OWNER.setVolatile(rows[--claimed], null);
                throw e;
            }
            clearLocked();
            for (CItem item : rows) appendClaimed(item);
            return previous;
        }
    }

    @Override public boolean add(CItem item) { return Push(item); }

    // OFF CInventory::Push; keep L1's existing append/selection order.
    public synchronized boolean Push(CItem item) {
        claim(item);
        appendClaimed(item);
        return true;
    }

    @Override public boolean addAll(Collection<? extends CItem> items) {
        // Snapshot input before taking the monitor: no reciprocal list locks.
        final CItem[] rows = items.toArray(new CItem[0]);
        if (rows.length == 0) return false;
        synchronized (this) {
            int claimed = 0;
            try {
                for (; claimed < rows.length; claimed++) claim(rows[claimed]);
            } catch (RuntimeException | Error e) {
                while (claimed != 0) OWNER.setVolatile(rows[--claimed], null);
                throw e;
            }
            for (CItem item : rows) appendClaimed(item);
            return true;
        }
    }

    private void unlink(CItem item) {
        final CItem prev = item.inventoryPrev, next = item.inventoryNext;
        if (prev == null) first = next;
        else prev.inventoryNext = next;
        if (next == null) last = prev;
        else next.inventoryPrev = prev;
        item.inventoryPrev = null;
        item.inventoryNext = null;
        size--;
        snapshot = null;
        carryingWeight = -1L;
        // A list that stays small can keep its warm indexes across common
        // shrink/regrow cycles. Retire the indexes built for larger lists.
        if (size == 0 || (size <= INDEX_RELEASE_SIZE && reclaimIndexesWhenSmall)) clearIndexes();
        else if (indexes != null) {
            // Check only at geometric size boundaries. A trimmed map has room
            // to grow before another crossing can make it oversized again.
            final boolean checkCapacity = Integer.bitCount(size) == 1;
            for (ItemIndex index : indexes) {
                if (index == null) continue;
                index.remove(index.key.of(item), item);
                if (checkCapacity) index.compactIfOversized();
            }
        }
        if (equipped != null && equipped.remove(item) && equipped.isEmpty()) equipped = null;
        if (size == 0) distinctTemplateClasses = false;
        if (userState != null) {
            if (userState.firstSelectedArrow == item) userState.firstSelectedArrow = null;
            if (userState.firstSelectedSting == item) userState.firstSelectedSting = null;
            userState.remove(item.getId(), item);
            userState.revision++;
        }
        OWNER.setVolatile(item, null);
    }

    @Override public boolean remove(Object value) {
        return value instanceof CItem item && Pop(item);
    }

    public synchronized boolean Pop(CItem item) {
        if (item == null || item.inventoryLinkOwner != this) return false;
        unlink(item);
        return true;
    }

    @Override public synchronized CItem remove(int index) {
        final CItem item = getLocked(index);
        unlink(item);
        return item;
    }

    @Override public synchronized void clear() { clearLocked(); }

    private void clearLocked() {
        CItem item = first;
        first = last = null;
        size = 0;
        nextInventoryOrder = 0;
        snapshot = null;
        carryingWeight = -1L;
        clearIndexes();
        distinctTemplateClasses = false;
        equipped = null;
        equippedDirty = false;
        if (userState != null) {
            userState.clearAmmunition();
            userState.rows = null;
            userState.single = null;
            userState.revision++;
        }
        while (item != null) {
            final CItem next = item.inventoryNext;
            item.inventoryPrev = null;
            item.inventoryNext = null;
            OWNER.setVolatile(item, null);
            item = next;
        }
    }

    @Override public int size() {
        final List<CItem> rows = snapshot;
        if (rows != null) return rows.size();
        synchronized (this) { return size; }
    }

    @Override public boolean contains(Object value) {
        return value instanceof CItem item && Have(item);
    }

    public synchronized boolean Have(CItem item) {
        return isLinkedItem(item);
    }

    /** Admission can recheck the published identity without acquiring the list monitor. */
    public boolean isLinkedItem(CItem item) {
        return item != null && item.inventoryLinkOwner == this;
    }

    @Override public synchronized int indexOf(Object value) {
        if (!(value instanceof CItem owned) || owned.inventoryLinkOwner != this) return -1;
        int index = 0;
        for (CItem item = first; item != null; item = item.inventoryNext, index++)
            if (item == value) return index;
        return -1;
    }

    @Override public int lastIndexOf(Object value) { return indexOf(value); }

    @Override public CItem get(int index) {
        final List<CItem> rows = snapshot;
        if (rows != null) return rows.get(index);
        synchronized (this) { return getLocked(index); }
    }

    private CItem getLocked(int index) {
        Objects.checkIndex(index, size);
        // Do not build a full snapshot for a single positional lookup.
        final List<CItem> rows = snapshot;
        if (rows != null) return rows.get(index);
        if (index < (size >>> 1)) {
            CItem item = first;
            for (int i = 0; i < index; i++) item = item.inventoryNext;
            return item;
        }
        CItem item = last;
        for (int i = size - 1; i > index; i--) item = item.inventoryPrev;
        return item;
    }

    /** Registered online item only: no linked-list fallback on stale preset IDs. */
    public synchronized CItem GetRegisteredItemByServerID(int objectId) {
        return registeredItemLocked(objectId);
    }

    private CItem registeredItemLocked(int objectId) {
        final CWorldObject object = CWorld.getInstance().findObject(objectId);
        return object instanceof CItem item && item.getId() == objectId
                && isLinkedItem(item) ? item : null;
    }

    /** Sort only the caller's selected rows, in the existing append/shuffle
     * order. The monitor protects membership and order, with no callbacks. */
    public synchronized boolean SortSelectedByInventoryOrder(CItem[] selected, int count) {
        if (count < 0 || count > selected.length) return false;
        for (int i = 0; i < count; i++) {
            if (selected[i] == null || selected[i].inventoryLinkOwner != this) return false;
        }
        for (int i = 1; i < count; i++) {
            final CItem item = selected[i];
            int j = i;
            while (j > 0 && selected[j - 1].inventoryOrder > item.inventoryOrder) {
                selected[j] = selected[j - 1];
                j--;
            }
            selected[j] = item;
        }
        return true;
    }

    public synchronized CItem GetByServerID(int objectId) {
        // Published items already have a world registry index. Receipts and
        // detached loads may link their rows before publishing that registry.
        final CItem registered = registeredItemLocked(objectId);
        if (registered != null) return registered;
        return firstBy(ItemKey.OBJECT, objectId);
    }

    private CItem firstBy(ItemKey key, int id) {
        final Object rows = lookup(key, id);
        if (rows != SMALL_LIST) return ItemIndex.at(rows, 0);
        for (CItem item = first; item != null; item = item.inventoryNext)
            if (key.of(item) == id) return item;
        return null;
    }

    public synchronized CItem GetFirstItemByClassID(int classId) {
        return firstBy(distinctTemplateClasses ? ItemKey.TEMPLATE : ItemKey.CLASS, classId);
    }

    /** Continue in membership order while the caller holds the owning inventory's monitor. */
    public synchronized CItem GetNextItemByClassID(int classId, CItem previous) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        if (rows != SMALL_LIST) {
            return previous == null ? ItemIndex.at(rows, 0) : ItemIndex.after(rows, previous.inventoryOrder);
        }
        for (CItem item = previous == null ? first : previous.inventoryNext;
                item != null; item = item.inventoryNext) {
            if (item.getItemId() == classId) return item;
        }
        return null;
    }

    /** The cached row is always the first matching identity under the membership monitor. */
    public synchronized CItem GetFirstSelectedAmmunition(int classId, boolean arrow) {
        final UserInventoryState state = userState;
        final boolean byTemplate = distinctTemplateClasses;
        if (state == null) return firstBy(byTemplate ? ItemKey.TEMPLATE : ItemKey.CLASS, classId);
        final CItem cached = arrow ? state.firstSelectedArrow : state.firstSelectedSting;
        if (cached != null && cached.getCount() > 0) {
            final CItemConstInfo template = byTemplate ? cached.getItem() : null;
            final int cachedId = template == null ? cached.getItemId() : template.getItemId();
            if (cachedId == classId) return cached;
        }
        final CItem selected = firstBy(byTemplate ? ItemKey.TEMPLATE : ItemKey.CLASS, classId);
        if (arrow) state.firstSelectedArrow = selected;
        else state.firstSelectedSting = selected;
        return selected;
    }

    public synchronized CItem GetFirstItemByClassIDs(int firstClassId, int secondClassId) {
        final CItem a = firstBy(ItemKey.CLASS, firstClassId);
        final CItem b = firstClassId == secondClassId ? a : firstBy(ItemKey.CLASS, secondClassId);
        if (a == null) return b;
        return b == null || a.inventoryOrder < b.inventoryOrder ? a : b;
    }

    public synchronized CItem GetFirstItemByType(int type) {
        return firstBy(ItemKey.TYPE, type);
    }

    public synchronized CItem GetFirstEtcByClassID(int classId) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i))
            if (item.getItemId() == classId && item.getItem().getType2() == 0) return item;
        return null;
    }

    public synchronized int GetLastEnchantByClassID(int classId) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        int enchant = 0, i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i))
            if (item.getItemId() == classId) enchant = item.getEnchantLevel();
        return enchant;
    }

    /** No snapshot or temporary collection for a compatible stack lookup. */
    public synchronized CItem GetMergeableStack(CItem incoming, boolean ground) {
        if (incoming == null) return null;
        final int classId = incoming.getItemId();
        final Object rows = lookup(ItemKey.CLASS, classId);
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i)) {
            if (item != incoming && item.getItemId() == classId && item.getCount() > 0
                    && (!ground || !item.isGroundPickupPending()) && CItem.CanMergeStack(item, incoming)
                    && (!ground || item.SameGroundLootRights(incoming))) return item;
        }
        return null;
    }

    /** Same inventory order as an ordinary detached stack, before its allocation. */
    public synchronized CItem GetMergeableNewStack(CItemConstInfo template, int chargeCount, int remainingTime) {
        final int classId = template.getItemId();
        final Object rows = lookup(ItemKey.CLASS, classId);
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i)) {
            if (item.getItemId() == classId && item.getCount() > 0
                    && item.CanMergeNewStack(template, chargeCount, remainingTime)) return item;
        }
        return null;
    }

    /** Check the number of matching instances, not their accumulated quantity. */
    public synchronized boolean HasInstancesByClassID(int classId, int count) {
        if (count <= 0) return true;
        final Object rows = lookup(ItemKey.CLASS, classId);
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i))
            if (item.getItemId() == classId && --count == 0) return true;
        return false;
    }

    /** Legacy non-stackable count: one per matching unequipped instance. */
    public synchronized int CountUnequippedInstancesByClassID(int classId) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        int total = 0, i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i))
            if (item.getItemId() == classId && !item.isEquipped()) total++;
        return total;
    }

    public int GetItemCountByClassID(int classId) {
        return (int) Math.min(Integer.MAX_VALUE, GetItemAmount(classId));
    }

    /** OFF uses a 64-bit accumulator; preserve L1's quantity semantics. */
    public synchronized long GetItemAmount(int classId) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        long total = 0;
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i))
            if (item.getItemId() == classId) total += item.getCount();
        return total;
    }

    public boolean IsEquippedByClassID(int classId) {
        return GetFirstEquippedItemByClassID(classId) != null;
    }

    public synchronized CItem GetFirstEquippedItemByClassID(int classId) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i))
            if (item.getItemId() == classId && item.isEquipped()) return item;
        return null;
    }

    public synchronized CItem GetFirstUnequippedItemByClassID(int classId) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i))
            if (item.getItemId() == classId && !item.isEquipped() && item.getCount() > 0) return item;
        return null;
    }

    public synchronized CItem GetFirstItemByDescID(int descId) {
        return firstBy(ItemKey.DESCRIPTION, descId);
    }

    public synchronized CItem[] GetItemListByClassID(int classId) {
        return selectItems(ItemKey.CLASS, classId, false, 0, false);
    }

    public synchronized CItem[] GetItemListByDescID(int descId) {
        return selectItems(ItemKey.DESCRIPTION, descId, false, 0, false);
    }

    public synchronized CItem[] GetItemListByClassID(int classId, int descId) {
        return selectItems(ItemKey.CLASS, classId, true, descId, false);
    }

    public synchronized CItem[] GetUnequippedItemListByClassID(int classId) {
        return selectItems(ItemKey.CLASS, classId, false, 0, true);
    }

    public synchronized CItem[] GetUnequippedItemListByClassIDs(int[] classIds) {
        return selectKeys(ItemKey.CLASS, classIds, true);
    }

    public synchronized CItem[] GetItemListByClassIDs(int[] classIds) {
        return selectKeys(ItemKey.CLASS, classIds, false);
    }

    public synchronized CItem[] GetItemsByDescriptionIDs(int[] descIds) {
        return selectKeys(ItemKey.DESCRIPTION, descIds, false);
    }

    public synchronized CItem[] GetItemsByObjectIDs(int[] objectIds) {
        return selectKeys(ItemKey.OBJECT, objectIds, false);
    }

    public synchronized CItem[] GetItemsByType(int type) {
        return selectItems(ItemKey.TYPE, type, false, 0, false);
    }

    public synchronized int getLightRadius(int radius) {
        final int etcItemKind = 0;
        final int lightItemType = 2;
        final Object rows = lookup(ItemKey.TYPE, lightItemType);
        int index = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++index)) {
            final CItemConstInfo template = item.getItem();
            if (template == null || template.getType2() != etcItemKind
                    || template.getType() != lightItemType || !item.isNowLighting()) continue;
            final int itemRadius = template.getLightRange();
            if (itemRadius != 0) radius = Math.max(radius, itemRadius);
        }
        return radius;
    }

    public synchronized CItem[] GetItemsByKinds(int... kinds) {
        return selectKeys(ItemKey.KIND, kinds, false);
    }

    public synchronized CItem[] GetCursedTemplateItems() {
        return selectItems(ItemKey.BLESS, 2, false, 0, false);
    }

    private CItem[] selectKeys(ItemKey key, int[] ids, boolean unequipped) {
        if (ids.length == 0 || size == 0) return NO_ITEMS;
        if (ids.length == 1) return selectItems(key, ids[0], false, 0, unequipped);
        final TIntHashSet seen = ids.length <= 8 ? null : new TIntHashSet(ids.length);
        CItem[] result = NO_ITEMS;
        int count = 0;
        boolean ordered = true;
        for (int index = 0; index < ids.length; index++) {
            final int id = ids[index];
            if (seen == null ? earlierKey(ids, index) : !seen.add(id)) continue;
            final Object rows = lookup(key, id);
            int i = 0;
            for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i)) {
                if (key.of(item) != id || (unequipped && item.isEquipped())) continue;
                if (count == result.length) {
                    // A small group of IDs usually yields one row each. Larger
                    // indexed groups already know how many candidates remain.
                    int remaining = rows instanceof ItemIndex.Multiple group ? group.size - i : 1;
                    long capacity = count == 0 ? Math.min(ids.length, 8) : 2L * count;
                    capacity = Math.max(capacity, (long) count + remaining);
                    result = Arrays.copyOf(result, (int) Math.min(size, capacity));
                }
                if (count > 0 && result[count - 1].inventoryOrder > item.inventoryOrder) ordered = false;
                result[count++] = item;
            }
        }
        if (!ordered) Arrays.sort(result, 0, count, INVENTORY_ORDER);
        return count == result.length ? result : Arrays.copyOf(result, count);
    }

    private static boolean earlierKey(int[] ids, int index) {
        final int id = ids[index];
        for (int i = 0; i < index; i++) if (ids[i] == id) return true;
        return false;
    }

    /** Keep the original inventory order and evaluate mutable predicates once. */
    private CItem[] selectItems(ItemKey key, int id, boolean matchDesc, int descId, boolean unequipped) {
        final Object rows = lookup(key, id);
        CItem firstMatch = null;
        CItem[] result = null;
        int count = 0, i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i)) {
            if (key.of(item) != id || (matchDesc && ItemKey.DESCRIPTION.of(item) != descId)
                    || (unequipped && item.isEquipped())) continue;
            if (count == 0) {
                firstMatch = item;
            } else {
                if (result == null) {
                    int capacity = !unequipped && !matchDesc && rows instanceof ItemIndex.Multiple group
                            ? group.size : Math.min(size, 4);
                    result = new CItem[capacity];
                    result[0] = firstMatch;
                } else if (count == result.length) {
                    result = Arrays.copyOf(result, (int) Math.min((long) size, 2L * count));
                }
                result[count] = item;
            }
            count++;
        }
        if (count == 0) return NO_ITEMS;
        if (count == 1) return new CItem[] { firstMatch };
        return count == result.length ? result : Arrays.copyOf(result, count);
    }

    /** Recipe quantity query uses the existing list monitor and no temporary rows. */
    public synchronized long GetRecipeMaterialAmount(int classId, int enchant,
            boolean matchEnchant, boolean countInstances) {
        final Object rows = lookup(ItemKey.CLASS, classId);
        long total = 0L;
        int i = 0;
        for (CItem item = candidate(rows, null, 0); item != null; item = candidate(rows, item, ++i)) {
            if (item.isEquipped() || item.getItemId() != classId
                    || (matchEnchant && item.getEnchantLevel() != enchant)) continue;
            final int count = item.getCount();
            if (count > 0) total += countInstances && !item.isStackable() ? 1 : count;
        }
        return total;
    }

    private List<CItem> snapshotLocked() {
        if (snapshot == null) {
            if (size == 0) return snapshot = Collections.emptyList();
            final CItem[] rows = new CItem[size];
            int index = 0;
            for (CItem item = first; item != null; item = item.inventoryNext)
                rows[index++] = item;
            snapshot = Collections.unmodifiableList(Arrays.asList(rows));
        }
        return snapshot;
    }

    /** Immutable membership view; item state itself is not frozen. */
    public List<CItem> snapshot() {
        // Immutable membership snapshot: a volatile load safely publishes
        // the cached rows. A racing writer invalidates under its lock.
        final List<CItem> rows = snapshot;
        if (rows != null) return rows;
        synchronized (this) { return snapshotLocked(); }
    }
    @Override public Iterator<CItem> iterator() { return snapshot().iterator(); }
    @Override public ListIterator<CItem> listIterator(int index) { return snapshot().listIterator(index); }
    @Override public Spliterator<CItem> spliterator() { return snapshot().spliterator(); }
    @Override public void forEach(Consumer<? super CItem> action) { snapshot().forEach(action); }
    @Override public Object[] toArray() { return snapshot().toArray(); }
    @Override public <T> T[] toArray(T[] target) { return snapshot().toArray(target); }
    @Override public List<CItem> subList(int from, int to) { return snapshot().subList(from, to); }

    /** Legacy random order operation; do not use List.set to duplicate links. */
    public synchronized void shuffle() {
        if (size < 2) return;
        final CItem[] rows = snapshotLocked().toArray(new CItem[size]);
        for (int i = rows.length - 1; i > 0; i--) {
            final int j = GameRandom.nextInt(i + 1);
            final CItem tmp = rows[i]; rows[i] = rows[j]; rows[j] = tmp;
        }
        for (int i = 0; i < rows.length; i++) {
            rows[i].inventoryOrder = i;
            rows[i].inventoryPrev = i == 0 ? null : rows[i - 1];
            rows[i].inventoryNext = i == rows.length - 1 ? null : rows[i + 1];
        }
        first = rows[0]; last = rows[rows.length - 1]; snapshot = null;
        nextInventoryOrder = rows.length;
        clearIndexes();
        if (userState != null) userState.clearAmmunition();
        if (equipped != null) equipped.sort(INVENTORY_ORDER);
    }

    private void writeObject(ObjectOutputStream out) throws IOException {
        final List<CItem> rows = snapshot();
        out.writeInt(rows.size());
        for (CItem item : rows) out.writeObject(item);
    }

    private void readObject(ObjectInputStream in) throws IOException, ClassNotFoundException {
        final int count = in.readInt();
        if (count < 0) throw new IOException("Negative inventory size");
        for (int i = 0; i < count; i++) add((CItem) in.readObject());
    }
}
