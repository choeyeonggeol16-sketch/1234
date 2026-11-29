package l1j.server.server.model.character.itemreuse;

import java.util.Arrays;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.templates.L1EtcItem;

/** Session-local reuse deadlines keyed by a PC's shared item delay group. */
public final class SharedReuseDelaysOfItems {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    private int[] groups;
    private long[] deadlines;
    private int size;

    /** Record reuse after the existing owner has completed the item use. */
    public void UseDelayShareItem(L1ItemInstance item) {
        if (item != null && item.getItem() instanceof L1EtcItem etc && etc.getType2() == 0) {
            final int group = etc.get_delayid();
            final int delayMillis = etc.get_delaytime();
            if (group > 0 && delayMillis > 0) UseDelayShareItem(group, delayMillis);
        }
    }

    public synchronized boolean UseDelayShareItem(int group, int delayMillis) {
        return useAt(group, delayMillis, System.nanoTime());
    }

    boolean useAt(int group, int delayMillis, long now) {
        if (group <= 0 || delayMillis <= 0) return false;

        // Walk backward so a moved entry has already been examined.
        for (int i = size - 1; i >= 0; i--) {
            if (deadlines[i] - now <= 0) {
                removeAt(i);
            } else if (groups[i] == group) {
                return false;
            }
        }

        if (groups == null) {
            final int[] nextGroups = new int[2];
            final long[] nextDeadlines = new long[2];
            groups = nextGroups;
            deadlines = nextDeadlines;
        } else if (size == groups.length) {
            final int capacity = size * 2;
            final int[] nextGroups = Arrays.copyOf(groups, capacity);
            final long[] nextDeadlines = Arrays.copyOf(deadlines, capacity);
            groups = nextGroups;
            deadlines = nextDeadlines;
        }
        groups[size] = group;
        // delayMillis is an int, so this conversion fits in a signed long.
        deadlines[size] = now + delayMillis * NANOS_PER_MILLI;
        size++;
        return true;
    }

    /** Remaining milliseconds rounded up so zero always means reusable. */
    public synchronized long GetReuseRemainTime(int group) {
        if (size == 0 || group <= 0) return 0;
        return remainingAt(group, System.nanoTime());
    }

    long remainingAt(int group, long now) {
        for (int i = 0; i < size; i++) {
            if (groups[i] == group) {
                // Subtraction works across nanoTime's signed wraparound.
                final long remaining = deadlines[i] - now;
                return remaining > 0 ? 1 + (remaining - 1) / NANOS_PER_MILLI : 0;
            }
        }
        return 0;
    }

    public synchronized void RemoveReuseDelayAll() {
        size = 0;
        if (groups != null && groups.length > 8) {
            groups = null;
            deadlines = null;
        }
    }

    private void removeAt(int index) {
        final int last = --size;
        groups[index] = groups[last];
        deadlines[index] = deadlines[last];
    }
}
