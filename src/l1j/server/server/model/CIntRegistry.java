package l1j.server.server.model;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.AbstractCollection;
import java.util.Collection;
import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Hashless int-key secondary registry.
 *
 * int key -> [8][8][8][8] radix path.
 * A registry confined to one 256-ID range uses the leaf directly. The
 * directory is created on the second range and retired when empty.
 *
 * Reads are lock-free acquire loads.
 * Writes use a stable striped monitor for each 256-key bucket, allowing
 * empty paths to be released without changing compound-lock identity.
 */
public final class CIntRegistry<T> {

    private static final int RADIX = 256;
    private static final int MASK = 0xFF;

    // External compound operations (CWorld first-publication) must keep the
    // same monitor even after an empty leaf has been detached and recreated.
    // Shared fixed stripes avoid one permanent monitor per historical leaf.
    private static final Object[] WRITE_LOCKS = new Object[4096];
    static {
        for (int i = 0; i < WRITE_LOCKS.length; i++) WRITE_LOCKS[i] = new Object();
    }

    private static final VarHandle N1 =
            MethodHandles.arrayElementVarHandle(Node1[].class);
    private static final VarHandle N2 =
            MethodHandles.arrayElementVarHandle(Node2[].class);
    private static final VarHandle LEAF =
            MethodHandles.arrayElementVarHandle(Leaf[].class);
    private static final VarHandle VALUE =
            MethodHandles.arrayElementVarHandle(Object[].class);

    private static final class Node1 {
        final Node2[] next = new Node2[RADIX];
        int children;
    }

    private static final class Node2 {
        final Leaf[] next = new Leaf[RADIX];
        int children;
    }

    private static final class Leaf {
        final int prefix;
        final Object[] values = new Object[RADIX];
        // Only touched while holding this registry/key's stable stripe.
        int live;

        Leaf(int key) { prefix = key >>> 8; }
    }

    private static final class State {
        // Publish the shape and contents in one volatile write: null, Leaf, or Node1[].
        volatile Object root;
        int children;
        final AtomicInteger size = new AtomicInteger();
    }

    // A clear publishes the tree and its count together. In-flight writers
    // finish against the generation they obtained under their leaf stripe.
    private volatile State state = new State();
    private final ValuesView values = new ValuesView();

    // The monitor is independent of leaf lifetime: pruning cannot break
    // compound lookup/create operations such as ground-inventory publication.
    Object lockForKey(int key) {
        int hash = (key >>> 8) ^ System.identityHashCode(this);
        hash ^= hash >>> 16;
        return WRITE_LOCKS[hash & (WRITE_LOCKS.length - 1)];
    }

    public T put(int key, T value) {
        if (value == null) {
            throw new NullPointerException("value");
        }

        synchronized (lockForKey(key)) {
            final State current = state;
            final Leaf leaf = ensureLeaf(current, key);
            final int slot = key & MASK;
            @SuppressWarnings("unchecked")
            final T old = (T) VALUE.getAcquire(leaf.values, slot);
            VALUE.setRelease(leaf.values, slot, value);
            if (old == null) {
                leaf.live++;
                current.size.incrementAndGet();
            }
            return old;
        }
    }

    public T get(int key) {
        final Leaf leaf = leafIfPresent(state, key);
        if (leaf == null) {
            return null;
        }

        @SuppressWarnings("unchecked")
        final T value = (T) VALUE.getAcquire(leaf.values, key & MASK);
        return value;
    }

    public boolean containsKey(int key) {
        return get(key) != null;
    }

    public T get(Integer key) {
        return key == null ? null : get(key.intValue());
    }

    public T put(Integer key, T value) {
        if (key == null) {
            throw new NullPointerException("key");
        }
        return put(key.intValue(), value);
    }

    public boolean containsKey(Integer key) {
        return key != null && containsKey(key.intValue());
    }

    public T remove(Integer key) {
        return key == null ? null : remove(key.intValue());
    }


    public T remove(int key) {
        return removeMatching(key, null);
    }

    public boolean remove(int key, T expected) {
        return expected != null && removeMatching(key, expected) != null;
    }

    private T removeMatching(int key, T expected) {
        synchronized (lockForKey(key)) {
            final State current = state;
            final Leaf leaf = leafIfPresent(current, key);
            if (leaf == null) return null;
            final int slot = key & MASK;
            @SuppressWarnings("unchecked")
            final T old = (T) VALUE.getAcquire(leaf.values, slot);
            if (old == null || (expected != null && old != expected)) return null;
            VALUE.setRelease(leaf.values, slot, null);
            current.size.decrementAndGet();
            if (--leaf.live == 0) detachEmptyLeaf(current, key);
            return old;
        }
    }

    public int size() {
        return state.size.get();
    }

    public boolean isEmpty() {
        return size() == 0;
    }

    public Collection<T> values() {
        return values;
    }

    public void clear() {
        state = new State();
    }

    // Only the first insertion and last removal in a leaf change the tree.
    // Both acquire locks in the same order: stable leaf stripe, then state.
    private static void detachEmptyLeaf(State current, int key) {
        final int a = key >>> 24;
        final int b = (key >>> 16) & MASK;
        synchronized (current) {
            final Object root = current.root;
            if (root instanceof Leaf) {
                current.root = null;
                return;
            }
            final Node1[] directory = (Node1[]) root;
            final Node1 n1 = directory[a];
            final Node2 n2 = n1.next[b];
            LEAF.setRelease(n2.next, (key >>> 8) & MASK, null);
            if (--n2.children == 0) {
                N2.setRelease(n1.next, b, null);
                if (--n1.children == 0) {
                    N1.setRelease(directory, a, null);
                    if (--current.children == 0) current.root = null;
                }
            }
        }
    }

    private static Leaf ensureLeaf(State current, int key) {
        final Leaf existing = leafIfPresent(current, key);
        if (existing != null) return existing;
        final Leaf leaf = new Leaf(key);
        synchronized (current) {
            final Object root = current.root;
            if (root == null) {
                current.root = leaf;
            } else if (root instanceof Leaf first) {
                // Writers on the first range may still be updating it. Link the
                // same leaf into the new directory so no slot is copied or lost.
                final Node1[] directory = new Node1[RADIX];
                attach(current, directory, first);
                attach(current, directory, leaf);
                current.root = directory;
            } else {
                attach(current, (Node1[]) root, leaf);
            }
            return leaf;
        }
    }

    // Requires the state monitor and the stripe of the newly inserted key.
    private static void attach(State current, Node1[] directory, Leaf leaf) {
        final int key = leaf.prefix << 8;
        final int a = key >>> 24;
        final int b = (key >>> 16) & MASK;
        final int c = (key >>> 8) & MASK;
        Node1 n1 = directory[a];
        if (n1 == null) {
            n1 = new Node1();
            current.children++;
            N1.setRelease(directory, a, n1);
        }
        Node2 n2 = n1.next[b];
        if (n2 == null) {
            n2 = new Node2();
            n1.children++;
            N2.setRelease(n1.next, b, n2);
        }
        n2.children++;
        LEAF.setRelease(n2.next, c, leaf);
    }

    private static Leaf leafIfPresent(State current, int key) {
        final Object root = current.root;
        if (root == null) return null;
        if (root instanceof Leaf leaf) return leaf.prefix == (key >>> 8) ? leaf : null;
        final Node1 n1 = (Node1) N1.getAcquire((Node1[]) root, key >>> 24);
        if (n1 == null) {
            return null;
        }

        final Node2 n2 = (Node2) N2.getAcquire(
                n1.next, (key >>> 16) & MASK);
        if (n2 == null) {
            return null;
        }

        return (Leaf) LEAF.getAcquire(
                n2.next, (key >>> 8) & MASK);
    }

    private final class ValuesView extends AbstractCollection<T> {
        @Override
        public Iterator<T> iterator() {
            return new ValuesIterator();
        }

        @Override
        public int size() {
            return CIntRegistry.this.size();
        }
    }

    private final class ValuesIterator implements Iterator<T> {
        private int a, b, c, d;
        private Node1 n1;
        private Node2 n2;
        private Leaf leaf;
        private T next;

        ValuesIterator() {
            advance();
        }

        @Override
        public boolean hasNext() {
            return next != null;
        }

        @Override
        public T next() {
            final T value = next;
            if (value == null) {
                throw new NoSuchElementException();
            }
            advance();
            return value;
        }

        @Override
        public void remove() {
            throw new UnsupportedOperationException();
        }

        private void advance() {
            next = null;

            for (;;) {
                if (leaf != null) {
                    while (d < RADIX) {
                        @SuppressWarnings("unchecked")
                        final T v = (T) VALUE.getAcquire(leaf.values, d++);
                        if (v != null) {
                            next = v;
                            return;
                        }
                    }
                    leaf = null;
                    d = 0;
                }

                if (n2 != null) {
                    while (c < RADIX) {
                        final Leaf v = (Leaf) LEAF.getAcquire(n2.next, c++);
                        if (v != null) {
                            leaf = v;
                            break;
                        }
                    }
                    if (leaf != null) {
                        continue;
                    }
                    n2 = null;
                    c = 0;
                }

                if (n1 != null) {
                    while (b < RADIX) {
                        final Node2 v = (Node2) N2.getAcquire(n1.next, b++);
                        if (v != null) {
                            n2 = v;
                            break;
                        }
                    }
                    if (n2 != null) {
                        continue;
                    }
                    n1 = null;
                    b = 0;
                }

                if (a == RADIX) return;
                final Object root = state.root;
                if (root == null) return;
                if (root instanceof Leaf single) {
                    if ((single.prefix >>> 16) < a) return;
                    a = RADIX;
                    leaf = single;
                    continue;
                }
                while (a < RADIX) {
                    final Node1 v = (Node1) N1.getAcquire((Node1[]) root, a++);
                    if (v != null) {
                        n1 = v;
                        break;
                    }
                }

                if (n1 == null) {
                    return;
                }
            }
        }
    }
}
