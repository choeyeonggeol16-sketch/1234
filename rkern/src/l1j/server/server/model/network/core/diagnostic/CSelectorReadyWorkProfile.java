package l1j.server.server.model.network.core.diagnostic;

import java.io.PrintStream;
import java.util.ArrayList;

/** Exclusive owner phases during sampled read-ready waits. */
public final class CSelectorReadyWorkProfile {
    public enum Phase {
        OUTSIDE, READY_OTHER, SOCKET_READ, READ_COMPLETE, DECRYPT, HANDLER,
        ENCRYPT, SOCKET_WRITE, WRITE_COMPLETE
    }

    public static final boolean ENABLED = Boolean.getBoolean("rkern.bench.selectorReadyWork");
    private static final ThreadLocal<CSelectorReadyWorkProfile> CURRENT = new ThreadLocal<>();
    private static final int PHASES = Phase.values().length;
    private static final int LONG_WAIT_LIMIT = 256;

    private record LongWait(long elapsed, long finishedMs) {}

    private final long[] completed = new long[PHASES];
    private final long[][] bands;
    private final long[] counts;
    private final ArrayList<LongWait> longWaits = new ArrayList<>();
    private Phase phase = Phase.OUTSIDE;
    private long changed;
    private int pending;

    CSelectorReadyWorkProfile(int bandCount) {
        bands = new long[bandCount][PHASES];
        counts = new long[bandCount];
    }

    public static Phase enter(Phase next) {
        var profile = CURRENT.get();
        if (profile == null || profile.phase == Phase.OUTSIDE && next != Phase.READY_OTHER) return null;
        Phase previous = profile.phase;
        profile.switchTo(next);
        return previous;
    }

    public static void exit(Phase previous) {
        var profile = CURRENT.get();
        if (profile != null) profile.switchTo(previous);
    }

    private void switchTo(Phase next) {
        long now = System.nanoTime();
        completed[phase.ordinal()] += now - changed;
        changed = now;
        phase = next;
    }

    long[] start(long now) {
        if (pending++ == 0) {
            phase = Phase.OUTSIDE;
            changed = now;
            CURRENT.set(this);
        }
        long[] snapshot = completed.clone();
        snapshot[phase.ordinal()] += now - changed;
        return snapshot;
    }

    void finish(long[] snapshot, long now, long wall, int band) {
        long[] result = bands[band];
        for (int i = 0; i < PHASES; i++) result[i] += completed[i] - snapshot[i];
        result[phase.ordinal()] += now - changed;
        counts[band]++;
        if (wall >= 5_000_000 && longWaits.size() < LONG_WAIT_LIMIT)
            longWaits.add(new LongWait(wall, System.currentTimeMillis()));
        cancel();
    }

    void cancel() {
        if (--pending == 0) CURRENT.remove();
    }

    void printReport(PrintStream output, int owner, long[] lowers) {
        for (int band = 0; band < bands.length; band++) {
            output.printf("SELECTOR_READY_WORK %d %d %d", owner, lowers[band], counts[band]);
            for (long nanos : bands[band]) output.print(" " + nanos);
            output.println();
        }
        for (LongWait wait : longWaits)
            output.printf("SELECTOR_LONG_WAIT %d %d %d%n", owner, wait.elapsed(), wait.finishedMs());
    }
}
