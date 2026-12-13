package l1j.server.server.model;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

import l1j.server.Config;
import l1j.server.server.model.CWorld.CNeighborUsers;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;

/** After-only. Uses real world and user types, with no replacement socket class. */
public final class NeighborCheck {
    private static final int X = 32768;
    private static final CMap MAP = new CTileMap(0, new byte[64][64], X-32, X-32,
            false, true, true, true, true, true, true, true, true, true, true, false);
    private static final CWorld WORLD = CWorld.getInstance();
    private static final LocalWorldMap GRID = WORLD.getClusterGrid();
    private static final List<User> crowd = new ArrayList<>();
    private static final RuntimeException BROKEN = new IllegalArgumentException("injected");
    private static final Error FATAL = new AssertionError("injected");
    private static final CWorldObject BAD = new CWorldObject() {
        @Override public CMap getMap() { throw BROKEN; }
    };
    private static final CWorldObject BAD_ERROR = new CWorldObject() {
        @Override public CMap getMap() { throw FATAL; }
    };
    private static int nextId = 400000;

    private static User add(int x) {
        User pc = new User();
        pc.setId(++nextId);
        pc.SetPos(X+x, X, MAP);
        GRID.enterSilently(pc);
        crowd.add(pc);
        return pc;
    }

    private static void clear() {
        for (User pc : crowd) GRID.leaveSilently(pc);
        crowd.clear();
        check(GRID.getCellCount() == 0);
    }

    private static void check(boolean ok) {
        if (!ok) throw new AssertionError();
    }

    private static void rejected(Runnable action) {
        try { action.run(); }
        catch (IllegalStateException expected) { return; }
        throw new AssertionError("incorrect release or collection succeeded");
    }

    private static void fails(Throwable expected, Runnable action) {
        try { action.run(); }
        catch (Throwable ex) {
            if (ex == expected) return;
            throw new AssertionError("original failure lost", ex);
        }
        throw new AssertionError("missing failure");
    }

    private static void ordered(CNeighborUsers view, List<User> expected) {
        check(view.size() == expected.size());
        for (int i = 0; i < view.size(); ++i) check(view.get(i) == expected.get(i));
    }

    private static List<User> releasedList(User eye) {
        var list = WORLD.borrowVisiblePlayerFast(eye, 0);
        WORLD.releaseVisiblePlayerFast(list);
        check(list.isEmpty());
        return list;
    }

    private static void mixed(User eye) {
        var visible = WORLD.getVisiblePlayer(eye);
        var same = WORLD.getVisiblePlayer(eye, 0);
        check(same.size() == 1 && visible.size() == 3);
        var identity = releasedList(eye);
        var view = WORLD.GetNeighborUsers();
        try (view) {
            check(view.size() == 0);
            view.Collect(eye, -1);
            ordered(view, visible);
            var raw = WORLD.borrowVisiblePlayerFast(eye, -20);
            try {
                check(raw != identity && raw.equals(visible));
                rejected(view::close);
                rejected(() -> view.Collect(null, 0));
                rejected(() -> WORLD.releaseVisiblePlayerFast(new ArrayList<>(raw)));
                ordered(view, visible);
                check(raw.equals(visible));
            } finally { WORLD.releaseVisiblePlayerFast(raw); }
            view.Collect(eye, 0);
            ordered(view, same);
            view.Collect(eye, -20);
            check(view.size() == 0);
        }
        rejected(view::close);
        rejected(() -> view.Collect(eye, 0));
        var raw = WORLD.borrowVisiblePlayerFast(eye);
        check(raw == identity);
        try (var inner = WORLD.GetNeighborUsers(eye, 0)) {
            rejected(() -> WORLD.releaseVisiblePlayerFast(raw));
            check(raw.equals(visible));
            ordered(inner, same);
            deep(eye, 12);
            ordered(inner, same);
        } finally { WORLD.releaseVisiblePlayerFast(raw); }
        check(raw.isEmpty());
        rejected(() -> WORLD.releaseVisiblePlayerFast(raw));
        int saved = Config.PC_RECOGNIZE_RANGE;
        try {
            for (int radius : new int[]{-1, 0, 4, 50}) {
                Config.PC_RECOGNIZE_RANGE = radius;
                try (var recognized = WORLD.GetRecognizeUsers(eye)) {
                    ordered(recognized, WORLD.getRecognizePlayer(eye));
                }
            }
        } finally { Config.PC_RECOGNIZE_RANGE = saved; }
        System.out.println("PASS raw/typed LIFO, depth growth, recognition, wrong order and double release");
    }

    private static void deep(User eye, int depth) {
        if (depth == 0) return;
        int radius = (depth & 1) == 0 ? 0 : -1;
        try (var view = WORLD.GetNeighborUsers(eye, radius)) {
            var expected = WORLD.getVisiblePlayer(eye, radius);
            ordered(view, expected);
            deep(eye, depth-1);
            ordered(view, expected);
        }
    }

    private static void failures(User eye) {
        var identity = releasedList(eye);
        for (CWorldObject bad : new CWorldObject[]{BAD, BAD_ERROR}) {
            Throwable cause = bad == BAD ? BROKEN : FATAL;
            fails(cause, () -> WORLD.GetNeighborUsers(bad, -1));
            check(identity == releasedList(eye));
            fails(cause, () -> WORLD.borrowVisiblePlayerFast(bad));
            check(identity == releasedList(eye));
            fails(cause, () -> {
                try (var view = WORLD.GetNeighborUsers(eye, -1)) {
                    view.Collect(bad, -1);
                }
            });
            check(identity == releasedList(eye));
            try (var outer = WORLD.GetNeighborUsers(eye, -1)) {
                fails(cause, () -> WORLD.GetNeighborUsers(bad, -1));
                ordered(outer, WORLD.getVisiblePlayer(eye));
            }
        }
        System.out.println("PASS initial query and refill failures, RuntimeException and Error identity, recovery");
    }

    private static void otherThread(User eye) throws Exception {
        var raw = WORLD.borrowVisiblePlayerFast(eye);
        var expected = WORLD.getVisiblePlayer(eye);
        try (var outer = WORLD.GetNeighborUsers(eye, -1)) {
            var task = new FutureTask<Void>(() -> {
                rejected(outer::close);
                rejected(() -> outer.Collect(null, -1));
                rejected(() -> WORLD.releaseVisiblePlayerFast(raw));
                var local = WORLD.borrowVisiblePlayerFast(eye);
                try {
                    check(local != raw);
                    rejected(() -> WORLD.releaseVisiblePlayerFast(raw));
                    try (var view = WORLD.GetNeighborUsers(eye, 0)) {
                        rejected(outer::close);
                        rejected(() -> outer.Collect(null, -1));
                        ordered(view, WORLD.getVisiblePlayer(eye, 0));
                    }
                    check(local.equals(expected));
                } finally { WORLD.releaseVisiblePlayerFast(local); }
                check(local == releasedList(eye));
                return null;
            });
            Thread worker = new Thread(task, "qa-neighbor-owner");
            worker.setDaemon(true);
            worker.start();
            task.get(10, TimeUnit.SECONDS);
            ordered(outer, expected);
            check(raw.equals(expected));
        } finally { WORLD.releaseVisiblePlayerFast(raw); }
        check(raw == releasedList(eye));
        System.out.println("PASS foreign-thread close/refill/release rejected on empty and populated stacks");
    }

    private static void large() {
        User eye = add(0);
        User isolated = add(28);
        for (int count : new int[]{512, 513, 1024, 1025, 2050}) {
            while (crowd.size() < count + 2) add(0);
            var previous = releasedList(isolated);
            try (var list = WORLD.GetNeighborUsers(eye, -1)) {
                check(list.size() == count);
                list.Collect(isolated, 0);
                check(list.size() == 0);
            }
            check((previous == releasedList(isolated)) == (count <= 512));
            previous = releasedList(isolated);
            var movement = WORLD.borrowMoveBroadcastPlayers(eye);
            check(movement == previous && movement.size() == count);
            WORLD.releaseVisiblePlayerFast(movement);
            check(movement.isEmpty() && (movement == releasedList(isolated)) == (count <= 1024));
            previous = releasedList(isolated);
            fails(BROKEN, () -> {
                try (var list = WORLD.GetNeighborUsers()) {
                    list.Collect(eye, -1);
                    list.Collect(BAD, 0);
                }
            });
            check((previous == releasedList(isolated)) == (count <= 512));
        }
        System.out.println("PASS 512/513/1024/1025/2050 peak or failed refill, movement and normal retention");
    }

    public static void main(String[] args) throws Exception {
        try {
            User eye = add(0);
            add(0); add(4); add(-2); add(27);
            mixed(eye);
            failures(eye);
            otherThread(eye);
        } finally { clear(); }
        try { large(); } finally { clear(); }
    }
}
