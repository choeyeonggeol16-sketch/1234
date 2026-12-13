// 캐릭터가 인식한 주변 객체와 플레이어 목록을 관리한다.
package l1j.server.server.model;

import java.util.AbstractSet;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

import l1j.server.server.model.Instance.User;
import l1j.server.server.shared.CObjectHash;

public final class CKnownObjectContainer {
    private static final CWorldObject[] NO_OBJECTS = new CWorldObject[0];
    private static final User[] NO_PLAYERS = new User[0];
    private static final int INITIAL_CAPACITY = 16;
    private static final int PLAYER_INDEX_BUILD_COUNT = 16;
    private static final int MIN_RETAINED_PLAYER_CAPACITY = 16;
    public static final CKnownObjectContainer CLOSED = new CKnownObjectContainer(true);
    private CWorldObject single;
    private CWorldObject[] table;
    private int[] playerPositions;
    private User[] players;
    private int count;
    private int playerCount;
    private boolean closed;
    private CWorldObject[] objectSnapshot = NO_OBJECTS;
    private User[] playerSnapshot = NO_PLAYERS;
    private boolean objectsDirty;
    private boolean playersDirty;
    private Set<CWorldObject> objectsView;
    private Set<User> playersView;

    private static final int MAX_RETAINED_SCAN = 2048;
    private static final class ScanScratch {
        @SuppressWarnings("unchecked")
        ArrayList<CWorldObject>[] objects = (ArrayList<CWorldObject>[]) new ArrayList<?>[4];
        @SuppressWarnings("unchecked")
        ArrayList<User>[] players = (ArrayList<User>[]) new ArrayList<?>[4];
        int objectDepth;
        int playerDepth;
    }
    private static final ThreadLocal<ScanScratch> SCAN = ThreadLocal.withInitial(ScanScratch::new);

    public List<CWorldObject> borrowObjects() {
        final ScanScratch scratch = SCAN.get();
        final int depth = scratch.objectDepth;
        if (depth == scratch.objects.length)
            scratch.objects = Arrays.copyOf(scratch.objects, depth << 1);
        ArrayList<CWorldObject> result = scratch.objects[depth];
        if (result == null) scratch.objects[depth] = result = new ArrayList<>(64);
        scratch.objectDepth = depth + 1;
        try {
            synchronized (this) {
                result.ensureCapacity(count);
                if (single != null) result.add(single);
                else if (table != null)
                    for (CWorldObject obj : table) if (obj != null) result.add(obj);
            }
            return result;
        } catch (RuntimeException | Error failure) {
            result.clear();
            scratch.objectDepth = depth;
            throw failure;
        }
    }

    public static void releaseObjects(List<CWorldObject> result) {
        final ScanScratch scratch = SCAN.get();
        final int depth = scratch.objectDepth - 1;
        if (depth < 0 || scratch.objects[depth] != result)
            throw new IllegalStateException("Known-object scan released out of order");
        scratch.objectDepth = depth;
        if (result.size() > MAX_RETAINED_SCAN) scratch.objects[depth] = null;
        result.clear();
    }

    public List<User> borrowPlayers() {
        final ScanScratch scratch = SCAN.get();
        final int depth = scratch.playerDepth;
        if (depth == scratch.players.length)
            scratch.players = Arrays.copyOf(scratch.players, depth << 1);
        ArrayList<User> result = scratch.players[depth];
        if (result == null) scratch.players[depth] = result = new ArrayList<>(16);
        scratch.playerDepth = depth + 1;
        try {
            synchronized (this) {
                result.ensureCapacity(playerCount);
                if (single instanceof User pc) result.add(pc);
                else if (players != null)
                    for (int i = 0; i < playerCount; i++) result.add(players[i]);
            }
            return result;
        } catch (RuntimeException | Error failure) {
            result.clear();
            scratch.playerDepth = depth;
            throw failure;
        }
    }

    public static void releasePlayers(List<User> result) {
        final ScanScratch scratch = SCAN.get();
        final int depth = scratch.playerDepth - 1;
        if (depth < 0 || scratch.players[depth] != result)
            throw new IllegalStateException("Known-player scan released out of order");
        scratch.playerDepth = depth;
        if (result.size() > MAX_RETAINED_SCAN) scratch.players[depth] = null;
        result.clear();
    }
    public CKnownObjectContainer() {
        this(false);
    }

    private CKnownObjectContainer(boolean closed) {
        this.closed = closed;
    }

    private void expandSingle() {
        final CWorldObject[] indexed = new CWorldObject[INITIAL_CAPACITY];
        indexed[CObjectHash.mix32(System.identityHashCode(single)) & (INITIAL_CAPACITY - 1)] = single;
        if (single instanceof User pc) {
            players = new User[4];
            players[0] = pc;
        }
        table = indexed;
        single = null;
    }

    private int locate(CWorldObject obj, int hash) {
        if (table == null) return single == obj ? 0 : -1;
        final int mask = table.length - 1;
        int slot = CObjectHash.mix32(hash) & mask;
        while (table[slot] != null) {
            if (table[slot] == obj) return slot;
            slot = (slot + 1) & mask;
        }
        return ~slot;
    }

    public synchronized boolean contains(CWorldObject obj) {
        return obj != null && locate(obj, System.identityHashCode(obj)) >= 0;
    }

    public synchronized int size() {
        return count;
    }

    public synchronized int playerSize() {
        return playerCount;
    }

    public synchronized boolean add(CWorldObject obj) {
        if (closed || obj == null) return false;
        final int hash = System.identityHashCode(obj);
        if (table == null) {
            if (single == obj) return false;
            if (single == null) {
                single = obj;
                count = 1;
                objectsDirty = true;
                if (obj instanceof User) {
                    playerCount = 1;
                    playersDirty = true;
                }
                return true;
            }
            expandSingle();
        }
        int found = locate(obj, hash);
        if (found >= 0) return false;
        if ((count + 1) * 3 >= table.length * 2) {
            resize(table.length << 1);
            found = locate(obj, hash);
        }
        final int slot = ~found;
        table[slot] = obj;
        ++count;
        objectSnapshot = NO_OBJECTS;
        objectsDirty = true;
        if (obj instanceof User pc) {
            if (players == null) {
                players = new User[4];
            } else if (playerCount == players.length) {
                players = Arrays.copyOf(players, players.length << 1);
            }
            players[playerCount++] = pc;
            playerSnapshot = NO_PLAYERS;
            playersDirty = true;
            if (playerPositions != null) {
                setPosition(playerPositions, table.length, slot, playerCount);
            } else if (playerCount >= PLAYER_INDEX_BUILD_COUNT) {
                indexPlayers();
            }
        }
        return true;
    }

    private static int[] newPositions(int capacity) {
        return new int[capacity <= 256 ? capacity >>> 2 : capacity <= 65536 ? capacity >>> 1 : capacity];
    }

    private static int position(int[] index, int capacity, int slot) {
        if (capacity <= 256) return index[slot >>> 2] >>> ((slot & 3) << 3) & 0xff;
        if (capacity <= 65536) return index[slot >>> 1] >>> ((slot & 1) << 4) & 0xffff;
        return index[slot];
    }

    private static void setPosition(int[] index, int capacity, int slot, int value) {
        if (capacity > 65536) {
            index[slot] = value;
            return;
        }
        final boolean compact = capacity <= 256;
        final int word = compact ? slot >>> 2 : slot >>> 1;
        final int shift = compact ? (slot & 3) << 3 : (slot & 1) << 4;
        final int mask = (compact ? 0xff : 0xffff) << shift;
        index[word] = (index[word] & ~mask) | (value << shift);
    }

    private void indexPlayers() {
        final int[] positions = newPositions(table.length);
        for (int i = 0; i < playerCount; i++) {
            final User pc = players[i];
            setPosition(positions, table.length, locate(pc, System.identityHashCode(pc)), i + 1);
        }
        playerPositions = positions;
    }

    private int findPlayer(CWorldObject obj) {
        for (int i = playerCount - 1; i >= 0; i--) {
            if (players[i] == obj) return i;
        }
        throw new IllegalStateException("Known player missing from player array");
    }

    private void resize(int capacity) {
        final CWorldObject[] old = table;
        final int[] oldPositions = playerPositions;
        table = new CWorldObject[capacity];
        playerPositions = oldPositions == null ? null : newPositions(capacity);
        final int mask = capacity - 1;
        for (int i = 0; i < old.length; i++) {
            final CWorldObject obj = old[i];
            if (obj == null) continue;
            int slot = CObjectHash.mix32(System.identityHashCode(obj)) & mask;
            while (table[slot] != null) slot = (slot + 1) & mask;
            table[slot] = obj;
            if (playerPositions != null && obj instanceof User)
                setPosition(playerPositions, capacity, slot, position(oldPositions, old.length, i));
        }
    }

    public synchronized boolean remove(CWorldObject obj) {
        if (closed || obj == null) return false;
        final int slot = locate(obj, System.identityHashCode(obj));
        if (slot < 0) return false;
        if (single != null) {
            clear();
            objectsDirty = true;
            return true;
        }
        final boolean removedPlayer = obj instanceof User;
        if (removedPlayer) {
            final int index = playerPositions == null ? findPlayer(obj) : position(playerPositions, table.length, slot) - 1;
            final int last = --playerCount;
            final User swapped = players[last];
            players[index] = swapped;
            players[last] = null;
            if (playerPositions != null) {
                if (playerCount == 0) {
                    playerPositions = null;
                } else if (index != last) {
                    final int swappedSlot = locate(swapped, System.identityHashCode(swapped));
                    setPosition(playerPositions, table.length, swappedSlot, index + 1);
                }
            }
            playerSnapshot = NO_PLAYERS;
            playersDirty = true;
        }
        removeSlot(slot);
        --count;
        objectSnapshot = NO_OBJECTS;
        objectsDirty = true;
        if (count == 0) {
            table = null;
            playerPositions = null;
            players = null;
        } else {
            if (table.length > 64 && count < (table.length >>> 3)) resize(table.length >>> 1);
            if (removedPlayer && players.length > MIN_RETAINED_PLAYER_CAPACITY
                && playerCount <= (players.length >>> 2)) {
                players = Arrays.copyOf(players, players.length >>> 1);
            }
        }
        return true;
    }

    private void removeSlot(int hole) {
        final int mask = table.length - 1;
        for (int scan = (hole + 1) & mask; table[scan] != null; scan = (scan + 1) & mask) {
            final CWorldObject obj = table[scan];
            final int home = CObjectHash.mix32(System.identityHashCode(obj)) & mask;
            if (((hole - home) & mask) < ((scan - home) & mask)) {
                table[hole] = obj;
                if (playerPositions != null)
                    setPosition(playerPositions, table.length, hole, position(playerPositions, table.length, scan));
                hole = scan;
            }
        }
        table[hole] = null;
        if (playerPositions != null) setPosition(playerPositions, table.length, hole, 0);
    }

    public synchronized void clear() {
        if (closed) return;
        single = null;
        table = null;
        playerPositions = null;
        players = null;
        count = 0;
        playerCount = 0;
        objectSnapshot = NO_OBJECTS;
        playerSnapshot = NO_PLAYERS;
        objectsDirty = false;
        playersDirty = false;
    }

    public synchronized void close() {
        if (!closed) {
            clear();
            closed = true;
        }
    }

    public synchronized CWorldObject[] objectsSnapshot() {
        if (!objectsDirty) return objectSnapshot;
        final CWorldObject[] snapshot = new CWorldObject[count];
        int n = 0;
        if (single != null) snapshot[n++] = single;
        else if (table != null) {
            for (CWorldObject obj : table) if (obj != null) snapshot[n++] = obj;
        }
        objectSnapshot = snapshot;
        objectsDirty = false;
        return snapshot;
    }

    public synchronized User[] playersSnapshot() {
        if (!playersDirty) return playerSnapshot;
        playerSnapshot = playerCount == 0 ? NO_PLAYERS
            : single instanceof User pc ? new User[]{pc} : Arrays.copyOf(players, playerCount);
        playersDirty = false;
        return playerSnapshot;
    }

    public synchronized Set<CWorldObject> objectsView() {
        if (objectsView == null) objectsView = new View<>(false);
        return objectsView;
    }

    public synchronized Set<User> playersView() {
        if (playersView == null) playersView = new View<>(true);
        return playersView;
    }

    private final class View<T extends CWorldObject> extends AbstractSet<T> {
        private final boolean playersOnly;
        View(boolean playersOnly) {
            this.playersOnly = playersOnly;
        }
        @Override public int size() { return playersOnly ? playerSize() : CKnownObjectContainer.this.size(); }
        @Override public boolean contains(Object obj) {
            if (!(obj instanceof CWorldObject)) return false;
            return (!playersOnly || obj instanceof User)
                && CKnownObjectContainer.this.contains((CWorldObject) obj);
        }
        @Override public boolean add(T obj) {
            return (!playersOnly || obj instanceof User) && CKnownObjectContainer.this.add(obj);
        }
        @Override public boolean remove(Object obj) {
            return contains(obj) && CKnownObjectContainer.this.remove((CWorldObject) obj);
        }
        @Override public void clear() {
            if (!playersOnly) {
                CKnownObjectContainer.this.clear();
                return;
            }
            for (User pc : playersSnapshot()) CKnownObjectContainer.this.remove(pc);
        }
        @Override public Iterator<T> iterator() {
            final CWorldObject[] snapshot = playersOnly ? playersSnapshot() : objectsSnapshot();
            return new Iterator<>() {
                private int cursor;
                private CWorldObject previous;
                @Override public boolean hasNext() { return cursor < snapshot.length; }
                @Override @SuppressWarnings("unchecked") public T next() {
                    if (!hasNext()) throw new NoSuchElementException();
                    return (T) (previous = snapshot[cursor++]);
                }
                @Override public void remove() {
                    if (previous == null) throw new IllegalStateException();
                    CKnownObjectContainer.this.remove(previous);
                    previous = null;
                }
            };
        }
    }
}
