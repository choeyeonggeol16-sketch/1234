package l1j.server.server.model.ai.core;

import com.sun.management.ThreadMXBean;
import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Random;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;

/** Run this same binary on both classpaths, compare every RESULT line. No server or map files. */
public final class PathStraightCheck {
    static final int X = 32755, Y = 32807;
    static volatile long sink;
    static final ThreadMXBean ALLOC = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    static long calls, allowed, firstSteps, buildHash, liveHash, firstHash, graphHash, terrainProbes, boundProbes;
    static int graphs, nodes, edges;

    static long mix(long h, long v) {
        return (h ^ v) * 1099511628211L;
    }

    static void check(boolean value, String msg) {
        if (!value) throw new AssertionError(msg);
    }

    static byte[][] open(int width, int height) {
        byte[][] data = new byte[width][height];
        for (byte[] col : data) Arrays.fill(col, (byte) 3);
        return data;
    }

    /** Fingerprint order, arguments and results of actual map calls, including early exits. */
    static final class TraceMap extends CTileMap {
        long hash;
        final MethodHandle buildPath;
        TraceMap(int id, byte[][] data, int x, int y) throws Throwable {
            super(id, data, x, y, false, true, true, true, true, true, true, true, true, true, true, false);
            buildPath = builder(this);
        }
        @Override public boolean isInMap(int x, int y) {
            boolean ok = super.isInMap(x, y);
            ++boundProbes;
            hash = mix(mix(mix(hash, x), y), ok ? 11 : 12);
            return ok;
        }
        @Override public boolean isMovePassableGeoNpc(int x, int y, int h) {
            ++terrainProbes;
            hash = mix(mix(mix(hash, x), y), h);
            boolean ok = super.isMovePassableGeoNpc(x, y, h);
            hash = mix(hash, ok ? 21 : 22);
            return ok;
        }
    }

    static MethodHandle builder(CMap map) throws Throwable {
        Class<?> cls = Class.forName(PathMaker.class.getName() + "$Builder");
        var lookup = MethodHandles.privateLookupIn(cls, MethodHandles.lookup());
        Object object = lookup.findConstructor(cls, MethodType.methodType(void.class, CMap.class)).invoke(map);
        return lookup.findVirtual(cls, "moveStraight3",
                MethodType.methodType(boolean.class, int.class, int.class, int.class, int.class)).bindTo(object);
    }

    static boolean test(TraceMap map, int x, int y, int tx, int ty) throws Throwable {
        map.hash = 1;
        boolean build = (boolean) map.buildPath.invokeExact(x, y, tx, ty);
        buildHash = mix(mix(buildHash, map.hash), build ? 1 : 0);
        map.hash = 2;
        boolean live = PathNodeWorld.moveStraight(map, x, y, tx, ty);
        liveHash = mix(mix(liveHash, map.hash), live ? 1 : 0);
        map.hash = 3;
        int step = PathNodeWorld.firstStraightHeading(map, x, y, tx, ty);
        firstHash = mix(mix(firstHash, map.hash), step);
        check(build == live, "graph and runtime disagree");
        check(step >= -1 && step < 8, "bad heading");
        if (x == tx && y == ty) check(build && step == -1, "same tile");
        ++calls;
        if (live) ++allowed;
        if (step != -1) ++firstSteps;
        return live;
    }

    static void graph(TraceMap map) {
        map.hash = 4;
        PathGraph g = PathMaker.build(map);
        ++graphs;
        nodes += g.nodeCount();
        edges += g.edgeTarget.length;
        graphHash = mix(graphHash, map.hash);
        for (int[] array : new int[][] {g.nodeX, g.nodeY, g.edgeStart, g.edgeTarget, g.sectionHead, g.nodeNextInSection}) {
            graphHash = mix(graphHash, array.length);
            for (int v : array) graphHash = mix(graphHash, v);
        }
        for (byte v : g.edgeCount) graphHash = mix(graphHash, v);
    }

    static void exhaust(TraceMap map) throws Throwable {
        int x0 = map.getX() - 1, y0 = map.getY() - 1;
        int x1 = map.getX() + map.getWidth(), y1 = map.getY() + map.getHeight();
        for (int x = x0; x <= x1; x++) for (int y = y0; y <= y1; y++)
            for (int tx = x0; tx <= x1; tx++) for (int ty = y0; ty <= y1; ty++)
                test(map, x, y, tx, ty);
        graph(map);
    }

    static void cases() throws Throwable {
        check(!PathNodeWorld.moveStraight(null, 0, 0, 0, 0), "null map");
        check(PathNodeWorld.firstStraightHeading(null, 0, 0, 1, 1) == -1, "null heading");
        TraceMap map = new TraceMap(117, open(7, 7), X, Y);
        int x = X + 3, y = Y + 3;
        check(!test(map, X - 1, Y, X, Y), "start outside");
        check(!test(map, X, Y, X, Y - 1), "target outside");
        check(test(map, X - 1, Y - 1, X - 1, Y - 1), "same outside");
        for (int dx : new int[] {-1, 1}) for (int dy : new int[] {-1, 1}) {
            int heading = dx == 1 ? (dy == -1 ? 1 : 3) : (dy == -1 ? 7 : 5);
            check(test(map, x, y, x + dx, y + dy), "open diagonal");
            check(PathNodeWorld.firstStraightHeading(map, x, y, x + dx, y + dy) == heading, "direction");
            for (int i = 0; i < 2; ++i) {
                int mx = i == 0 ? x + dx : x, my = i == 0 ? y : y + dy;
                map.AdjustClosedDoor(mx, my, 1);
                check(map.isMovePassableGeoNpc(x, y, heading), "one L-shaped route should remain");
                check(!test(map, x, y, x + dx, y + dy), "both L-shaped routes required");
                check(PathNodeWorld.firstStraightHeading(map, x, y, x + dx, y + dy) == -1, "corner cut");
                map.AdjustClosedDoor(mx, my, -1);
                check(test(map, x, y, x + dx, y + dy), "door reopened");
            }
        }
        exhaust(map);
        map.AdjustClosedDoor(x, y, 1);
        map.setPassable(x + 1, y, false);
        exhaust(map);
        map.AdjustClosedDoor(x, y, -1);
        map.setPassable(x + 1, y, true);
        exhaust(map);
        exhaust(new TraceMap(4, open(7, 7), 33947, 32187));
        for (int mask = 0; mask < 4; mask++) {
            byte[][] tiles = open(7, 7);
            for (byte[] col : tiles) Arrays.fill(col, (byte) mask);
            exhaust(new TraceMap(117, tiles, -3, -3));
        }
        Random r = new Random(0xb49d242L);
        for (int k = 0; k < 5; k++) {
            byte[][] data = open(43, 31);
            for (byte[] col : data) for (int j = 0; j < col.length; j++) {
                if (r.nextInt(6) < k) col[j] = (byte) r.nextInt(4);
            }
            TraceMap m = new TraceMap(117, data, X, Y);
            for (int i = 0; i < k; i++) m.AdjustClosedDoor(X + r.nextInt(43), Y + r.nextInt(31), 1);
            for (int i = 0; i < 20000; i++) {
                test(m, X + r.nextInt(45) - 1, Y + r.nextInt(33) - 1,
                        X + r.nextInt(45) - 1, Y + r.nextInt(33) - 1);
            }
            graph(m);
        }
        TraceMap longMap = new TraceMap(117, open(512, 127), -230, -61);
        for (int i = 0; i < 127; i++) {
            check(test(longMap, -230, -61, 281, i - 61), "long ramp");
            check(test(longMap, 281, i - 61, -230, -61), "long reverse");
        }
        check(edges > 0, "no graph edges exercised");
        System.out.printf("RESULT cases=%d allowed=%d steps=%d build=%016x live=%016x first=%016x%n",
                calls, allowed, firstSteps, buildHash, liveHash, firstHash);
        System.out.printf("RESULT graphs=%d nodes=%d edges=%d graph=%016x bounds=%d terrain=%d%n",
                graphs, nodes, edges, graphHash, boundProbes, terrainProbes);
    }

    static long loop(CTileMap map, MethodHandle b, int mode, int count) throws Throwable {
        long thread = Thread.currentThread().threadId();
        long before = ALLOC.getThreadAllocatedBytes(thread);
        int n = 0;
        for (int i = 0; i < count; i++) {
            int tx = X + 1 + (i & 15), ty = Y + ((i >> 4) & 15);
            if (mode == 0) {
                if ((boolean) b.invokeExact(X, Y, tx, ty)) ++n;
            } else if (mode == 1) {
                if (PathNodeWorld.moveStraight(map, X, Y, tx, ty)) ++n;
            } else n += PathNodeWorld.firstStraightHeading(map, X, Y, tx, ty);
        }
        sink = n;
        return ALLOC.getThreadAllocatedBytes(thread) - before;
    }

    public static void main(String[] args) throws Throwable {
        cases();
        CTileMap plain = new CTileMap(117, open(17, 17), X, Y, false, true, true, true, true, true, true, true, true, true, true, false);
        MethodHandle b = builder(plain);
        check(ALLOC.isThreadAllocatedMemorySupported(), "allocation meter unavailable");
        ALLOC.setThreadAllocatedMemoryEnabled(true);
        for (int mode = 0; mode < 3; mode++) {
            for (int i = 0; i < 4; i++) loop(plain, b, mode, 100_000);
            long bytes = loop(plain, b, mode, 500_000);
            System.out.printf("ALLOC %s calls=500000 bytes=%d sink=%d%n",
                    mode == 0 ? "builder" : mode == 1 ? "runtime" : "first", bytes, sink);
            check(bytes <= 128, "allocating hot loop");
        }
        System.out.println("PASS");
    }
}
