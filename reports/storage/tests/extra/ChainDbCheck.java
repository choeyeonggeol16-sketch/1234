import java.lang.reflect.Method;
import java.sql.SQLException;
import java.util.Random;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CPendingState;

/** Compare reverse lookup against one chronological forward pass over owner IDs.
 * No tasks run. Only an owner's first queued operation determines its current status. */
public final class ChainDbCheck {
    static final Runnable NO_SQL = () -> { throw new AssertionError("Unexpected execution"); };
    static final int FIRST = 101;
    static final int OWNERS = 16;
    static int missed, falsePositives, queries;

    static void checkQueue(int[][] jobs, int owners) throws Exception {
        CacheD cache = OwnerDbCheck.isolated();
        Object ready = OwnerDbCheck.field("ready").get(cache);
        boolean[] touched = new boolean[owners];
        boolean[] headBlocked = new boolean[owners];
        boolean[] blocked = new boolean[owners];
        blocked[0] = touched[0] = headBlocked[0] = true;
        synchronized (OwnerDbCheck.field("lock").get(cache)) {
            cache.submitDbJobOrdered(FIRST, NO_SQL);
            Object bad = OwnerDbCheck.tail(ready, FIRST);
            OwnerDbCheck.check((boolean)OwnerDbCheck.invoke(ready, "remove", CPendingState.class, bad), "claim");
            for (int[] pair : jobs) {
                int a = pair[0], b = pair[1];
                if (a == b) cache.submitDbJobOrdered(FIRST + a, NO_SQL);
                else cache.submitDbJobOrdered(FIRST + a, FIRST + b, NO_SQL);
                boolean stopped = blocked[a] || blocked[b];
                if (!touched[a]) headBlocked[a] = stopped;
                if (!touched[b]) headBlocked[b] = stopped;
                touched[a] = touched[b] = true;
                blocked[a] = blocked[b] = stopped;
            }
            Method fail = CacheD.class.getDeclaredMethod("quarantineDbJob", OwnerDbCheck.job, SQLException.class);
            fail.setAccessible(true);
            fail.invoke(cache, bad, new SQLException("test"));
            for (int i=0; i<owners; i++) {
                boolean reported = cache.isOwnerPersistenceBlocked(FIRST + i);
                queries++;
                if (headBlocked[i] && !reported) missed++;
                if (!headBlocked[i] && reported) falsePositives++;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        Random random = new Random(12689L);
        for (int trial = 0; trial < 512; trial++) {
            int[][] jobs = new int[64][2];
            for (int[] job : jobs) {
                job[0] = random.nextInt(OWNERS);
                job[1] = random.nextInt(OWNERS);
            }
            checkQueue(jobs, OWNERS);
        }
        System.out.printf("OBSERVATION queues=512 queries=%d missed=%d falsePositives=%d%n", queries, missed, falsePositives);
        boolean fixed = Boolean.getBoolean("rkern.dbwork");
        OwnerDbCheck.check(queries == 8192 && falsePositives == 0 && (fixed ? missed == 0 : missed > 0),
                "chronological comparison");
        int oldMiss = missed;
        int[][] longQueue = new int[2043][2];
        for (int[] pair : longQueue) pair[0] = pair[1] = 1;
        longQueue[1][1] = 0;
        longQueue[2042][1] = 2;
        checkQueue(longQueue, 4);
        System.out.printf("OBSERVATION jobsIncludingFailed=2044 missed=%d falsePositives=%d%n", missed-oldMiss, falsePositives);
        OwnerDbCheck.check(missed-oldMiss == (fixed ? 0 : 1) && falsePositives == 0, "long shared queue");
        System.out.println("PASS forward simulation of 512 queues and a 2044-job backlog");
    }
}
