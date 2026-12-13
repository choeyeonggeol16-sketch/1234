package l1j.server.server.model;

import java.io.ByteArrayOutputStream;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.action.CCreatureController;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.world.effect.CEffectSpawn;

/** Use the real 5137 effect definition with isolated test terrain and a local ID counter. */
public final class EffectSpawnCheck {
    static final int X = 32768;
    static final AssertionError fatal = new AssertionError("spawn-test-fatal");
    static boolean after;
    static CWorld world;
    static CMap map;
    static Viewer pc;
    enum Mode { NONE, PERCEIVE, PARTIAL, NOTICE, ERROR, REPLACE, RETIRE }

    static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    static CWorldObject occupant(int id) {
        var replacement = new CWorldObject();
        replacement.setId(id);
        replacement.SetPos(X, X, map);
        world.storeAndEnterWorld(replacement);
        return replacement;
    }

    static final class Viewer extends User {
        Mode mode = Mode.NONE;
        CEffect seen;
        CWorldObject replacement;
        int notices;
        int partial;
        void arm(Mode value) {
            mode = value;
            seen = null;
            replacement = null;
            notices = partial = 0;
        }
        CEffect effect() {
            for (CWorldObject o : world.values()) if (o instanceof CEffect e) return e;
            return null;
        }
        // Avoid duplicating the explicit post-registration perceive call during enter.
        @Override public void inSight(CWorldObject o) {}
        @Override public CCreatureController getCreatureController() {
            if (mode == Mode.PARTIAL && effect() != null) {
                seen = effect();
                ++partial;
                throw new IllegalStateException("spawn-test-enter");
            }
            return super.getCreatureController();
        }
        @Override public CUserSocket getNetConnection() {
            if (mode == null || mode == Mode.NONE || seen != null) return null;
            seen = effect();
            if (seen == null) return null;
            if (mode == Mode.ERROR) throw fatal;
            if (mode == Mode.REPLACE) replacement = occupant(seen.getId());
            if (mode == Mode.RETIRE) seen.deleteMe();
            throw new IllegalStateException("spawn-test-perceive");
        }
        @Override public void removeKnownObject(CWorldObject object) {
            if (object == seen) {
                notices++;
                if (mode == Mode.NOTICE) throw new IllegalStateException("spawn-test-notice");
            }
            super.removeKnownObject(object);
        }
    }

    static CEffect spawn(int duration) {
        return CEffectSpawn.getInstance().spawnEffect(5137, duration, X, X, (short)0);
    }

    static boolean visible(CWorldObject o) {
        return world.getClusterGrid().queryNearby(pc, 1).stream().anyMatch(x -> x == o);
    }

    static void fail(Mode mode) {
        pc.arm(mode);
        CEffect result = null;
        var errors = new ByteArrayOutputStream();
        PrintStream stderr = System.err;
        boolean propagated = false;
        try (var capture = new PrintStream(errors, true, StandardCharsets.UTF_8)) {
            System.setErr(capture);
            try { result = spawn(300000); }
            catch (AssertionError e) {
                if (e != fatal) throw e;
                propagated = true;
            }
        } finally {
            System.setErr(stderr);
        }
        var effect = pc.seen;
        String log = errors.toString(StandardCharsets.UTF_8);
        check(effect != null && propagated == (mode == Mode.ERROR), mode + " failure interception " + log);
        check(effect.npcDeleteDeadlineMs() == 0, mode + " scheduled deletion unexpectedly");
        if (mode != Mode.ERROR) check(log.contains(mode == Mode.PARTIAL ? "spawn-test-enter" : "spawn-test-perceive"), log);
        boolean retained = world.findObject(effect.getId()) == effect;
        boolean expectedLeak = !after && mode != Mode.REPLACE && mode != Mode.RETIRE;
        check(retained == expectedLeak && visible(effect) == expectedLeak, mode + " owner or visibility");
        check(result == (after || propagated ? null : effect), mode + " result");
        if (mode == Mode.REPLACE) {
            check(pc.replacement != null && world.findObject(effect.getId()) == pc.replacement
                    && visible(pc.replacement) && pc.notices == 0, "replacement changed");
            world.leaveAndRemoveObject(pc.replacement);
        } else if (after) {
            check(effect.isDestroyed(), mode + " not destroyed");
            if (mode == Mode.NOTICE) check(log.contains("spawn-test-notice"), log);
            if (mode == Mode.PARTIAL) check(pc.partial > 0, "no partial registration");
            int before = pc.notices;
            effect.deleteMe();
            check(before == pc.notices, mode + " duplicate cleanup");
        }
        System.out.println("OBSERVATION " + mode + " retained=" + retained + " returned=" + (result != null)
                + " notices=" + pc.notices + " errorPropagated=" + propagated);
        pc.mode = Mode.NONE;
        if (retained) effect.deleteMe();
        check(world.values().isEmpty(), mode + " residue");
    }

    static void run() {
        map = CWorldMap.getInstance().getMap((short)0);
        world = CWorld.getInstance();
        pc = new Viewer();
        pc.setId(99999);
        pc.SetPos(X, X, map);
        world.getClusterGrid().enterSilently(pc);
        for (Mode mode : Mode.values()) if (mode != Mode.NONE) fail(mode);
        world.getClusterGrid().leaveSilently(pc);
        CWorldObject original = occupant(IdFactory.getInstance().nextId() + 1);
        var conflict = spawn(300000);
        check((conflict == null) == after, "ID collision result");
        check(world.findObject(original.getId()) == (after ? original : conflict), "ID collision owner");
        if (after) {
            check(visible(original), "existing spatial entry");
            world.leaveAndRemoveObject(original);
        } else conflict.deleteMe();
        System.out.println("OBSERVATION collision originalPreserved=" + after);
        for (int duration : new int[]{0, 300000}) {
            CEffect normal = spawn(duration);
            check(normal != null && visible(normal) && world.findObject(normal.getId()) == normal
                    && !normal.isDestroyed(), "healthy publication");
            check((normal.npcDeleteDeadlineMs() > 0) == (duration > 0), "normal deadline");
            normal.deleteMe();
            normal.deleteMe();
            check(!visible(normal) && world.values().isEmpty(), "normal removal");
        }
        check(CEffectSpawn.getInstance().spawnEffect(Integer.MAX_VALUE, 300000, X, X, (short)0) == null, "unknown template");
        System.out.println("PASS effect spawn " + (after ? "after" : "before") + " six failures, collision and two normal lifetimes");
    }

    public static void main(String[] args) {
        if (args.length != 1 || !(args[0].equals("before") || args[0].equals("after"))) throw new IllegalArgumentException();
        after = args[0].equals("after");
        try { run(); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
