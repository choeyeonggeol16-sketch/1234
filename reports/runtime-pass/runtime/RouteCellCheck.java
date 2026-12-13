import java.io.DataOutputStream;
import java.io.OutputStream;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Modifier;
import java.security.DigestOutputStream;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.Collections;
import java.util.HexFormat;
import java.util.IdentityHashMap;
import java.util.Random;
import java.util.Set;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.ai.core.PathFinder;
import l1j.server.server.model.ai.core.PathNodeWorld;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;
import l1j.server.server.model.map.CWorldMap;

public final class RouteCellCheck {
    private static final int B = 32768;
    private static Instrumentation agent;
    public static void premain(String options, Instrumentation tool) { agent = tool; }
    private static void check(boolean success) {
        if (!success) throw new AssertionError();
    }
    private static long size(Object obj, Set<Object> seen) throws Exception {
        if (obj == null || !seen.add(obj)) return 0L;
        long bytes = agent.getObjectSize(obj);
        if (!obj.getClass().isArray()) {
            check(obj.getClass().getName().startsWith(PathFinder.class.getName()));
            for (var f : obj.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                bytes += size(f.get(obj), seen);
            }
        }
        return bytes;
    }
    private static void report(String mode, PathFinder finder) throws Exception {
        if (agent == null) return;
        Set<Object> seen = Collections.newSetFromMap(new IdentityHashMap<>());
        long bytes = size(finder, seen);
        System.out.printf("OBSERVATION %s bytes=%d objects=%d%n", mode, bytes, seen.size());
    }
    static CMap testMap(int id, boolean maze) {
        byte[][] cells = new byte[128][128];
        for (byte[] column : cells) Arrays.fill(column, (byte) 3);
        if (maze) {
            for (int row = 45; row < 84; row += 2) {
                for (int x = 44; x <= 84; ++x) {
                    if (x != ((row & 2) == 0 ? 84 : 44)) cells[x][row] = 0;
                }
            }
        } else {
            for (int x = 63; x < 66; ++x) Arrays.fill(cells[x], 55, 76, (byte) 0);
        }
        var map = new CTileMap(id, cells, B - 64, B - 64, false, true, true, true,
                true, true, true, true, true, true, true, false);
        CWorldMap.getInstance().addMap(map);
        return map;
    }
    static void cells(CWorldObject actor, DataOutputStream out) throws Exception {
        var f = new PathFinder();
        check(f.bodyRouteDistanceTo(0, 0) == 0 && f.bodyRouteFirstHeadingTo(0, 0) == 0);
        actor.SetPos(B - 31, B);
        f.scanBodyRoute(actor, B - 31, B, false);
        check(f.bodyRouteDistanceTo(B - 31, B) == 0 && f.bodyRouteFirstHeadingTo(B - 31, B) == -1);
        for (int i = 0; i < 262150; ++i) {
            f.scanBodyRoute(null, B, B, true);
            check(f.bodyRouteDistanceTo(0, 0) == -1 && f.bodyRouteFirstHeadingTo(0, 0) == -1);
            if (i == 65532 || i == 131068 || i == 196600) {
                f.scanBodyRoute(actor, B - 30, B, true);
                check(f.bodyRouteDistanceTo(B - 30, B) == 1 && f.bodyRouteFirstHeadingTo(B - 30, B) == 2);
            }
        }
        f.scanBodyRoute(actor, B - 31, B, false);
        check(f.bodyRouteDistanceTo(B - 51, B + 20) == 20);
        check(f.bodyRouteDistanceTo(B - 52, B + 20) == -1);
        var collision = WorldCollisionHash.getInstance();
        var owner = new CWorldObject();
        owner.setId(999);
        CWorld.getInstance().storeObject(owner);
        check(collision.reserveNpcMove((short) 1, B - 30, B, 999, 20000));
        try {
            f.scanBodyRoute(actor, B - 30, B, true);
            check(f.bodyRouteDistanceTo(B - 30, B) == -1);
        } finally {
            collision.cancelNpcMove((short) 1, B - 30, B, 999);
            CWorld.getInstance().removeObject(owner);
        }
        var rand = new Random(194);
        for (int i = 0; i < 512; i++) {
            actor.SetPos(B + rand.nextInt(57) - 28, B + rand.nextInt(57) - 28);
            int tx = actor.getX() + rand.nextInt(71) - 35;
            int ty = actor.getY() + rand.nextInt(71) - 35;
            if (i < 256) f.scanBodyRouteToMeleeRing(actor, tx, ty, i);
            else f.scanBodyRoute(actor, tx, ty, (i & 1) == 0);
            for (int x = B - 47; x <= B + 47; ++x) {
                for (int y = B - 47; y <= B + 47; ++y) {
                    out.writeShort(f.bodyRouteDistanceTo(x, y));
                    out.writeByte(f.bodyRouteFirstHeadingTo(x, y));
                }
            }
        }
        actor.SetPos(B - 20, B - 20, testMap(2, true));
        f.scanBodyRoute(actor, B + 20, B + 20, false);
        int winding = f.bodyRouteDistanceTo(B + 20, B + 20);
        if (winding < 512) throw new AssertionError("maze " + winding);
        System.out.println("PASS signed epoch and wrap, reserved tile, all 256 masks, maze distance=" + winding);
    }
    static void chase(PathFinder f, CWorldObject actor, DataOutputStream out) throws Exception {
        for (int id : new int[]{0, 1, 4095, -1, 4096, Integer.MIN_VALUE, Integer.MAX_VALUE, -4096}) {
            PathFinder probe = new PathFinder();
            for (int tag : new int[]{0, 0, 4096, 0, Integer.MIN_VALUE, 0}) {
                actor.setId(id ^ tag);
                probe.invalidate(actor, 1);
                check(probe.searchTail(actor, B + 5, B, 1, false) != null);
                probe.armInitialChaseAstarTransition(actor);
                out.writeBoolean(probe.consumeInitialChaseAstarTransition(actor));
                check(!probe.consumeInitialChaseAstarTransition(actor));
                probe.armInitialChaseAstarTransition(actor);
                check(!probe.consumeInitialChaseAstarTransition(actor));
            }
        }
        for (int slot = 0; slot < 4096; ++slot) {
            int owner = Integer.MIN_VALUE | slot;
            actor.setId(owner);
            check(f.searchTail(actor, B + 5, B, 1, false) != null);
            f.armInitialChaseAstarTransition(actor);
            actor.setId(slot);
            check(!f.consumeInitialChaseAstarTransition(actor));
            actor.setId(owner);
            check(f.consumeInitialChaseAstarTransition(actor));
            f.armInitialChaseAstarTransition(actor);
            check(!f.consumeInitialChaseAstarTransition(actor));
        }
        check(f.searchTail(actor, B + 5, B, 1, true) != null);
        System.out.println("PASS all 4096 slots, signed aliases, single consumption, repeated arming");
    }
    public static void main(String[] args) throws Exception {
        var map = testMap(1, false);
        PathNodeWorld.getInstance().rebuild(1);
        var actor = new CWorldObject();
        actor.SetPos(B - 10, B, map);
        actor.setId(111);
        var f = new PathFinder();
        report("fresh", f);
        var hash = MessageDigest.getInstance("SHA-256");
        var out = new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(), hash));
        chase(f, actor, out);
        report("both", f);
        cells(actor, out);
        System.out.println("PASS 4620800 distance/heading pairs SHA256=" + HexFormat.of().formatHex(hash.digest()));
    }
}
