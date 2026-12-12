package l1j.server.server.model;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentSkipListMap;
import gnu.trove.map.hash.TIntObjectHashMap;

import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.CFurniture;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.templates.CNPCClassConst;

/** Secondary keys for registered NPCs. Name and template may both change while spawned. */
final class CWorldNpcIndex {
    /** Shared registration state. The key is immutable; refs is index-monitor owned. */
    private static final class Keys {
        final String name;
        final CNPCClassConst template;
        final int templateId;
        int refs;

        Keys(String name, CNPCClassConst template, int templateId) {
            this.name = name;
            this.template = template;
            this.templateId = templateId;
        }

        @Override public int hashCode() {
            return 31 * (31 * Objects.hashCode(name) + System.identityHashCode(template)) + templateId;
        }

        @Override public boolean equals(Object other) {
            return this == other || other instanceof Keys k
                    && template == k.template && templateId == k.templateId && Objects.equals(name, k.name);
        }
    }

    private final CIntRegistry<CNPC> byId = new CIntRegistry<>();
    private final CIntRegistry<CMerchant> shopsById = new CIntRegistry<>();
    private final CIntRegistry<CCompanion> companionsById = new CIntRegistry<>();
    private final CIntRegistry<CSummon> summonsById = new CIntRegistry<>();
    // Only live summon registrations. Keys are character IDs, values are
    // generation-qualified world IDs; neither one retains a disconnected PC.
    private final TIntObjectHashMap<long[]> m_mapSummonSID = new TIntObjectHashMap<>();
    private static final long[] NO_SUMMONS = new long[0];
    final Collection<CNPC> all = Collections.unmodifiableCollection(byId.values());
    final Collection<CMerchant> allShops = Collections.unmodifiableCollection(shopsById.values());
    final Collection<CCompanion> allCompanions = Collections.unmodifiableCollection(companionsById.values());
    final Collection<CSummon> allSummons = Collections.unmodifiableCollection(summonsById.values());
    final CWorldFurniture furniture = new CWorldFurniture();
    private final IdentityHashMap<CNPC, Keys> registrations = new IdentityHashMap<>();
    // Only live registration tuples are retained; identical spawn keys share one record.
    private final HashMap<Keys, Keys> sharedKeys = new HashMap<>();
    private final CIntRegistry<Bucket> templates = new CIntRegistry<>();
    private final Map<String, Bucket> names = new ConcurrentSkipListMap<>(String.CASE_INSENSITIVE_ORDER);
    private final Map<String, Bucket> shops = new ConcurrentSkipListMap<>(String.CASE_INSENSITIVE_ORDER);

    void add(CNPC npc, long summonSID) {
        final int id = npc.getId();
        byId.put(id, npc);
        synchronized (this) {
            update(npc, registrations.get(npc));
            if (npc instanceof CFurniture placed) furniture.install(placed);
            if (npc instanceof CSummon summon) ReserveSummon(summon.GetSummonerId(), summonSID);
        }
        if (npc instanceof CSummon summon) summonsById.put(id, summon);
        else if (npc instanceof CMerchant shop) shopsById.put(id, shop);
        else if (npc instanceof CCompanion companion) companionsById.put(id, companion);
    }

    boolean containsCompanion(int id) {
        return companionsById.containsKey(id);
    }

    // Called with the registration monitor and the world's ID writer lock.
    // A summon can be installed twice. Preserve the old registry's ID order.
    private void ReserveSummon(int owner, long sid) {
        if (owner <= 0 || sid == 0L) return;
        final long[] ids = m_mapSummonSID.get(owner);
        if (ids == null) {
            m_mapSummonSID.put(owner, new long[]{sid});
            return;
        }
        int pos = 0;
        while (pos < ids.length && (int) ids[pos] < (int) sid) pos++;
        if (pos < ids.length && (int) ids[pos] == (int) sid) {
            ids[pos] = sid;
            return;
        }
        final long[] next = Arrays.copyOf(ids, ids.length + 1);
        System.arraycopy(ids, pos, next, pos + 1, ids.length - pos);
        next[pos] = sid;
        m_mapSummonSID.put(owner, next);
    }

    private void DeleteSummonedNpc(int owner, int id) {
        final long[] ids = m_mapSummonSID.get(owner);
        if (ids == null) return;
        for (int i = 0; i < ids.length; i++) {
            if ((int) ids[i] != id) continue;
            if (ids.length == 1) m_mapSummonSID.remove(owner);
            else {
                final long[] next = Arrays.copyOf(ids, ids.length - 1);
                System.arraycopy(ids, i + 1, next, i, next.length - i);
                m_mapSummonSID.put(owner, next);
            }
            return;
        }
    }

    synchronized long[] GetAllSummonedNpc(int owner) {
        final long[] ids = m_mapSummonSID.get(owner);
        return ids == null ? NO_SUMMONS : ids.clone();
    }

    synchronized void changed(CNPC npc) {
        final Keys previous = registrations.get(npc);
        if (previous != null) update(npc, previous);
    }

    synchronized void templateChanged(CNPCClassConst template, int previousId) {
        final Bucket previous = templates.get(previousId);
        if (previous == null) return;
        // Several prototype objects may share a number. Rekey only this prototype's actors.
        for (CNPC npc : previous.snapshot()) {
            if (npc.getNpcTemplate() == template) update(npc, registrations.get(npc));
        }
    }

    private void update(CNPC npc, Keys previous) {
        final String name = npc.getName();
        final CNPCClassConst template = npc.getNpcTemplate();
        final int templateId = template == null ? 0 : template.get_npcId();
        final boolean nameChanged = previous == null || !sameName(previous.name, name);
        final boolean idChanged = previous == null || (previous.template == null) != (template == null)
                || previous.templateId != templateId;
        if (!nameChanged && !idChanged && previous.template == template) return;
        if (nameChanged) {
            if (previous != null && previous.name != null) {
                remove(names, previous.name, npc);
                if (npc instanceof CMerchant) remove(shops, previous.name, npc);
            }
            if (name != null) {
                add(names, name, npc);
                if (npc instanceof CMerchant) add(shops, name, npc);
            }
        }
        if (idChanged) {
            if (previous != null && previous.template != null) removeTemplate(previous.templateId, npc);
            if (template != null) {
                final Bucket bucket = templates.get(templateId);
                if (bucket == null) templates.put(templateId, new Bucket(npc));
                else bucket.add(npc);
            }
        }
        final Keys candidate = new Keys(name, template, templateId);
        final Keys existing = sharedKeys.putIfAbsent(candidate, candidate);
        final Keys current = existing == null ? candidate : existing;
        ++current.refs;
        registrations.put(npc, current);
        if (previous != null) release(previous);
    }

    void remove(CNPC npc) {
        final int id = npc.getId();
        byId.remove(id, npc);
        removeKeys(npc);
        if (npc instanceof CSummon summon) summonsById.remove(id, summon);
        else if (npc instanceof CMerchant shop) shopsById.remove(id, shop);
        else if (npc instanceof CCompanion companion) companionsById.remove(id, companion);
    }

    private synchronized void removeKeys(CNPC npc) {
        final Keys keys = registrations.remove(npc);
        if (keys == null) return;
        if (npc instanceof CSummon summon) DeleteSummonedNpc(summon.GetSummonerId(), npc.getId());
        if (npc instanceof CFurniture placed) furniture.remove(placed);
        if (keys.template != null) removeTemplate(keys.templateId, npc);
        if (keys.name != null) {
            remove(names, keys.name, npc);
            if (npc instanceof CMerchant) remove(shops, keys.name, npc);
        }
        release(keys);
    }

    private void release(Keys key) {
        if (--key.refs == 0) sharedKeys.remove(key, key);
    }

    private void removeTemplate(int id, CNPC npc) {
        final Bucket bucket = templates.get(id);
        if (bucket != null && bucket.remove(npc)) templates.remove(id, bucket);
    }

    private static boolean sameName(String left, String right) {
        return left == right || left != null && left.equalsIgnoreCase(right);
    }

    private static <K> void add(Map<K, Bucket> index, K key, CNPC npc) {
        final Bucket bucket = index.get(key);
        if (bucket == null) index.put(key, new Bucket(npc));
        else bucket.add(npc);
    }

    private static <K> void remove(Map<K, Bucket> index, K key, CNPC npc) {
        final Bucket bucket = index.get(key);
        if (bucket != null && bucket.remove(npc)) index.remove(key);
    }

    CNPC find(int templateId) {
        final Bucket bucket = templates.get(templateId);
        return bucket == null ? null : bucket.first;
    }

    CNPC find(String name) {
        final Bucket bucket = names.get(name);
        return bucket == null ? null : bucket.first;
    }

    CMerchant findShop(String name) {
        final Bucket bucket = shops.get(name);
        return bucket == null ? null : (CMerchant) bucket.first;
    }

    List<CNPC> findAll(int templateId) {
        final Bucket bucket = templates.get(templateId);
        return bucket == null ? List.of() : bucket.snapshot();
    }

    private static final class Bucket {
        // One NPC needs no backing array. Multiple NPCs use a sorted dense array.
        // Mutations retain the old bucket monitor; find() still reads a volatile first.
        private volatile CNPC first;
        private CNPC[] sorted;
        private int size = 1;
        private List<CNPC> cached;

        Bucket(CNPC npc) { first = npc; }

        private int search(int id) {
            int low = 0, high = size - 1;
            while (low <= high) {
                int mid = (low + high) >>> 1;
                int cmp = Integer.compareUnsigned(sorted[mid].getId(), id);
                if (cmp < 0) low = mid + 1;
                else if (cmp > 0) high = mid - 1;
                else return mid;
            }
            return ~low;
        }

        synchronized void add(CNPC npc) {
            final int id = npc.getId();
            if (sorted == null) {
                if (size == 0) {
                    first = npc;
                    size = 1;
                } else {
                    final int cmp = Integer.compareUnsigned(first.getId(), id);
                    if (cmp == 0) return; // TreeSet comparator identity
                    sorted = cmp < 0 ? new CNPC[]{first, npc}
                            : new CNPC[]{npc, first};
                    size = 2;
                    first = sorted[0];
                }
            } else {
                final int lastCmp = Integer.compareUnsigned(sorted[size - 1].getId(), id);
                final int pos = lastCmp < 0 ? ~size : search(id);
                if (pos >= 0) return;
                final int insert = ~pos;
                if (size == sorted.length)
                    sorted = Arrays.copyOf(sorted, size + Math.max(1, size >>> 1));
                if (insert < size)
                    System.arraycopy(sorted, insert, sorted, insert + 1, size - insert);
                sorted[insert] = npc;
                ++size;
                first = sorted[0];
            }
            cached = null;
        }

        synchronized boolean remove(CNPC npc) {
            final int id = npc.getId();
            if (sorted == null) {
                if (size == 0) return true;
                if (first.getId() != id) return false;
                size = 0;
                first = null;
                cached = null;
                return true;
            }
            final int pos = search(id);
            if (pos < 0) return false;
            final int last = --size;
            if (pos < last)
                System.arraycopy(sorted, pos + 1, sorted, pos, last - pos);
            sorted[last] = null;
            first = sorted[0];
            if (size == 1) sorted = null;
            else if (size <= (sorted.length >>> 2))
                sorted = Arrays.copyOf(sorted, sorted.length >>> 1);
            cached = null;
            return false;
        }

        synchronized List<CNPC> snapshot() {
            if (cached == null) cached = sorted != null
                    ? List.copyOf(Arrays.asList(sorted).subList(0, size))
                    : first == null ? List.of() : List.of(first);
            return cached;
        }
    }
}
