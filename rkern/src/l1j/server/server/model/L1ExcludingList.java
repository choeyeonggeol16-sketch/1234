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
        for (Entry entry : entries) {
            if (entry.type() == type && (id > 0 && entry.id() > 0
                    ? id == entry.id() : entry.name().equalsIgnoreCase(name))) return entry;
        }
        return null;
    }

    public int size(int type) {
        int count = 0;
        for (Entry entry : entries) if (entry.type() == type) count++;
        return count;
    }

    public String[] getExcludeList(int type) {
        Entry[] snapshot = entries;
        if (snapshot.length == 0) return NO_NAMES;
        String[] names = new String[Math.min(snapshot.length, WIRE_LIMIT)];
        int count = 0;
        for (Entry entry : snapshot) {
            if (entry.type() != type) continue;
            names[count++] = entry.displayName();
            if (count == names.length) break;
        }
        return count == names.length ? names : Arrays.copyOf(names, count);
    }

    public synchronized void add(Entry entry) {
        if (entry.type() != CHAT && entry.type() != LETTER || entry.name() == null || entry.name().isEmpty()) return;
        if (find(entry.type(), entry.id(), entry.name()) != null) return;
        Entry[] copy = Arrays.copyOf(entries, entries.length + 1);
        copy[copy.length - 1] = entry;
        entries = copy;
    }

    public synchronized void remove(Entry entry) {
        Entry[] snapshot = entries;
        for (int i = 0; i < snapshot.length; i++) {
            if (!entry.equals(snapshot[i])) continue;
            Entry[] copy = Arrays.copyOf(snapshot, snapshot.length - 1);
            System.arraycopy(snapshot, i + 1, copy, i, snapshot.length - i - 1);
            entries = copy;
            return;
        }
    }
}
