package l1j.server.server.model.monsterbook;

import java.util.Arrays;

/**
 * One character's cards or achievements, guarded by the owning book.
 * The keys need not be dense or limited to the current catalogue. Store a
 * 64-bit occupancy mask per populated group of 64 IDs. Values are contiguous
 * in signed ID order for snapshot and login batches. Only the first encounter
 * of a key moves values; progress updates and replacements keep their slots.
 */
final class BookIndex<T> {
    private static final int SHIFT = 6;
    private int[] groups = new int[4];
    private int[] offsets = new int[4];
    private long[] masks = new long[4];
    private Object[] values = new Object[4];
    private int groupCount;
    private int size;

    private int findGroup(int group) {
        if (group >= 0 && group < groupCount && groups[group] == group) return group;
        return Arrays.binarySearch(groups, 0, groupCount, group);
    }

    int size() { return size; }

    @SuppressWarnings("unchecked")
    T at(int index) { return (T) values[index]; }

    T get(int id) {
        int group = findGroup(id >> SHIFT);
        if (group < 0) return null;
        long bit = 1L << (id & 63);
        long mask = masks[group];
        if ((mask & bit) == 0) return null;
        return at(offsets[group] + Long.bitCount(mask & (bit - 1)));
    }

    T put(int id, T value) {
        int number = id >> SHIFT;
        int group = findGroup(number);
        if (group < 0) {
            group = ~group;
            addGroup(group, number);
        }
        long bit = 1L << (id & 63);
        int index = offsets[group] + Long.bitCount(masks[group] & (bit - 1));
        if ((masks[group] & bit) != 0) {
            T previous = at(index);
            values[index] = value;
            return previous;
        }
        if (size == values.length) values = Arrays.copyOf(values, size + size / 2);
        if (index < size) {
            System.arraycopy(values, index, values, index + 1, size - index);
            for (int g = group + 1; g < groupCount; g++) offsets[g]++;
        }
        values[index] = value;
        masks[group] |= bit;
        size++;
        return null;
    }

    private void addGroup(int index, int number) {
        if (groupCount == groups.length) {
            int capacity = groupCount + groupCount / 2;
            groups = Arrays.copyOf(groups, capacity);
            offsets = Arrays.copyOf(offsets, capacity);
            masks = Arrays.copyOf(masks, capacity);
        }
        int tail = groupCount - index;
        if (tail > 0) {
            System.arraycopy(groups, index, groups, index + 1, tail);
            System.arraycopy(offsets, index, offsets, index + 1, tail);
            System.arraycopy(masks, index, masks, index + 1, tail);
        } else {
            offsets[index] = size;
        }
        groups[index] = number;
        masks[index] = 0;
        groupCount++;
    }

    int[] keys() {
        int[] result = new int[size];
        int index = 0;
        for (int g = 0; g < groupCount; g++) {
            for (long bits = masks[g]; bits != 0; bits &= bits - 1)
                result[index++] = (groups[g] << SHIFT) | Long.numberOfTrailingZeros(bits);
        }
        return result;
    }
}
