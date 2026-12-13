import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.HateInfoList;
import l1j.server.server.model.HateInfoList.Snapshot;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.drop.CLootPlayer;

public final class HateSlotsCheck {
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation in) { inst = in; }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    // Deliberate collisions, including wraparound at a table boundary.
    private static final class Actor extends CCreature {
        final int hash;
        short map;
        Actor(int id, int hash) {
            this.hash = hash;
            setId(id);
            setX(id % 5);
            setY(id % 3);
            setMaxHp(100);
            setCurrentHp(100);
        }
        @Override public short getMapId() { return map; }
        @Override public int hashCode() { return hash; }
        @Override public boolean equals(Object other) {
            return other instanceof Actor a && a.getId() == getId();
        }
    }

    // Shallow holder + its direct arrays. The established lock is listed separately.
    // No actors, drop handles, snapshots or static state are included.
    private static Object measure(String label, HateInfoList h, int expected) throws Exception {
        long bytes = inst.getObjectSize(h);
        int arrays = 0;
        Object lock = null;
        for (Field f : HateInfoList.class.getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
            f.setAccessible(true);
            Object obj = f.get(h);
            if (obj != null && f.getType().isArray()) {
                bytes += inst.getObjectSize(obj);
                arrays++;
            }
            if (f.getName().equals("lock")) lock = obj;
            if (label.equals("reset")) check(obj == null || obj == lock);
        }
        long lockBytes = lock == null ? 0 : inst.getObjectSize(lock);
        System.out.printf("OBSERVATION %s bytes=%d holder=%d arrays=%d lockBytes=%d includingLock=%d%n",
                label, bytes, inst.getObjectSize(h), arrays, lockBytes, bytes + lockBytes);
        check(arrays == expected);
        return lock;
    }

    private static void sizes() throws Exception {
        var h = new HateInfoList();
        int single = Boolean.getBoolean("rkern.combat") ? 0 : 2;
        var a = new Actor(1, 3);
        var b = new Actor(2, 3);
        check(measure("idle", h, 0) == null);
        h.AddCombatContribution(a, 13, 9);
        Object lock = measure("single", h, single);
        check(lock != null);
        h.AddCombatContribution(b, 4, 7);
        check(measure("pair", h, 4) == lock);
        h.RemoveAllCombatInfo();
        check(measure("reset", h, 0) == lock);
        h.EnsureHateInfo(a);
        check(measure("awareSingle", h, single) == lock);
        h.EnsureHateInfo(b);
        check(measure("awarePair", h, 2) == lock);
    }

    private static void edgeCases() {
        var h = new HateInfoList();
        var a = new Actor(1, 3);
        var equal = new Actor(1, 3);
        var b = new Actor(2, 3);
        var c = new Actor(3, 3);
        var empty = HateInfoList.orEmpty(null);
        boolean refused = false;
        try { empty.EnsureHateInfo(a); } catch (UnsupportedOperationException expected) { refused = true; }
        check(refused && empty.IsEmpty() && HateInfoList.orEmpty(h) == h);
        h.AddHateInfo(null, 42);
        h.AddCombatContribution(null, 1, 1);
        h.EnsureHateInfo(null);
        h.RemoveByCreature(null);
        check(h.IsEmpty() && h.GetCount() == 0 && h.GetClosest(a) == null);
        h.EnsureHateInfo(a);
        check(h.ContainsCreature(a) && h.ContainsNonPositiveHate(a) && !h.ContainsNonPositiveHate(b));
        check(h.GetHateValue(a, -1) == 0 && !h.ContainsCreature(null) && h.GetHateValue(null) == 0);
        check(h.GetMaxElement(2) == null && h.GetMinElement(-1) == null);
        check(h.GetNthElement(3, 0, true) == null && h.GetNthElement(1, -1, false) == null);
        check(h.GetClosest(a) == null && h.GetClosest(null) == null && h.GetClosest(b) == a);
        b.map = 1;
        check(h.GetClosest(b) == null);
        b.map = 0;
        h.AddHateInfo(equal, Integer.MAX_VALUE, Integer.MIN_VALUE, false);
        h.EnsureHateInfo(equal);
        h.AddHateInfo(a, 1, -1, true);
        check(h.GetCount() == 1 && h.GetHateValue(equal) == Integer.MIN_VALUE
                && h.GetHateValue(a, 1) == Integer.MAX_VALUE);
        Snapshot saved = h.CopySnapshot();
        check(saved.GetCreature(0) == a && h.GetNthElement(1, 77, false) == a);
        h.RemoveByCreature(b);
        h.RemoveByCreature(equal);
        check(h.IsEmpty() && !h.ContainsCreature(a) && h.CopySnapshot().GetCount() == 0);
        check(saved.GetHateValue(0) == Integer.MIN_VALUE && saved.GetTemp(0) == Integer.MAX_VALUE);
        h.AddCombatContribution(a, 0, 0);
        check(h.CopyDropSnapshot().GetCount() == 0);
        h.AddCombatContribution(equal, 10, Integer.MAX_VALUE);
        h.AddCombatContribution(a, 1, 42);
        h.RemoveAllHateInfo();
        var drop = h.CopyDropSnapshot();
        check(h.IsEmpty() && drop.GetCount() == 1 && drop.GetCreature(0) == equal
                && drop.GetHateValue(0) == 11 && drop.GetTemp(0) == Integer.MAX_VALUE);
        h.AddHateInfo(a, 5, 6, false);
        h.AddHateInfo(b, 5, 6, false);
        h.AddHateInfo(c, 5, 6, false);
        // At capacity four the three colliding hashes occupy slots 3, 0, 1.
        check(h.GetMaxElement() == b && h.GetMinElement(1) == b);
        check(h.GetNthElement(0, 0, true) == b && h.GetNthElement(1, 0, false) == a);
        b.setDead(true);
        c.setCurrentHp(0);
        check(h.GetMaxElement() == a && h.GetCount() == 1);
        a.setDead(true);
        check(h.GetClosest(c) == null && h.IsEmpty() && h.CopyDropSnapshot().GetCount() == 1);
        h.RemoveAllCombatInfo();
        for (int i = 0; i < 4; i++) {
            h.AddHateInfo(i % 2 == 0 ? a : c, 1);
            check(switch (i) {
                case 0 -> h.GetMinElement(0) == null;
                case 1 -> h.GetNthElement(0, 4, true) == null;
                case 2 -> h.GetClosest(b) == null;
                default -> h.GetMaxElement(1) == null;
            });
            check(h.IsEmpty());
            h.RemoveAllHateInfo();
        }
        check(h.CopyDropSnapshot().GetCount() == 0 && drop.GetTemp(0) == Integer.MAX_VALUE);
    }

    private static void offline() throws Exception {
        var pc = new User();
        pc.setId(7451);
        pc.setX(100);
        pc.setY(200);
        var h = new HateInfoList();
        h.AddCombatContribution(pc, -3, 20);
        Snapshot live = h.CopyDropSnapshot();
        pc.lootPlayer().retire(pc);
        h.RemoveByCreature(pc);
        var after = h.CopyDropSnapshot();
        check(h.IsEmpty() && live.GetCreature(0) == pc && live.GetDropActor(0) == pc);
        check(after.GetCreature(0) == null && after.GetDropActor(0).equals(
                new CLootPlayer.Retired(pc.getId(), pc.getMapId(), 100, 200)));
        check(after.GetCount() == 1 && after.GetHateValue(0) == -3 && after.GetTemp(0) == 20);
        // Snapshot storage only, excluding the shared immutable retirement record.
        long bytes = inst.getObjectSize(after);
        int arrays = 0;
        for (Field f : after.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || !f.getType().isArray()) continue;
            f.setAccessible(true);
            bytes += inst.getObjectSize(f.get(after));
            arrays++;
        }
        System.out.printf("OBSERVATION retiredSnapshot bytes=%d arrays=%d%n", bytes, arrays);
        check(arrays == (Boolean.getBoolean("rkern.combat") ? 0 : 2));
        for (var snapshot : List.of(live, after)) {
            for (int index : new int[]{-1,1}) {
                try { snapshot.GetCreature(index); throw new AssertionError(); }
                catch (ArrayIndexOutOfBoundsException expected) {}
                try { snapshot.GetDropActor(index); throw new AssertionError(); }
                catch (ArrayIndexOutOfBoundsException expected) {}
                try { snapshot.GetTemp(index); throw new AssertionError(); }
                catch (ArrayIndexOutOfBoundsException expected) {}
            }
        }
        // A later contributor promotes the drop ledger. The earlier snapshot stays detached.
        Actor other = new Actor(2, 3);
        h.AddCombatContribution(other, 4, 6);
        Snapshot mix = h.CopyDropSnapshot();
        int i = mix.GetDropActor(0) == other ? 1 : 0;
        check(mix.GetCount() == 2 && mix.GetCreature(i) == null && mix.GetCreature(1-i) == other);
        check(mix.GetDropActor(i) == after.GetDropActor(0) && mix.GetHateValue(i) == -3);
        h.RemoveAllCombatInfo();
        check(h.CopyDropSnapshot().GetCount() == 0);
    }

    private static void record(Snapshot snap, DataOutputStream out) throws IOException {
        out.writeInt(snap.GetCount());
        for (int i = 0; i < snap.GetCount(); i++) {
            out.writeInt(snap.GetCreature(i).getId());
            out.writeInt(snap.GetHateValue(i));
            out.writeInt(snap.GetTemp(i));
        }
    }

    private static void verify(HateInfoList h, Map<Actor,int[]> expected, Actor origin,
            DataOutputStream out) throws IOException {
        Snapshot snap = h.CopySnapshot();
        record(snap, out);
        record(h.CopyDropSnapshot(), out);
        var list = new ArrayList<CCreature>();
        list.add(origin);
        h.CopyCreaturesTo(list);
        check(snap.GetCount() == expected.size() && list.size() == expected.size()
                && h.GetCount() == expected.size() && h.IsEmpty() == expected.isEmpty());
        check(new HashSet<>(list).equals(expected.keySet()));
        CCreature closest = null;
        int distance = Integer.MAX_VALUE;
        for (int i = 0; i < list.size(); i++) {
            CCreature actor = list.get(i);
            int[] pair = expected.get(actor);
            check(actor == snap.GetCreature(i) && h.ContainsCreature(actor));
            check(h.GetHateValue(actor) == pair[0] && h.GetHateValue(actor, 1) == pair[1]);
            check(snap.GetHateValue(i) == pair[0] && snap.GetTemp(i) == pair[1]);
            check(h.ContainsNonPositiveHate(actor) == (pair[0] <= 0));
            int d = actor.getX()*actor.getX() + actor.getY()*actor.getY();
            if (actor.getMapId() == origin.getMapId() && actor != origin && d < distance) {
                closest = actor;
                distance = d;
            }
        }
        check(h.GetClosest(origin) == closest);
        if (closest != null) out.writeInt(closest.getId());
        for (int mode = 0; mode < 2 && !list.isEmpty(); mode++) {
            int m = mode;
            var rank = new ArrayList<>(list);
            var metric = Comparator.comparingInt((CCreature actor) -> expected.get(actor)[m]);
            rank.sort(metric);
            check(h.GetMinElement(mode) == rank.getFirst());
            check(h.GetMaxElement(mode) == Collections.max(list, metric));
            for (int i = 0; i <= rank.size(); i++) {
                int j = Math.min(i, rank.size()-1);
                check(h.GetNthElement(mode, i, true) == rank.get(j));
                check(h.GetNthElement(mode, i, false) == rank.get(rank.size()-1-j));
            }
        }
    }

    private static String sequence() throws Exception {
        var hash = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), hash));
        var h = new HateInfoList();
        var origin = new Actor(0, 0);
        var pool = new Actor[31];
        for (int i = 0; i < pool.length; i++) {
            pool[i] = new Actor(i+1, i % 3 == 0 ? -65536 : 3 + (i % 5)*4);
            if (i % 5 == 0) pool[i].map = 1;
        }
        Map<Actor,int[]> expected = new HashMap<>();
        // Force growth, erase down to one and then zero, reinsert without a life reset.
        for (var a : pool) {
            h.AddCombatContribution(a, 1, 2);
            expected.put(a, new int[]{1,0});
        }
        for (var a : pool) {
            verify(h, expected, origin, out);
            h.RemoveByCreature(a);
            expected.remove(a);
        }
        var random = new Random(284);
        for (int step = 0; step < 2000; step++) {
            Actor a = pool[random.nextInt(pool.length)];
            int x = random.nextInt(7)-3, y = random.nextInt(9)-4;
            switch (random.nextInt(12)) {
                case 0, 1, 2 -> { h.RemoveByCreature(a); expected.remove(a); }
                case 3 -> { h.EnsureHateInfo(a); expected.putIfAbsent(a, new int[2]); }
                case 4 -> { h.AddHateInfo(a, x, y, false); expected.put(a, new int[]{x,y}); }
                case 5 -> { h.AddCombatContribution(a, x, y); expected.computeIfAbsent(a, k -> new int[2])[0] += x; }
                case 6, 7 -> {
                    if (step % 7 == 0) {
                        if (step % 2 == 0) h.RemoveAllCombatInfo(); else h.RemoveAllHateInfo();
                        expected.clear();
                    } else h.RemoveByCreature(origin);
                }
                default -> {
                    h.AddHateInfo(a, x, y, true);
                    var pair = expected.computeIfAbsent(a, k -> new int[2]);
                    pair[0] += x;
                    pair[1] += y;
                }
            }
            verify(h, expected, origin, out);
        }
        return HexFormat.of().formatHex(hash.digest());
    }

    private static void concurrent() throws Exception {
        var h = new HateInfoList();
        var first = new Actor(1, 3);
        try (var pool = Executors.newFixedThreadPool(6)) {
            var start = new CyclicBarrier(6);
            var futures = new ArrayList<Future<?>>();
            for (int i = 0; i < 6; i++) {
                Actor other = new Actor(i+2, 3);
                futures.add(pool.submit(() -> {
                    start.await(5, TimeUnit.SECONDS);
                    for (int j = 0; j < 2000; j++) {
                        h.AddCombatContribution(first, 1, 2);
                        h.AddHateInfo(first, 1, -1, true);
                        h.EnsureHateInfo(first);
                        h.AddHateInfo(other, 1);
                    }
                    check(h.GetHateValue(other) == 2000);
                    return null;
                }));
            }
            for (var f : futures) f.get(20, TimeUnit.SECONDS);
        }
        check(h.GetCount() == 7 && h.GetHateValue(first) == 24000 && h.GetHateValue(first, 1) == -12000);
        Snapshot drop = h.CopyDropSnapshot();
        check(drop.GetCount() == 1 && drop.GetCreature(0) == first
                && drop.GetHateValue(0) == 12000 && drop.GetTemp(0) == 24000);
    }

    public static void main(String[] args) {
        try {
            sizes();
            edgeCases();
            offline();
            concurrent();
            System.out.println("PASS hate counters, purge, ties, ranking, reset, retired actor, 6 writers, 2000 operations SHA256=" + sequence());
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
