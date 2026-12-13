package l1j.server.server.model;

import java.util.AbstractCollection;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;
import java.util.function.BiConsumer;

/**
 * Very small int-key map.
 *
 * Intended for per-character collections whose normal cardinality is 0~a few.
 * No hash table, no per-entry Node, and no stored Integer key objects.
 *
 * Iterators see the members present when iteration starts. Callbacks can
 * remove their own actor without skipping the entry swapped into its slot.
 * Share the value array across reads and detach on the next write. Never
 * hold the collection lock across actor callbacks.
 */
public final class CSmallIntMap<V> extends AbstractMap<Integer, V> {

    private static final int[] EMPTY_KEYS = new int[0];
    private static final Object[] EMPTY_VALUES = new Object[0];

    private int[] keys;
    private Object[] values;
    private int size;
    private boolean sharedValues;

    private transient Set<Map.Entry<Integer, V>> entrySet;
    private transient Collection<V> valuesView;

    public CSmallIntMap() {
        this(0);
    }

    public CSmallIntMap(int initialCapacity) {
        if (initialCapacity <= 0) {
            keys = EMPTY_KEYS;
            values = EMPTY_VALUES;
        } else {
            keys = new int[initialCapacity];
            values = new Object[initialCapacity];
        }
    }

    public synchronized V put(int key, V value) {
        if (value == null) {
            throw new NullPointerException("value");
        }

        final int n = size;
        for (int i = 0; i < n; i++) {
            if (keys[i] == key) {
                @SuppressWarnings("unchecked")
                final V old = (V) values[i];
                if (old == value) return old;
                detachValues();
                values[i] = value;
                return old;
            }
        }

        ensureCapacity(n + 1);
        keys[n] = key;
        values[n] = value;
        size = n + 1;
        return null;
    }

    @Override
    public V put(Integer key, V value) {
        if (key == null) {
            throw new NullPointerException("key");
        }
        return put(key.intValue(), value);
    }

    public synchronized V get(int key) {
        final int n = size;
        for (int i = 0; i < n; i++) {
            if (keys[i] == key) {
                @SuppressWarnings("unchecked")
                final V value = (V) values[i];
                return value;
            }
        }
        return null;
    }

    @Override
    public synchronized V get(Object key) {
        return key instanceof Integer ? get(((Integer) key).intValue()) : null;
    }

    public synchronized boolean containsKey(int key) {
        final int n = size;
        for (int i = 0; i < n; i++) {
            if (keys[i] == key) {
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized boolean containsKey(Object key) {
        return key instanceof Integer && containsKey(((Integer) key).intValue());
    }

    public synchronized V remove(int key) {
        final int n = size;
        for (int i = 0; i < n; i++) {
            if (keys[i] == key) {
                @SuppressWarnings("unchecked")
                final V old = (V) values[i];
                removeAt(i, n);
                return old;
            }
        }
        return null;
    }

    @Override
    public synchronized V remove(Object key) {
        return key instanceof Integer ? remove(((Integer) key).intValue()) : null;
    }

    public synchronized boolean remove(int key, V expected) {
        final int n = size;
        for (int i = 0; i < n; i++) {
            if (keys[i] == key && values[i] == expected) {
                removeAt(i, n);
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized boolean remove(Object key, Object value) {
        if (!(key instanceof Integer)) {
            return false;
        }

        final int k = ((Integer) key).intValue();
        final int n = size;
        for (int i = 0; i < n; i++) {
            final Object current = values[i];
            if (keys[i] == k && (current == value || (current != null && current.equals(value)))) {
                removeAt(i, n);
                return true;
            }
        }
        return false;
    }

    @Override
    public synchronized int size() {
        return size;
    }

    @Override
    public synchronized boolean isEmpty() {
        return size == 0;
    }

    @Override
    public synchronized void clear() {
        if (sharedValues || keys.length > 8) {
            keys = EMPTY_KEYS;
            values = EMPTY_VALUES;
            sharedValues = false;
        } else {
            Arrays.fill(values, 0, size, null);
        }
        size = 0;
    }

    /**
     * Visit a snapshot in values() order, outside the lock. Passing the argument
     * explicitly lets callers reuse a non-capturing action on every traversal.
     */
    public <T> void forEachValue(T argument, BiConsumer<? super V, ? super T> action) {
        if (action == null) throw new NullPointerException("action");
        final Object[] snapshot;
        final int count;
        synchronized (this) {
            count = size;
            if (count == 0) return;
            sharedValues = true;
            snapshot = values;
        }
        for (int i = 0; i < count; i++) {
            @SuppressWarnings("unchecked")
            final V value = (V) snapshot[i];
            action.accept(value, argument);
        }
    }

    @Override
    public Collection<V> values() {
        synchronized (this) {
            if (valuesView == null) valuesView = new Values();
            return valuesView;
        }
    }

    @Override
    public Set<Map.Entry<Integer, V>> entrySet() {
        synchronized (this) {
            if (entrySet == null) entrySet = new Entries();
            return entrySet;
        }
    }

    private void detachValues() {
        if (sharedValues) {
            values = values.clone();
            sharedValues = false;
        }
    }

    private void ensureCapacity(int needed) {
        final int current = keys.length;
        if (needed <= current) {
            detachValues();
            return;
        }

        int next = current == 0 ? 2 : current << 1;
        if (next < needed) {
            next = needed;
        }

        final int[] newKeys = new int[next];
        final Object[] newValues = new Object[next];

        System.arraycopy(keys, 0, newKeys, 0, size);
        System.arraycopy(values, 0, newValues, 0, size);

        keys = newKeys;
        values = newValues;
        sharedValues = false;
    }

    private void removeAt(int index, int oldSize) {
        if (oldSize == 1 && sharedValues) {
            clear();
            return;
        }
        detachValues();
        final int last = oldSize - 1;
        if (index != last) {
            keys[index] = keys[last];
            values[index] = values[last];
        }
        values[last] = null;
        size = last;
    }

    private final class Values extends AbstractCollection<V> {
        @Override
        public int size() {
            return CSmallIntMap.this.size();
        }

        @Override
        public void clear() {
            CSmallIntMap.this.clear();
        }

        @Override
        public Iterator<V> iterator() {
            synchronized (CSmallIntMap.this) {
                if (size == 0) return Collections.emptyIterator();
                sharedValues = true;
                return new ValueIterator<>(values, size);
            }
        }

        @Override
        public Object[] toArray() {
            synchronized (CSmallIntMap.this) {
                return Arrays.copyOf(values, size);
            }
        }
    }

    private static final class ValueIterator<E> implements Iterator<E> {
        private final Object[] snapshot;
        private final int end;
        private int index;

        ValueIterator(Object[] snapshot, int end) {
            this.snapshot = snapshot;
            this.end = end;
        }

        @Override public boolean hasNext() { return index < end; }

        @Override @SuppressWarnings("unchecked")
        public E next() {
            if (!hasNext()) throw new NoSuchElementException();
            return (E) snapshot[index++];
        }
    }

    private final class Entries extends AbstractSet<Map.Entry<Integer, V>> {
        @Override
        public int size() {
            return CSmallIntMap.this.size();
        }

        @Override
        public void clear() {
            CSmallIntMap.this.clear();
        }

        @Override
        public Iterator<Map.Entry<Integer, V>> iterator() {
            synchronized (CSmallIntMap.this) {
                if (size == 0) return Collections.emptyIterator();
                sharedValues = true;
                return new EntryIterator<>(Arrays.copyOf(keys, size), values);
            }
        }
    }

    private static final class EntryIterator<E> implements Iterator<Map.Entry<Integer, E>> {
        private final int[] keys;
        private final Object[] values;
        private int index;

        EntryIterator(int[] keys, Object[] values) {
            this.keys = keys;
            this.values = values;
        }

        @Override public boolean hasNext() { return index < keys.length; }

        @Override @SuppressWarnings("unchecked")
        public Map.Entry<Integer, E> next() {
            if (!hasNext()) throw new NoSuchElementException();
            int slot = index++;
            return new SimpleImmutableEntry<>(keys[slot], (E) values[slot]);
        }
    }
}
