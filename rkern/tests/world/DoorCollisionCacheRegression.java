package l1j.server.server.model.map;

import java.lang.foreign.MemorySegment;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/** Door collision coverage shared by eager, lazy byte, and lazy packed layouts. */
public final class DoorCollisionCacheRegression {
    private static final int X = 32500;
    private static final int Y = 32600;
    private static final int WIDTH = 11;
    private static final int HEIGHT = 13;
    private static final int[] DX = {0, 1, 1, 1, 0, -1, -1, -1};
    private static final int[] DY = {-1, -1, 0, 1, 1, 1, 0, -1};

    public static void main(String[] args) throws Exception {
        String layout = args.length == 0 ? "lazy" : args[0];
        check(args.length <= 1 && (layout.equals("eager") || layout.equals("lazy") || layout.equals("packed")),
                "expected eager, lazy, or packed layout");
        countsAndBounds(layout);
        neighborBits(layout);
        movementAndRay();
        cloneIsolation(layout);
        if (!layout.equals("eager")) firstPublication();
        concurrentReadersAndWriters(layout);
        System.out.println("PASS " + layout + " door storage, versions, geometry, concurrent writers/readers and map generations");
    }

    private static void countsAndBounds(String layout) throws Exception {
        var map = map(101);
        int x = X + 1, y = Y + 1;
        assertFootprint(map, layout, false);
        check(!map.isClosedDoorCached(x, y) && !map.isExistDoor(x, y), "virgin map has no closed door");
        map.AdjustClosedDoor(x, y, 0);
        map.AdjustClosedDoor(x, y, -1);
        map.AdjustClosedDoor(X - 1, Y, 1);
        map.AdjustClosedDoor(X, Y + HEIGHT, 1);
        check(map.getDoorVersion() == 0, "nonpositive virgin or out-of-bounds changes do not publish a version");
        assertFootprint(map, layout, false);

        map.AdjustClosedDoor(x, y, 1);
        check(map.isClosedDoorCached(x, y) && map.isExistDoor(x, y) && map.getDoorVersion() == 1,
                "first positive change publishes cache and version");
        assertFootprint(map, layout, true);
        map.AdjustClosedDoor(x, y, 2);
        map.AdjustClosedDoor(x, y, 0);
        map.AdjustClosedDoor(x, y, -2);
        check(map.isClosedDoorCached(x, y) && map.getDoorVersion() == 1,
                "positive-to-positive reference count does not change blocking or version");
        expectUnderflow(map, x, y, -2);
        check(map.isClosedDoorCached(x, y) && map.getDoorVersion() == 1,
                "rejected count does not alter live door");
        map.AdjustClosedDoor(x, y, -1);
        check(!map.isClosedDoorCached(x, y) && map.getDoorVersion() == 2, "last reference opens the tile once");
        expectUnderflow(map, x, y, -1);
        map.AdjustClosedDoor(X + WIDTH, Y, -1);
        check(!map.isClosedDoorCached(Integer.MIN_VALUE, Integer.MAX_VALUE) && map.getDoorVersion() == 2,
                "out-of-range reads and writes cannot alias a tile or bump version");
        assertFootprint(map, layout, true);

        var special = flatMap(4, 32518, 32188);
        special.AdjustClosedDoor(32519, 32191, 1);
        special.AdjustClosedDoor(32520, 32189, 1);
        check(!special.isClosedDoorCached(32519, 32191) && !special.isClosedDoorCached(32520, 32189)
                && special.getDoorVersion() == 0, "map 4 exclusion remains effective within rectangular storage");
        assertFootprint(special, layout, false);
        special.AdjustClosedDoor(32520, 32190, 1);
        check(special.isClosedDoorCached(32520, 32190) && special.getDoorVersion() == 1, "first valid map 4 tile");
    }

    private static void neighborBits(String layout) throws Exception {
        var map = flatMap(102, X, Y);
        int[] offsets = {0, 1, 7, 8, 12, 13, 62, 63, 64, 65, 127, 128, WIDTH * HEIGHT - 1};
        var expected = new boolean[WIDTH * HEIGHT];
        for (int offset : offsets) {
            set(map, offset, 1);
            expected[offset] = true;
        }
        assertFootprint(map, layout, true);
        assertTiles(map, expected);
        for (int i = 0; i < offsets.length; i += 2) {
            int offset = offsets[i];
            set(map, offset, -1);
            expected[offset] = false;
        }
        assertTiles(map, expected);
        for (int i = 1; i < offsets.length; i += 2) set(map, offsets[i], -1);
        Arrays.fill(expected, false);
        assertTiles(map, expected);
        check(map.getDoorVersion() == offsets.length * 2, "each bit insertion and removal changed one tile version");
    }

    private static void movementAndRay() {
        var map = map(103);
        int x = X + 5, y = Y + 6;
        for (int heading = 0; heading < DX.length; heading++) {
            int nx = x + DX[heading], ny = y + DY[heading];
            int beyondX = nx + DX[heading], beyondY = ny + DY[heading];
            check(map.isMovePassableGeo(x, y, heading) && map.isMovePassableGeoNpc(x, y, heading)
                    && map.isArrowPassable(x, y, heading) && map.isRayTraceable(x, y, beyondX, beyondY),
                    "open movement and arrow geometry " + heading);
            map.AdjustClosedDoor(nx, ny, 1);
            check(!map.isMovePassableGeo(x, y, heading) && !map.isMovePassableGeoNpc(x, y, heading)
                    && !map.isArrowPassable(x, y, heading) && !map.isRayTraceable(x, y, beyondX, beyondY),
                    "closed destination blocks movement, directional arrow and intermediate ray " + heading);
            check(map.isRayTraceable(x, y, nx, ny) && map.getOriginalTile(nx, ny) == 0x0f,
                    "final door remains attackable with original terrain bits " + heading);
            map.AdjustClosedDoor(nx, ny, -1);
            if ((heading & 1) != 0) {
                map.AdjustClosedDoor(x, ny, 1);
                check(map.isMovePassableGeoNpc(x, y, heading), "one open NPC diagonal path " + heading);
                map.AdjustClosedDoor(nx, y, 1);
                check(map.isMovePassableGeo(x, y, heading) && map.isArrowPassable(x, y, heading)
                        && !map.isMovePassableGeoNpc(x, y, heading), "both NPC diagonal intermediates blocked " + heading);
                map.AdjustClosedDoor(x, ny, -1);
                check(map.isMovePassableGeoNpc(x, y, heading), "other NPC diagonal path still usable " + heading);
                map.AdjustClosedDoor(nx, y, -1);
            }
        }
        map.setPassable(x + 1, y, false);
        check(!map.isMovePassableGeo(x, y, 2) && !map.isMovePassableGeoNpc(x, y, 2)
                && !map.isClosedDoorCached(x + 1, y), "terrain collision remains separate from closed-door bits");
        check(!map.isMovePassableGeo(X, Y, 7) && !map.isMovePassableGeoNpc(X, Y, 7)
                && !map.isArrowPassable(X, Y, 8) && !map.isRayTraceable(x, y, X - 1, Y),
                "out-of-bounds destinations and invalid headings rejected");
        check(map.isRayTraceable(x, y, x, y), "zero-distance ray behavior");
    }

    private static void cloneIsolation(String layout) throws Exception {
        var template = map(104);
        set(template, 7, 1);
        var direct = new L1V1Map(template);
        assertFootprint(direct, layout, false);
        check(!closed(direct, 7) && direct.getDoorVersion() == 0, "copy constructor does not inherit runtime doors");
        set(direct, 7, 1);
        set(direct, 7, -1);
        check(closed(template, 7) && template.getDoorVersion() == 1, "direct copy cannot mutate template state");

        var maps = new L1WorldMap(Map.of(template.getId(), template));
        var old = (L1V1Map) maps.tryCloneMap(template.getId(), 105);
        check(old != null && !closed(old, 7), "first instance begins with fresh door state");
        assertFootprint(old, layout, false);
        set(old, 63, 1);
        check(maps.removeMap(old), "first instance retired");
        var fresh = (L1V1Map) maps.tryCloneMap(template.getId(), 105);
        check(fresh != null && fresh != old && !closed(fresh, 63) && fresh.getDoorVersion() == 0,
                "numeric map ID reuse has a clean door state");
        assertFootprint(fresh, layout, false);
        set(fresh, 64, 1);
        set(old, 63, -1);
        check(!maps.removeMap(old) && maps.findMap(105) == fresh && closed(fresh, 64)
                && fresh.getDoorVersion() == 1 && closed(template, 7), "old instance updates leave replacement and template intact");
        check(maps.removeMap(fresh), "replacement retired");
    }

    private static void firstPublication() throws Exception {
        var cache = L1V1Map.class.getDeclaredField("_closedDoorCache");
        cache.setAccessible(true);
        var map = map(107);
        var ready = new CountDownLatch(1);
        var done = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        int offset = 63;
        Thread.ofPlatform().daemon().start(() -> {
            try {
                check(cache.get(map) == null && !closed(map, offset), "reader started before first allocation");
                ready.countDown();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (cache.get(map) == null && System.nanoTime() < deadline) Thread.onSpinWait();
                check(cache.get(map) != null && closed(map, offset), "published segment included the initial closed bit");
            } catch (Throwable problem) {
                failure.set(problem);
            } finally {
                done.countDown();
            }
        });
        await(ready, "door reader ready before first allocation");
        set(map, offset, 1);
        await(done, "door reader observed first publication");
        if (failure.get() != null) throw new AssertionError("initial door publication", failure.get());
    }

    private static void concurrentReadersAndWriters(String layout) throws Exception {
        var map = map(106);
        var failure = new AtomicReference<Throwable>();
        var stopReaders = new AtomicBoolean();
        int writers = 4;
        int cycles = 4_000;
        int shared = 70;
        var start = new CountDownLatch(1);
        var firstWrites = new CountDownLatch(writers);
        var startToggling = new CountDownLatch(1);
        var done = new CountDownLatch(writers);
        var readersDone = new CountDownLatch(2);
        var readersReady = new CountDownLatch(2);
        for (int worker = 0; worker < writers; worker++) {
            int offset = 71 + worker;
            Thread.ofPlatform().daemon().start(() -> {
                try {
                    await(start, "concurrent first writes");
                    set(map, shared, 1);
                    set(map, offset, 1);
                    firstWrites.countDown();
                    await(startToggling, "concurrent reads started");
                    for (int i = 0; i < cycles && failure.get() == null; i++) {
                        set(map, offset, -1);
                        check(!closed(map, offset) && closed(map, shared), "named bit cleared while shared door stays closed");
                        set(map, offset, 1);
                        check(closed(map, offset) && closed(map, shared), "named bit republished while shared door stays closed");
                    }
                    set(map, offset, -1);
                } catch (Throwable problem) {
                    failure.compareAndSet(null, problem);
                } finally {
                    done.countDown();
                }
            });
        }
        start.countDown();
        try {
            await(firstWrites, "all shared and adjacent closed bits published");
            assertFootprint(map, layout, true);
            for (int offset = shared; offset <= shared + writers; offset++) check(closed(map, offset), "first write visible");
            check(map.getDoorVersion() == writers + 1, "concurrent reference increments publish one shared transition");
            for (int reader = 0; reader < 2; reader++) {
                Thread.ofPlatform().daemon().start(() -> {
                    try {
                        check(closed(map, shared), "initial shared door visible to reader");
                        readersReady.countDown();
                        while (!stopReaders.get() && failure.get() == null) {
                            check(closed(map, shared) && !closed(map, shared - 1) && !closed(map, shared + writers + 1),
                                    "concurrent updates never lose shared or contaminate open neighbor bits");
                            int x = X + shared / HEIGHT, y = Y + shared % HEIGHT;
                            check(!map.isMovePassableGeo(x - 1, y, 2) && !map.isMovePassableGeoNpc(x - 1, y, 2),
                                    "reader always sees closed door in movement lookups");
                        }
                    } catch (Throwable problem) {
                        failure.compareAndSet(null, problem);
                    } finally {
                        readersDone.countDown();
                    }
                });
            }
            await(readersReady, "all door readers observed the published cache");
            startToggling.countDown();
            await(done, "all adjacent door writers completed");
        } finally {
            startToggling.countDown();
            stopReaders.set(true);
        }
        await(readersDone, "all door readers completed");
        if (failure.get() != null) throw new AssertionError("concurrent door behavior", failure.get());
        for (int offset = shared + 1; offset <= shared + writers; offset++) check(!closed(map, offset), "all adjacent bits cleared");
        set(map, shared, -writers);
        check(!closed(map, shared) && map.getDoorVersion() == 2 + writers * (cycles * 2 + 2),
                "shared count and all concurrent transitions reconciled exactly");
    }

    private static void assertTiles(L1V1Map map, boolean[] expected) {
        for (int i = 0; i < expected.length; i++) check(closed(map, i) == expected[i], "closed tile at offset " + i);
    }

    private static boolean closed(L1V1Map map, int offset) {
        return map.isClosedDoorCached(X + offset / HEIGHT, Y + offset % HEIGHT);
    }

    private static void set(L1V1Map map, int offset, int delta) {
        map.AdjustClosedDoor(X + offset / HEIGHT, Y + offset % HEIGHT, delta);
    }

    private static void expectUnderflow(L1V1Map map, int x, int y, int delta) {
        try {
            map.AdjustClosedDoor(x, y, delta);
            throw new AssertionError("expected count underflow");
        } catch (IllegalStateException expected) {
            check(expected.getMessage().startsWith("Unbalanced door collision"), "standard count underflow outcome");
        }
    }

    private static void assertFootprint(L1V1Map map, String layout, boolean allocated) throws Exception {
        var field = L1V1Map.class.getDeclaredField("_closedDoorCache");
        field.setAccessible(true);
        MemorySegment segment = (MemorySegment) field.get(map);
        if (!allocated && !layout.equals("eager")) {
            check(segment == null, "untouched door storage was not allocated");
        } else {
            long tiles = (long) map.getWidth() * map.getHeight();
            long expected = layout.equals("packed") ? (tiles + 7) >>> 3 : tiles;
            check(segment != null && segment.byteSize() == expected, "allocated native door bytes " + expected);
        }
    }

    private static L1V1Map map(int id) {
        byte[][] tiles = new byte[WIDTH][HEIGHT];
        for (byte[] column : tiles) Arrays.fill(column, (byte) 0x0f);
        return new L1V1Map(id, tiles, X, Y, false, true, true, true,
                true, true, true, true, true, true, true, false);
    }

    private static L1V1Map flatMap(int id, int x, int y) {
        byte[] tiles = new byte[WIDTH * HEIGHT];
        Arrays.fill(tiles, (byte) 0x0f);
        return new L1V1Map(id, tiles, WIDTH, HEIGHT, x, y, false, true, true, true,
                true, true, true, true, true, true, true, false);
    }

    private static void await(CountDownLatch latch, String message) throws InterruptedException {
        check(latch.await(5, TimeUnit.SECONDS), message);
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
