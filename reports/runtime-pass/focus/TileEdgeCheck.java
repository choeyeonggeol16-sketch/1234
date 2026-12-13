import java.lang.management.ManagementFactory;
import java.util.Random;
import com.sun.management.ThreadMXBean;
import l1j.server.server.model.map.CTileMap;

public final class TileEdgeCheck {
    static final int[] DX = {0,1,1,1,0,-1,-1,-1};
    static final int[] DY = {-1,-1,0,1,1,1,0,-1};
    static final int X = 32760, Y = 32780;
    static long digest, cases, accepted, blocked, probes, trace;
    static volatile int sink;
    static final ThreadMXBean ALLOC = (ThreadMXBean) ManagementFactory.getThreadMXBean();

    static void check(boolean ok, String msg) {
        if (!ok) throw new AssertionError(msg);
    }

    static CTileMap map(byte[][] raw) {
        return new CTileMap(116, raw, X, Y, false,true,true,true,true,true,true,true,true,true,true,false);
    }

    static final class Trace extends CTileMap {
        Trace(int id, byte[][] raw, int x, int y) {
            super(id, raw, x, y, false,true,true,true,true,true,true,true,true,true,true,false);
        }
        @Override public int accessTile(int x, int y) {
            int v = super.accessTile(x, y);
            trace = Long.rotateLeft(trace ^ ((long)x << 32) ^ (y & 0xffffffffL), 13) * 31 + v;
            ++probes;
            return v;
        }
    }

    static boolean edge(CTileMap m, int x, int y, int dx, int dy) {
        if (dx != 0) return (m.accessTile(x + Math.min(0, dx), y) & 1) != 0;
        return (m.accessTile(x, y + Math.max(0, dy)) & 2) != 0;
    }

    static boolean oracle(CTileMap m, int x, int y, int dx, int dy) {
        if (dx == 0 || dy == 0) return edge(m, x, y, dx, dy);
        return (edge(m, x, y, dx, 0) && edge(m, x+dx, y, 0, dy))
                || (edge(m, x, y, 0, dy) && edge(m, x, y+dy, dx, 0));
    }

    static void test(CTileMap m, int x, int y, int h) {
        boolean user = m.isUserPassable(x, y, h);
        boolean general = m.isPassable(x, y, h);
        ++cases;
        digest = (digest * 1099511628211L) ^ ((user ? 1L : 0L) | (general ? 2L : 0L));
        if ((h & ~7) != 0) {
            check(!user && !general, "invalid heading");
            return;
        }
        if (user) ++accepted;
        if (user && !general) ++blocked;
        boolean passable = oracle(m, x, y, DX[h], DY[h]);
        boolean obstacle = (m.accessTile(x + DX[h], y + DY[h]) & 128) != 0;
        check(passable == user, "user edge disagrees");
        check((passable && !obstacle) == general, "destination obstacle disagrees");
    }

    static void exhaustive() {
        // Every combination of the two terrain bits in a 3x3 neighbourhood, one per 4x4 block.
        byte[][] cells = new byte[2048][2048];
        for (int p = 0; p < (1<<18); ++p) {
            int x = (p & 511) * 4, y = (p >>> 9) * 4;
            for (int i = 0; i < 9; ++i) cells[x+i/3][y+i%3] = (byte)((p >>> (2*i)) & 3);
        }
        CTileMap m = map(cells);
        for (int p = 0; p < (1<<18); ++p) {
            int x = X + (p & 511)*4 + 1, y = Y + (p >>> 9)*4 + 1;
            for (int h = 0; h < 8; ++h) test(m, x, y, h);
        }
        check(accepted == 983040 && blocked == 0, "unexpected open edge total");
    }

    static void sweep(CTileMap m) {
        for (int x = m.getX()-1; x <= m.getX()+m.getWidth(); ++x) {
            for (int y = m.getY()-1; y <= m.getY()+m.getHeight(); ++y) {
                for (int h = -2; h < 10; ++h) test(m, x, y, h);
                test(m, x, y, Integer.MAX_VALUE);
                test(m, x, y, Integer.MIN_VALUE);
            }
        }
    }

    static void changes(CTileMap m) {
        sweep(m);
        for (boolean value : new boolean[]{false, true}) {
            for (int i = 0; i < m.getWidth(); ++i) for (int j = 0; j < m.getHeight(); ++j) {
                if ((i+j)%3 == 0) m.setPassable(m.getX()+i, m.getY()+j, value);
                if ((i+j)%7 == 0) m.AdjustClosedDoor(m.getX()+i, m.getY()+j, value ? -1 : 1);
            }
            sweep(m);
        }
    }

    static long loop(CTileMap m, boolean user) {
        long thread = Thread.currentThread().threadId();
        long initial = ALLOC.getThreadAllocatedBytes(thread);
        int hits = 0;
        for (int i = 0; i < 1_000_000; ++i) {
            int x = X+((i >>> 3)&31), y = Y+((i >>> 8)&31), h = i&7;
            if (user ? m.isUserPassable(x,y,h) : m.isPassable(x,y,h)) ++hits;
        }
        sink = hits;
        return ALLOC.getThreadAllocatedBytes(thread) - initial;
    }

    public static void main(String[] args) {
        exhaustive();
        byte[][] r = new byte[37][35];
        Random rng = new Random(0x01efca6637aL);
        for (byte[] col : r) rng.nextBytes(col);
        CTileMap plain = map(r);
        changes(plain);
        changes(new Trace(116, r, -17, -15));
        changes(new Trace(4, r, 33937, 32178));
        check(blocked > 0 && probes > 0, "missing obstacle/subclass coverage");
        System.out.printf("RESULT patterns=262144 cases=%d accepted=%d userOnly=%d digest=%016x probes=%d trace=%016x%n",
                cases, accepted, blocked, digest, probes, trace);
        ALLOC.setThreadAllocatedMemoryEnabled(true);
        for (boolean user : new boolean[]{true, false}) {
            for (int i = 0; i < 3; ++i) loop(plain, user);
            long bytes = loop(plain, user);
            System.out.printf("ALLOC %s calls=1000000 bytes=%d hits=%d%n", user ? "isUserPassable" : "isPassable", bytes, sink);
            check(bytes <= 128, "unexpected allocation");
        }
        System.out.println("PASS");
    }
}
