package l1j.server.server.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import l1j.server.server.model.character.CYieldLock;

public final class HateInfoList {
    private static final HateInfoList EMPTY = new HateInfoList();

    public static HateInfoList orEmpty(HateInfoList list) {
        return list == null ? EMPTY : list;
    }

    // One lazy open-addressed table per list. One CYieldLock protects BOTH arrays
    // and both signed 32-bit metrics; no character/controller lock is acquired.
    private L1Character[] keys;
    private long[] values;
    private volatile int size;
    private volatile CYieldLock lock;
    private static final VarHandle LOCK;
    static {
        try { LOCK = MethodHandles.lookup().findVarHandle(HateInfoList.class, "lock", CYieldLock.class); }
        catch (ReflectiveOperationException e) { throw new ExceptionInInitializerError(e); }
    }
    // Idle lists allocate neither a table nor a lock. Once installed, lock identity is stable.
    private CYieldLock writeLock() {
        CYieldLock l = lock;
        if (l != null) return l;
        if (this == EMPTY) throw new UnsupportedOperationException("Cannot add to the shared empty hate list");
        CYieldLock candidate = new CYieldLock();
        l = (CYieldLock) LOCK.compareAndExchange(this, null, candidate);
        return l == null ? candidate : l;
    }

    private static long pack(int first, int second) {
        return ((long) first << 32) | (second & 0xffffffffL);
    }

    private static int first(long pair) { return (int) (pair >> 32); }
    private static int second(long pair) { return (int) pair; }
    private static int metric(long pair, int mode) {
        return mode == 0 ? first(pair) : second(pair);
    }

    private static int hash(L1Character key) {
        final int h = key.hashCode();
        return h ^ (h >>> 16);
    }

    // Returns an occupied matching slot or the first empty slot. At least
    // one quarter of the table is empty, including after removals.
    private static int find(L1Character[] table, L1Character key) {
        final int mask = table.length - 1;
        int slot = hash(key) & mask;
        L1Character found;
        while ((found = table[slot]) != null && found != key && !key.equals(found)) {
            slot = (slot + 1) & mask;
        }
        return slot;
    }

    private void resize(int capacity) {
        final L1Character[] newKeys = new L1Character[capacity];
        final long[] newValues = new long[capacity];
        if (keys != null) {
            for (int i = 0; i < keys.length; i++) {
                final L1Character key = keys[i];
                if (key != null) {
                    final int slot = find(newKeys, key);
                    newKeys[slot] = key;
                    newValues[slot] = values[i];
                }
            }
        }
        keys = newKeys;
        values = newValues;
    }

    public void AddHateInfo(L1Character cha, int hate) {
        AddHateInfo(cha, hate, 0, true);
    }

    // HateInfoList::AddHateInfo: two independent signed int counters.
    // Repeated updates allocate neither entries nor boxed values.
    public void AddHateInfo(L1Character cha, int firstValue, int secondValue,
            boolean accumulate) {
        if (cha == null) return;
        final CYieldLock guard = writeLock();
        guard.lock();
        try {
            addHateInfoInternal(cha, firstValue, secondValue, accumulate, false);
        } finally { guard.unlock(); }
    }

    public void AddDropContribution(L1Character cha, int hate, int damage) {
        if (cha == null) return;
        final CYieldLock guard = writeLock();
        guard.lock();
        try {
            addHateInfoInternal(cha, hate, damage, true, true);
        } finally { guard.unlock(); }
    }

    private void addHateInfoInternal(L1Character cha, int firstValue, int secondValue,
            boolean accumulate, boolean saturateDamage) {
        if (keys == null) resize(4);
        int slot = find(keys, cha);
        if (keys[slot] != null) {
            final long old = values[slot];
            values[slot] = accumulate
                    ? pack(first(old) + firstValue, saturateDamage
                            ? (int) Math.min(Integer.MAX_VALUE, (long) second(old) + secondValue)
                            : second(old) + secondValue)
                    : pack(firstValue, secondValue);
            return;
        }
        if (size >= keys.length - (keys.length >>> 2)) {
            if (keys.length >= (1 << 30)) throw new OutOfMemoryError("Hate table capacity");
            resize(keys.length << 1);
            slot = find(keys, cha);
        }
        keys[slot] = cha;
        values[slot] = pack(firstValue, secondValue);
        size++;
    }

    public boolean ContainsCreature(L1Character cha) {
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return false;
        guard.lock();
        try {
            return cha != null && keys != null && keys[find(keys, cha)] != null;
        } finally { guard.unlock(); }
    }

    // Backward-shift deletion: no tombstones, no retained character references.
    private void removeAt(int hole) {
        final int mask = keys.length - 1;
        for (int scan = (hole + 1) & mask; keys[scan] != null; scan = (scan + 1) & mask) {
            final int home = hash(keys[scan]) & mask;
            if (((hole - home) & mask) < ((scan - home) & mask)) {
                keys[hole] = keys[scan];
                values[hole] = values[scan];
                hole = scan;
            }
        }
        keys[hole] = null;
        values[hole] = 0L;
        size--;
    }

    public void RemoveByCreature(L1Character cha) {
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return;
        guard.lock();
        try {
            if (cha == null || keys == null) return;
            final int slot = find(keys, cha);
            if (keys[slot] != null) removeAt(slot);
        } finally { guard.unlock(); }
    }

    public void RemoveAllHateInfo() {
        final CYieldLock guard = lock;
        if (guard == null) return;
        guard.lock();
        try {
            keys = null;
            values = null;
            size = 0;
        } finally { guard.unlock(); }
    }

    public boolean IsEmpty() { return size == 0; }
    public int GetCount() { return size; }

    // Recheck the current slot after a deletion because a later key may have
    // shifted into it. Run before ranking so every surviving entry is visited once.
    private void purgeDead() {
        for (int i = 0; keys != null && i < keys.length && size != 0;) {
            final L1Character target = keys[i];
            if (target != null && (target.isDead() || target.getCurrentHp() <= 0)) {
                removeAt(i);
            } else {
                i++;
            }
        }
    }

    private L1Character getExtreme(int mode, boolean maximum) {
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return null;
        guard.lock();
        try {
            if (mode != 0 && mode != 1 || size == 0) return null;
            return selectExtreme(mode, maximum, true);
        } finally { guard.unlock(); }
    }

    // Common live-target case: one traversal. If deletion shifts slots, retain
    // the old post-purge tie order by selecting over the final table layout.
    private L1Character selectExtreme(int mode, boolean maximum, boolean prune) {
        if (size == 0) return null;
        L1Character result = null;
        int best = 0;
        for (int i = 0; i < keys.length; i++) {
            final L1Character target = keys[i];
            if (target == null) continue;
            if (prune && (target.isDead() || target.getCurrentHp() <= 0)) {
                purgeDead();
                return selectExtreme(mode, maximum, false);
            }
            final int value = metric(values[i], mode);
            if (result == null || (maximum ? value > best : value < best)) {
                result = target;
                best = value;
            }
        }
        return result;
    }

    public L1Character GetMaxElement(int mode) { return getExtreme(mode, true); }
    public L1Character GetMaxElement() { return GetMaxElement(0); }
    public L1Character GetMinElement(int mode) { return getExtreme(mode, false); }

    public L1Character GetClosest(L1Character origin) {
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return null;
        guard.lock();
        try {
            if (origin == null || size == 0) return null;
            return selectClosest(origin, true);
        } finally { guard.unlock(); }
    }
    private L1Character selectClosest(L1Character origin, boolean prune) {
        if (size == 0) return null;
        L1Character result = null;
        long best = Long.MAX_VALUE;
        final int mapId = origin.getMapId(), x = origin.getX(), y = origin.getY();
        for (L1Character target : keys) {
            if (target == null) continue;
            if (prune && (target.isDead() || target.getCurrentHp() <= 0)) {
                purgeDead();
                return selectClosest(origin, false);
            }
            if (target == origin || target.getMapId() != mapId) continue;
            long dx = (long) target.getX() - x, dy = (long) target.getY() - y;
            long dist = dx * dx + dy * dy;
            if (result == null || dist < best) { result = target; best = dist; }
        }
        return result;
    }

    // Cold ranking path: sort signed metric + slot index, not boxed Map.Entry objects.
    public L1Character GetNthElement(int mode, int index, boolean ascending) {
        if ((mode != 0 && mode != 1) || index < 0 || size == 0) return null;
        final Snapshot snapshot;
        final CYieldLock guard = lock;
        guard.lock();
        try {
            purgeDead();
            snapshot = snapshotLocked();
        } finally { guard.unlock(); }
        final int n = snapshot.GetCount();
        if (n == 0) return null;
        final long[] ranks = new long[n];
        for (int i = 0; i < n; i++) ranks[i] = pack(metric(snapshot.getPair(i), mode), i);
        // NC sorts its copied HateInfo vector outside the critical section.
        Arrays.sort(ranks);
        final int nth = Math.min(index, n - 1);
        return snapshot.GetCreature(second(ranks[ascending ? nth : n - 1 - nth]));
    }

    public int GetHateValue(L1Character cha) { return GetHateValue(cha, 0); }

    public int GetHateValue(L1Character cha, int mode) {
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return 0;
        guard.lock();
        try {
            if ((mode != 0 && mode != 1) || cha == null || keys == null) return 0;
            final int slot = find(keys, cha);
            return keys[slot] == null ? 0 : metric(values[slot], mode);
        } finally { guard.unlock(); }
    }

    /** Absence must remain distinct from zero or negative hate. */
    public boolean ContainsNonPositiveHate(L1Character creature) {
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return false;
        guard.lock();
        try {
            if (creature == null || keys == null) return false;
            int slot = find(keys, creature);
            return keys[slot] != null && first(values[slot]) <= 0;
        } finally { guard.unlock(); }
    }
    public void EnsureHateInfo(L1Character creature) {
        if (creature == null) return;
        final CYieldLock guard = writeLock();
        guard.lock();
        try {
            if (keys == null) resize(4);
            int slot = find(keys, creature);
            if (keys[slot] != null) return;
            if (size >= keys.length - (keys.length >>> 2)) {
                if (keys.length >= (1 << 30)) throw new OutOfMemoryError("Hate table capacity");
                resize(keys.length << 1);
                slot = find(keys, creature);
            }
            keys[slot] = creature;
            values[slot] = 0;
            size++;
        } finally { guard.unlock(); }
    }
    public void CopyCreaturesTo(ArrayList<L1Character> out) {
        out.clear();
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return;
        guard.lock();
        try {
            out.ensureCapacity(size);
            if (size != 0) for (L1Character key : keys) if (key != null) out.add(key);
        } finally { guard.unlock(); }
    }
    public Snapshot CopySnapshot() {
        final CYieldLock guard = lock;
        if (guard == null || size == 0) return Snapshot.EMPTY;
        guard.lock();
        try {
            return snapshotLocked();
        } finally { guard.unlock(); }
    }
    private Snapshot snapshotLocked() {
        if (size == 0) return Snapshot.EMPTY;
        if (size == 1) {
            int slot = 0;
            while (keys[slot] == null) slot++;
            return new SingleSnapshot(keys[slot], values[slot]);
        }
        L1Character[] actors = new L1Character[size];
        long[] pairs = new long[size];
        int n = 0;
        for (int i = 0; i < keys.length; i++) {
            if (keys[i] != null) { actors[n] = keys[i]; pairs[n++] = values[i]; }
        }
        return new ArraySnapshot(actors, pairs);
    }

    public static sealed abstract class Snapshot {
        private static final Snapshot EMPTY = new ArraySnapshot(new L1Character[0], new long[0]);

        private Snapshot() {}

        public static Snapshot Single(L1Character actor, int hate, int temp) {
            return new SingleSnapshot(actor, pack(hate, temp));
        }

        public abstract int GetCount();
        public abstract L1Character GetCreature(int index);

        abstract long getPair(int index);

        public final int GetHateValue(int index) { return first(getPair(index)); }
        public final int GetTemp(int index) { return second(getPair(index)); }
    }

    private static final class SingleSnapshot extends Snapshot {
        private final L1Character actor;
        private final long pair;

        private SingleSnapshot(L1Character actor, long pair) {
            this.actor = actor;
            this.pair = pair;
        }

        @Override public int GetCount() { return 1; }

        @Override public L1Character GetCreature(int index) {
            checkIndex(index);
            return actor;
        }

        @Override long getPair(int index) {
            checkIndex(index);
            return pair;
        }

        private static void checkIndex(int index) {
            if (index != 0) {
                throw new ArrayIndexOutOfBoundsException("Index " + index + " out of bounds for length 1");
            }
        }
    }

    private static final class ArraySnapshot extends Snapshot {
        private final L1Character[] actors;
        private final long[] pairs;

        private ArraySnapshot(L1Character[] actors, long[] pairs) {
            this.actors = actors;
            this.pairs = pairs;
        }

        @Override public int GetCount() { return actors.length; }
        @Override public L1Character GetCreature(int index) { return actors[index]; }
        @Override long getPair(int index) { return pairs[index]; }
    }
}
