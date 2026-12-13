package l1j.server.server.model;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast.NativeWireWriter;
import l1j.server.server.model.network.core.connection.CUserSocket;

import static l1j.server.server.model.network.core.broadcast.CSharedBroadcast.*;

/** Single-process, no live server. Run in an isolated class path with the QA CUserSocket. */
public final class BroadcastCheck {
    private static final int X = 32768, LARGE = 16385;
    private static final CMap MAP = terrain(0), OTHER = terrain(0);
    private static final CWorld WORLD = CWorld.getInstance();
    private static final LocalWorldMap GRID = WORLD.getClusterGrid();
    private static final List<Viewer> players = new ArrayList<>();
    private static final List<Integer> trace = new ArrayList<>();
    private static final RuntimeException BROKEN = new IllegalStateException("injected failure");
    private static final MethodHandle NEIGHBOR = neighborMethod();
    private static final boolean BEFORE = Boolean.getBoolean("rkern.before");
    private static boolean measuring, optional;
    private static int total, writes, nextId = 300000, brokenId = -1;
    private static final NativeWireWriter WRITER = frame -> { ++writes; frame.put((byte) 1); };
    private static final NativeWireWriter BAD = frame -> { ++writes; throw BROKEN; };

    private static MethodHandle neighborMethod() {
        try {
            return MethodHandles.publicLookup().findStatic(CSharedBroadcast.class, "BroadcastToNeighbor",
                    MethodType.methodType(void.class, CWorldObject.class, int.class, NativeWireWriter.class));
        } catch (NoSuchMethodException absent) {
            return null;
        } catch (IllegalAccessException failure) {
            throw new AssertionError(failure);
        }
    }

    private static void neighbor(CWorldObject eye, int radius, NativeWireWriter writer) {
        if (BEFORE) {
            sendWrittenRecipientsBestEffort(WORLD.getVisiblePlayer(eye, radius), writer);
            return;
        }
        try {
            NEIGHBOR.invokeExact(eye, radius, writer);
        } catch (RuntimeException | Error failure) {
            throw failure;
        } catch (Throwable failure) {
            throw new AssertionError(failure);
        }
    }

    private static CMap terrain(int id) {
        return new CTileMap(id, new byte[64][64], X-32, X-32,
                false, true, true, true, true, true, true, true, true, true, true, false);
    }

    private static final class Viewer extends User {
        final CUserSocket socket = new CUserSocket(this, BroadcastCheck::received);
        @Override public CUserSocket getNetConnection() { return socket; }
    }

    private static Viewer add(int dx, int dy, CMap map) {
        Viewer p = new Viewer();
        p.setId(++nextId);
        p.setName("pc" + nextId);
        p.SetPos(X+dx, X+dy, map);
        WORLD.storeObject(p);
        GRID.enterSilently(p);
        players.add(p);
        check(p.isPublishedIn(map) && WORLD.findObject(p.getId()) == p, "fixture publication");
        return p;
    }

    private static void clear() {
        for (Viewer p : players) {
            GRID.leaveSilently(p);
            WORLD.removeObject(p);
        }
        players.clear();
        check(GRID.getCellCount() == 0, "grid cleanup");
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static void received(User pc, ByteBuffer frame, boolean bestEffort) {
        if (pc.getId() == brokenId) throw BROKEN;
        ++total;
        if (measuring) return;
        check(frame.isReadOnly() && frame.isDirect() && frame.position() == 0
                && Short.toUnsignedInt(frame.getShort(0)) == frame.remaining(), "bad frame");
        int opcode = Byte.toUnsignedInt(frame.get(2));
        check((opcode == 3 ? LARGE : 3) == frame.remaining(), "payload size");
        check(bestEffort == optional, "delivery policy");
        trace.add(pc.getId() * 10 + opcode);
    }

    private static void stateClean() {
        check(CUserSocket.pool.usedSharedSourceSlots() == 0, "pooled source leak");
        try {
            Field f = CWorld.class.getDeclaredField("VISIBLE_SCRATCH");
            f.setAccessible(true);
            Object scratch = ((ThreadLocal<?>) f.get(null)).get();
            Field depth = scratch.getClass().getDeclaredField("depth");
            depth.setAccessible(true);
            check(depth.getInt(scratch) == 0, "scratch depth");
        } catch (ReflectiveOperationException e) {
            throw new AssertionError(e);
        }
    }

    private static void run(boolean bestEffort, Runnable action, int encodes, List<Integer> expected) {
        optional = bestEffort;
        trace.clear();
        total = writes = 0;
        action.run();
        stateClean();
        if (!trace.equals(expected) || writes != encodes) {
            throw new AssertionError("trace " + trace + " wanted " + expected
                    + ", writes " + writes + "/" + encodes);
        }
    }

    private static List<Integer> ids(List<User> pcs, int opcode) {
        return pcs.stream().map(pc -> pc.getId() * 10 + opcode).toList();
    }

    private static List<User> selfAndVisible(Viewer eye) {
        var result = WORLD.getVisiblePlayer(eye);
        result.add(0, eye);
        return result;
    }

    private static List<User> nested(Viewer eye) {
        List<User> result = new ArrayList<>();
        for (User anchor : WORLD.getVisiblePlayer(eye)) {
            result.addAll(WORLD.getVisiblePlayer(anchor));
        }
        return result;
    }

    private static void expectBroken(Runnable action) {
        try { action.run(); }
        catch (RuntimeException ex) {
            if (ex == BROKEN) return;
            throw ex;
        }
        throw new AssertionError("error should propagate");
    }


    private static void assertReuse(Viewer eye, Runnable action) {
        var outer = WORLD.borrowVisiblePlayerFast(eye);
        var inner = WORLD.borrowVisiblePlayerFast(eye);
        check(outer != inner && !outer.isEmpty() && outer.equals(inner), "nested borrow");
        WORLD.releaseVisiblePlayerFast(inner);
        WORLD.releaseVisiblePlayerFast(outer);
        check(outer.isEmpty() && inner.isEmpty(), "scratch not cleared");
        action.run();
        stateClean();
        check(outer.isEmpty() && inner.isEmpty(), "scratch retained recipients");
        var nextOuter = WORLD.borrowVisiblePlayerFast(eye);
        var nextInner = WORLD.borrowVisiblePlayerFast(eye);
        check(nextOuter == outer && nextInner == inner, "small list not reused");
        WORLD.releaseVisiblePlayerFast(nextInner);
        WORLD.releaseVisiblePlayerFast(nextOuter);
    }

    private static void checkDelivery() {
        Viewer a = add(0, 0, MAP);
        run(false, () -> sendWritten(a, WRITER, false, 0, null), 0, List.of());
        run(false, () -> sendWrittenNestedVisible(a, WRITER), 0, List.of());
        run(true, () -> sendWrittenNestedVisibleBestEffort(a, WRITER), 0, List.of());
        run(true, () -> neighbor(a, -1, WRITER), 0, List.of());
        Viewer b = add(0, 0, MAP);
        Viewer c = add(-3, -1, MAP);
        Viewer d = add(4, 1, MAP);
        add(49, 0, MAP);
        add(51, 0, MAP);
        add(0, 0, OTHER);

        List<User> same = List.of(b), screen = WORLD.getVisiblePlayer(a);
        check(WORLD.getVisiblePlayer(a, 0).equals(same) && screen.size() == 3
                && screen.containsAll(List.of(b, c, d)), "fixture geometry");
        for (int radius : new int[]{-20, -1, 0, 3, 4, 50}) {
            var visible = WORLD.getVisiblePlayer(a, Math.max(radius, -1));
            for (boolean fast : new boolean[]{true, false}) {
                run(false, () -> sendWritten(a, WRITER, fast, radius, null), 1, ids(visible, 1));
                run(true, () -> sendWrittenBestEffort(a, WRITER, fast, radius, null), 1, ids(visible, 1));
            }
            var neighbors = WORLD.getVisiblePlayer(a, radius);
            run(true, () -> neighbor(a, radius, WRITER), neighbors.isEmpty() ? 0 : 1, ids(neighbors, 1));
        }

        run(false, () -> sendWritten(a, WRITER, false, -1, pc -> false), 0, List.of());
        run(false, () -> sendWritten(a, WRITER, false, -1, pc -> pc == d), 1, ids(List.of(d), 1));
        run(false, () -> sendWritten(a, WRITER, false, -1, pc -> {
            if (pc == b) throw BROKEN;
            return true;
        }), 1, ids(screen.stream().filter(pc -> pc != b).toList(), 1));
        b.socket.connected = false;
        run(true, () -> neighbor(a, 0, WRITER), 0, List.of());
        run(false, () -> sendWritten(a, WRITER, false, 0, null), 0, List.of());
        b.socket.connected = true;
        run(false, () -> sendWritten(a, out -> {
            WRITER.write(out);
            b.socket.current = false;
        }, false, 0, null), 1, List.of());
        // The legacy unscoped recipient route does not apply the character check.
        run(true, () -> neighbor(a, 0, WRITER), 1, ids(same, 1));
        b.socket.current = true;

        var self = selfAndVisible(a);
        run(false, () -> sendWrittenSelfAndVisible(a, WRITER), 1, ids(self, 1));
        run(true, () -> sendWrittenSelfAndVisibleBestEffort(a, WRITER), 1, ids(self, 1));
        run(false, () -> sendRawSelfAndVisible(a, new byte[]{1}), 0, ids(self, 1));
        run(true, () -> sendWrittenLargeSelfAndVisible(a, LARGE, out -> {
            ++writes;
            out.put((byte) 3).position(LARGE);
        }), 1, ids(self, 3));
        var repeated = nested(a);
        check(repeated.stream().filter(pc -> pc == a).count() == 3, "missing nested duplicates");
        run(false, () -> sendWrittenNestedVisible(a, WRITER), 1, ids(repeated, 1));
        run(true, () -> sendWrittenNestedVisibleBestEffort(a, WRITER), 1, ids(repeated, 1));
        System.out.println("PASS delivery, six radii, filters, stale recipient, raw + large, self-first, "
                + repeated.size() + " repeated nested sends");

        assertReuse(a, () -> {
            run(false, () -> expectBroken(() -> sendWritten(a, BAD, false, -1, null)), 1, List.of());
            run(true, () -> sendWrittenBestEffort(a, BAD, false, 0, null), 1, List.of());
            run(true, () -> neighbor(a, -1, BAD), 1, List.of());
            run(false, () -> expectBroken(() -> sendWrittenNestedVisible(a, BAD)), 1, List.of());
            run(true, () -> sendWrittenNestedVisibleBestEffort(a, BAD), 1, List.of());
            run(false, () -> expectBroken(() -> sendWrittenSelfAndVisible(a, BAD)), 1, List.of());
            run(true, () -> sendWrittenSelfAndVisibleBestEffort(a, BAD), 1, List.of());
            brokenId = b.getId();
            var visibleExceptB = screen.stream().filter(p -> p != b).toList();
            run(false, () -> sendWritten(a, WRITER, false, -1, null), 1, ids(visibleExceptB, 1));
            run(true, () -> neighbor(a, -1, WRITER), 1, ids(visibleExceptB, 1));
            run(true, () -> sendWrittenNestedVisibleBestEffort(a, WRITER), 1,
                    ids(repeated.stream().filter(p -> p != b).toList(), 1));
            run(true, () -> sendWrittenSelfAndVisibleBestEffort(a, WRITER), 1,
                    ids(self.stream().filter(p -> p != b).toList(), 1));
            run(false, () -> expectBroken(() -> sendWrittenNestedVisible(a, WRITER)), 1,
                    ids(repeated.subList(0, repeated.indexOf(b)), 1));
            run(false, () -> expectBroken(() -> sendWrittenSelfAndVisible(a, WRITER)), 1,
                    ids(self.subList(0, self.indexOf(b)), 1));
            brokenId = -1;
        });
        System.out.println("PASS injected encoder and FIFO errors, single freeze, recovery and pooled release");

        var expected = new ArrayList<>(ids(screen, 2));
        expected.addAll(ids(repeated, 1));
        assertReuse(a, () -> run(false, () -> sendWrittenNestedVisible(a, out -> {
            sendWritten(a, inner -> { ++writes; inner.put((byte) 2); }, false, -1, null);
            WRITER.write(out);
        }), 2, expected));

        // A login during the explicit self send must be visible to the subsequent snapshot.
        var oldSelf = new ArrayList<>(ids(self, 1));
        oldSelf.add((nextId + 1) * 10 + 1);
        run(false, () -> sendWrittenSelfAndVisible(a, out -> {
            WRITER.write(out);
            add(4, 2, MAP);
        }), 1, oldSelf);
        System.out.println("PASS reentrant nested sends, self precedes viewer snapshot, scratch LIFO reuse");
    }
    private static void checkPeak() {
        Viewer eye = add(0, 0, MAP);
        Viewer first = add(-12, 0, MAP);
        Viewer last = add(12, 0, MAP);
        for (int i = 0; i < 512; ++i) add(-25, 0, MAP);
        check(WORLD.getVisiblePlayer(eye).equals(List.of(first, last)), "peak geometry");
        check(WORLD.getVisiblePlayer(first).size() == 513 && WORLD.getVisiblePlayer(last).size() == 1,
                "peak size");
        for (boolean bestEffort : new boolean[]{false, true}) {
            var outer = WORLD.borrowVisiblePlayerFast(eye);
            var inner = WORLD.borrowVisiblePlayerFast(eye);
            WORLD.releaseVisiblePlayerFast(inner);
            WORLD.releaseVisiblePlayerFast(outer);
            run(bestEffort, () -> {
                if (bestEffort) sendWrittenNestedVisibleBestEffort(eye, WRITER);
                else sendWrittenNestedVisible(eye, WRITER);
            }, 1, ids(nested(eye), 1));
            check(inner.isEmpty() && outer.isEmpty(), "peak list not cleared");
            var newOuter = WORLD.borrowVisiblePlayerFast(eye);
            var newInner = WORLD.borrowVisiblePlayerFast(eye);
            check(newOuter == outer && (BEFORE || newInner != inner), "oversized inner list retained");
            WORLD.releaseVisiblePlayerFast(newInner);
            WORLD.releaseVisiblePlayerFast(newOuter);
        }
        System.out.println("PASS nested first=513 last=1, peak cleanup, both policies");
    }

    private static void checkCrowd() {
        Viewer eye = add(0, 0, MAP);
        for (int size : new int[]{8, 128, 512, 513, 2050}) {
            while (players.size() <= size) add(0, 0, MAP);
            var visible = WORLD.getVisiblePlayer(eye);
            check(visible.size() == size, "crowd");
            var old = WORLD.borrowVisiblePlayerFast(eye, -1);
            check(old.equals(visible), "crowd lookup");
            WORLD.releaseVisiblePlayerFast(old);
            check(old.isEmpty(), "large reference cleanup");
            var next = WORLD.borrowVisiblePlayerFast(eye, -1);
            check((old == next) == (size <= 512), "retention threshold");
            WORLD.releaseVisiblePlayerFast(next);
            var expected = ids(visible, 1);
            run(false, () -> sendWritten(eye, WRITER, false, -1, null), 1, expected);
            run(true, () -> neighbor(eye, 50, WRITER), 1, expected);
            run(true, () -> sendWrittenSelfAndVisibleBestEffort(eye, WRITER), 1, ids(selfAndVisible(eye), 1));
        }
        System.out.println("PASS 8/128/512/513/2050 viewers, lookup order, 512 retention boundary");
    }

    private static void stats(com.sun.management.ThreadMXBean bean, String route, int size, int sends,
            Runnable call) {
        int rounds = Math.clamp(180000 / sends, 3, 12000);
        for (int i = 0; i < Math.max(1, rounds / 2); ++i) call.run();
        total = writes = 0;
        long before = bean.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < rounds; ++i) call.run();
        long bytes = bean.getCurrentThreadAllocatedBytes() - before;
        check(total == rounds * sends && writes == rounds, "benchmark delivery count");
        stateClean();
        System.out.printf(java.util.Locale.ROOT, "ALLOC route=%s viewers=%d sends=%d rounds=%d B/op=%.1f%n",
                route, size, sends, rounds, (double) bytes / rounds);
    }

    private static void allocations() {
        var bean = (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
        check(bean.isThreadAllocatedMemorySupported(), "per-thread allocation tracking unavailable");
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        measuring = true;
        Viewer eye = add(0, 0, MAP);
        for (int size : new int[]{8, 128, 512, 513, 2050}) {
            while (players.size() <= size) add(0, 0, MAP);
            stats(bean, "written", size, size, () -> sendWritten(eye, WRITER, false, -1, null));
            stats(bean, "neighbor50", size, size, () -> neighbor(eye, 50, WRITER));
            stats(bean, "self", size, size + 1, () -> sendWrittenSelfAndVisible(eye, WRITER));
            if (size <= 512) {
                stats(bean, "nested", size, size * size, () -> sendWrittenNestedVisible(eye, WRITER));
                stats(bean, "nestedOptional", size, size * size,
                        () -> sendWrittenNestedVisibleBestEffort(eye, WRITER));
            }
        }
        measuring = false;
    }

    public static void main(String[] args) {
        Logger.getLogger(CSharedBroadcast.class.getName()).setLevel(Level.OFF);
        check(BEFORE || NEIGHBOR != null, "new neighbor method missing");
        try { checkDelivery(); } finally { clear(); }
        try { checkPeak(); } finally { clear(); }
        try { checkCrowd(); } finally { clear(); }
        if (Boolean.getBoolean("rkern.alloc")) {
            try { allocations(); } finally { clear(); }
        }
        stateClean();
        check(CUserSocket.pool.sharedSourceRefusals() == 0, "pool starvation");
        System.out.println("PASS broadcast checks");
    }
}
