package l1j.server.server.model;

import java.lang.reflect.Field;
import java.util.Arrays;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.ai.core.PathNodeWorld;
import l1j.server.server.model.map.L1V1Map;

/** Verifies the public packed-long trail and the backing storage chosen for each actor. */
public final class PassingPositionRegression {
    private static final int CAPACITY = 15;
    private static final long SENTINEL = 0x1234_5678_9abc_def0L;

    public static void main(String[] args) throws Exception {
        final Field backing = L1Character.class.getDeclaredField("_ncPassingPos");
        backing.setAccessible(true);
        final boolean legacyLayout = args.length == 1 && args[0].equals("--legacy-layout");

        final var npc = new L1NpcInstance(null);
        verifyTrail(npc, backing, legacyLayout ? long[].class : int[].class);
        verifyTrail(new L1PcInstance(), backing, long[].class);
        verifyTrail(new L1Character(), backing, long[].class);
        verifyCoordinateBounds(backing, legacyLayout);
        verifyWrappedPromotion(backing, legacyLayout);
        System.out.println("PASS passing-position ring wrap, smoothing, teleport/map resets and lossless coordinates");
    }

    private static void verifyTrail(L1Character actor, Field backing, Class<?> type) throws Exception {
        final TrailMap first = new TrailMap(601);
        actor.setMap(first);
        actor.ResetPassingPos(10, 20, actor.getMapId());
        move(actor, 10, 20, 10, 20);
        check(backing.get(actor) == null, "reset and zero-length steps do not allocate");
        expect(actor);

        move(actor, 10, 20, 11, 20);
        expect(actor, point(11, 20), point(10, 20));
        verifyBacking(backing, actor, type);
        check(actor.GetPassingPosList(null) == 0 && actor.GetPassingPosList(new long[14]) == 0,
                "undersized output rejected");

        for (int x = 11; x < 30; x++) move(actor, x, 20, x + 1, 20);
        final long[] wrapped = new long[CAPACITY];
        for (int i = 0; i < wrapped.length; i++) wrapped[i] = point(30 - i, 20);
        expect(actor, wrapped);

        first.straight = true;
        move(actor, 30, 20, 31, 20);
        wrapped[0] = point(31, 20);
        expect(actor, wrapped);
        verifyBacking(backing, actor, type);

        actor.setX(32);
        expect(actor, wrapped);
        actor.setX(34);
        expect(actor);
        move(actor, 34, 20, 35, 20);
        expect(actor, point(35, 20), point(34, 20));

        actor.setMap(new TrailMap(602));
        expect(actor);
        move(actor, 35, 20, 36, 20);
        expect(actor, point(36, 20), point(35, 20));
        actor.ResetPassingPos(36, 20, actor.getMapId());
        expect(actor);
        move(actor, 36, 20, 36, 21);
        expect(actor, point(36, 21), point(36, 20));
    }

    private static void verifyCoordinateBounds(Field backing, boolean legacyLayout) throws Exception {
        final var npc = new L1NpcInstance(null);
        npc.setMap(new TrailMap(603));
        move(npc, 0, 0, 65_535, 65_535);
        move(npc, 65_535, 65_535, 65_535, 0);
        expect(npc, point(65_535, 0), point(65_535, 65_535), point(0, 0));
        verifyBacking(backing, npc, legacyLayout ? long[].class : int[].class);

        move(npc, 65_535, 0, 65_535, -1);
        expect(npc, point(65_535, -1), point(65_535, 0), point(65_535, 65_535), point(0, 0));
        verifyBacking(backing, npc, long[].class);
        move(npc, 65_535, -1, 65_534, 0);
        expect(npc, point(65_534, 0), point(65_535, -1), point(65_535, 0), point(65_535, 65_535), point(0, 0));

        final var negativeOrigin = new L1NpcInstance(null);
        negativeOrigin.setMap(new TrailMap(604));
        move(negativeOrigin, -1, 0, 0, 0);
        expect(negativeOrigin, point(0, 0), point(-1, 0));
        verifyBacking(backing, negativeOrigin, long[].class);
    }

    private static void verifyWrappedPromotion(Field backing, boolean legacyLayout) throws Exception {
        final var npc = new L1NpcInstance(null);
        npc.setMap(new TrailMap(605));
        for (int x = 65_515; x < 65_535; x++) move(npc, x, 0, x + 1, 0);
        verifyBacking(backing, npc, legacyLayout ? long[].class : int[].class);
        move(npc, 65_535, 0, 65_536, 0);
        final long[] expected = new long[CAPACITY];
        for (int i = 0; i < expected.length; i++) expected[i] = point(65_536 - i, 0);
        expect(npc, expected);
        verifyBacking(backing, npc, long[].class);
    }

    private static void move(L1Character actor, int fromX, int fromY, int toX, int toY) {
        actor.setX(toX);
        actor.setY(toY);
        actor.AddPassingPos(fromX, fromY, toX, toY, actor.getMapId());
    }

    private static long point(int x, int y) {
        return PathNodeWorld.pack(x, y);
    }

    private static void verifyBacking(Field field, L1Character actor, Class<?> encoding) throws Exception {
        final Object stored = field.get(actor);
        check(encoding.isInstance(stored) && java.lang.reflect.Array.getLength(stored) == CAPACITY,
                actor.getClass().getSimpleName() + " uses 15 entries in " + encoding.getSimpleName());
    }

    private static void expect(L1Character actor, long... expected) {
        final long[] actual = new long[CAPACITY];
        Arrays.fill(actual, SENTINEL);
        final int count = actor.GetPassingPosList(actual);
        check(count == expected.length, "unexpected trail length: " + count + " expected " + expected.length);
        for (int i = 0; i < actual.length; i++) {
            check(actual[i] == (i < count ? expected[i] : SENTINEL), "unexpected trail entry " + i);
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static final class TrailMap extends L1V1Map {
        boolean straight;

        TrailMap(int id) {
            super(id, new byte[64][64], 0, 0, false, true, true, true, true,
                    true, true, true, true, true, true, false);
        }

        @Override public boolean isMovePassableGeoNpc(int x, int y, int heading) {
            return straight;
        }
    }
}
