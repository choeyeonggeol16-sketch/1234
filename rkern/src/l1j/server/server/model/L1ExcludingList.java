package l1j.server.server.model;

import java.util.Arrays;

import l1j.server.server.datatables.CharacterTable;

/** Session-owned block list. Only committed changes are published to packet readers. */
public final class L1ExcludingList {
    public static final int CHAT = 0;
    public static final int LETTER = 1;
    public static final int WIRE_LIMIT = 255;
    private static final Entry[] EMPTY = new Entry[0];
    private static final String[] NO_NAMES = new String[0];

    public record Entry(int type, int id, String name) {
        public String displayName() {
            if (id == 0) return name;
            final var current = CharacterTable.getInstance().getCharNameById(id);
            return current == null ? name : current.getName();
        }
    }

    private volatile Entry[] entries = EMPTY;
    private boolean changePending;

    public synchronized boolean beginChange() {
        if (changePending) return false;
        changePending = true;
        return true;
    }

    public synchronized void finishChange() {
        changePending = false;
    }

    public Entry find(int type, int id, String name) {
        Entry fallback = null;
        for (Entry entry : entries) {
            if (entry.type() != type) continue;
            if (entry.id() > 0) {
                if (id == entry.id() || (id == 0 && entry.name().equalsIgnoreCase(name))) return entry;
            } else if (entry.name().equalsIgnoreCase(name)) fallback = entry;
        }
        return fallback;
    }

    public Entry findLegacy(int type, String name) {
        for (Entry entry : entries)
            if (entry.type() == type && entry.id() == 0 && entry.name().equalsIgnoreCase(name)) return entry;
        return null;
    }

    public int size(int type) {
        Entry[] snapshot = entries;
        int count = 0;
        for (Entry entry : snapshot)
            if (entry.type() == type && !duplicateLegacy(snapshot, entry)) count++;
        return count;
    }

    private static boolean duplicateLegacy(Entry[] snapshot, Entry entry) {
        if (entry.id() != 0) return false;
        for (Entry other : snapshot) {
            if (other.type() == entry.type() && other.id() != 0
                    && entry.name().equalsIgnoreCase(other.displayName())) return true;
        }
        return false;
    }

    public String[] getExcludeList(int type) {
        Entry[] snapshot = entries;
        if (snapshot.length == 0) return NO_NAMES;
        String[] names = new String[Math.min(snapshot.length, WIRE_LIMIT)];
        int count = 0;
        for (Entry entry : snapshot) {
            if (entry.type() != type || duplicateLegacy(snapshot, entry)) continue;
            names[count++] = entry.displayName();
            if (count == names.length) break;
        }
        return count == names.length ? names : Arrays.copyOf(names, count);
    }

    public synchronized void add(Entry entry) {
        if (entry.type() != CHAT && entry.type() != LETTER || entry.name() == null || entry.name().isEmpty()) return;
        // Keep both persisted keys if an old name-only row overlaps an ID row.
        for (Entry current : entries)
            if (current.type() == entry.type() && current.id() == entry.id()) return;
        Entry[] copy = Arrays.copyOf(entries, entries.length + 1);
        copy[copy.length - 1] = entry;
        entries = copy;
    }

    public synchronized void remove(Entry entry, Entry legacy) {
        Entry[] snapshot = entries;
        int removed = 0;
        for (Entry current : snapshot)
            if (current.equals(entry) || current.equals(legacy)) removed++;
        if (removed == 0) return;

        Entry[] copy = new Entry[snapshot.length - removed];
        int count = 0;
        for (Entry current : snapshot)
            if (!current.equals(entry) && !current.equals(legacy)) copy[count++] = current;
        entries = copy;
    }
}
