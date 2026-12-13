package l1j.server.server.model.character.itemreuse;

import java.util.Arrays;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.templates.CEtcItem;

/** Session-local reuse deadlines keyed by a PC's shared item delay group. */
public final class SharedReuseDelaysOfItems {
    private static final long NANOS_PER_MILLI = 1_000_000L;

    // Store the 32-bit group and both halves of the 64-bit monotonic deadline
    // together. Only complete records are exposed by the synchronized methods.
    private static final int WORDS = 3;
    private int[] entries;
    private int usedWords;

    private long deadline(int offset) {
        return ((long) entries[offset + 1] << 32) | Integer.toUnsignedLong(entries[offset + 2]);
    }

    /** Record reuse after the existing owner has completed the item use. */
    public void UseDelayShareItem(CItem item) {
        if (item != null && item.getItem() instanceof CEtcItem etc && etc.getType2() == 0) {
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
        for (int i = usedWords - WORDS; i >= 0; i -= WORDS) {
            if (deadline(i) - now <= 0) {
                removeAt(i);
            } else if (entries[i] == group) {
                return false;
            }
        }

        if (entries == null) {
            entries = new int[2 * WORDS];
        } else if (usedWords == entries.length) {
            entries = Arrays.copyOf(entries, usedWords * 2);
        }
        final long end = now + delayMillis * NANOS_PER_MILLI;
        entries[usedWords] = group;
        entries[usedWords + 1] = (int) (end >>> 32);
        entries[usedWords + 2] = (int) end;
        usedWords += WORDS;
        return true;
    }

    /** Remaining milliseconds rounded up so zero always means reusable. */
    public synchronized long GetReuseRemainTime(int group) {
        if (usedWords == 0 || group <= 0) return 0;
        return remainingAt(group, System.nanoTime());
    }

    long remainingAt(int group, long now) {
        for (int i = 0; i < usedWords; i += WORDS) {
            if (entries[i] == group) {
                // Subtraction works across nanoTime's signed wraparound.
                final long remaining = deadline(i) - now;
                return remaining > 0 ? 1 + (remaining - 1) / NANOS_PER_MILLI : 0;
            }
        }
        return 0;
    }

    public synchronized void RemoveReuseDelayAll() {
        usedWords = 0;
        if (entries != null && entries.length > 8 * WORDS) entries = null;
    }

    private void removeAt(int offset) {
        usedWords -= WORDS;
        if (offset != usedWords) System.arraycopy(entries, usedWords, entries, offset, WORDS);
    }
}
