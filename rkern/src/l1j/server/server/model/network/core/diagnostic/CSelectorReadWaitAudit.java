package l1j.server.server.model.network.core.diagnostic;

import java.io.PrintStream;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Per-owner attribution of sampled Selector read waits. Used only by the benchmark. */
public final class CSelectorReadWaitAudit {
    public enum Phase { OTHER, POLL, CONTROL, READY }

    public static final boolean ENABLED = Boolean.getBoolean("rkern.bench.selectorWaitAudit");
    private static final ThreadMXBean CPU = ManagementFactory.getThreadMXBean();
    private static final ConcurrentLinkedQueue<CSelectorReadWaitAudit> OWNERS = new ConcurrentLinkedQueue<>();
    private static final long[] LOWER_NS = {0L, 25_000L, 250_000L, 5_000_000L};

    public record Stamp(long started, long poll, long control, long ready, long cpu, long[] detail) {}

    private static final class Waits {
        long count, wall, poll, control, ready, max;
        long cpuKnown, cpuWall, cpuTime;
    }

    private final int index;
    private final long[] accumulated = new long[Phase.values().length];
    private final Waits[] waits = new Waits[LOWER_NS.length];
    private final CSelectorReadyWorkProfile work = CSelectorReadyWorkProfile.ENABLED
            ? new CSelectorReadyWorkProfile(LOWER_NS.length) : null;
    private Phase phase = Phase.OTHER;
    private long changed = System.nanoTime();

    public CSelectorReadWaitAudit(int index) {
        this.index = index;
        for (int i = 0; i < waits.length; i++) waits[i] = new Waits();
        OWNERS.add(this);
    }

    public void switchTo(Phase next) {
        long now = System.nanoTime();
        accumulated[phase.ordinal()] += now - changed;
        phase = next;
        changed = now;
    }

    private long elapsedIn(Phase target, long at) {
        return accumulated[target.ordinal()] + (target == phase ? at - changed : 0L);
    }

    public Stamp start(long now) {
        return new Stamp(now, elapsedIn(Phase.POLL, now), elapsedIn(Phase.CONTROL, now),
                elapsedIn(Phase.READY, now), currentCpu(), work == null ? null : work.start(now));
    }

    public void finish(Stamp stamp) {
        long now = System.nanoTime();
        long wall = now - stamp.started();
        int bin = LOWER_NS.length - 1;
        while (wall < LOWER_NS[bin]) bin--;
        Waits result = waits[bin];
        result.count++;
        result.wall += wall;
        result.poll += elapsedIn(Phase.POLL, now) - stamp.poll();
        result.control += elapsedIn(Phase.CONTROL, now) - stamp.control();
        result.ready += elapsedIn(Phase.READY, now) - stamp.ready();
        result.max = Math.max(wall, result.max);
        if (work != null) work.finish(stamp.detail(), now, wall, bin);
        long cpu = currentCpu();
        if (stamp.cpu() >= 0L && cpu >= stamp.cpu()) {
            result.cpuKnown++;
            result.cpuWall += wall;
            result.cpuTime += cpu - stamp.cpu();
        }
    }

    public void cancel() {
        if (work != null) work.cancel();
    }

    private static long currentCpu() {
        return CPU.isCurrentThreadCpuTimeSupported() && CPU.isThreadCpuTimeEnabled()
                ? CPU.getCurrentThreadCpuTime() : -1L;
    }

    static void printReport(PrintStream output) {
        for (CSelectorReadWaitAudit owner : OWNERS) {
            for (int i = 0; i < LOWER_NS.length; i++) {
                Waits a = owner.waits[i];
                long other = a.wall - a.poll - a.control - a.ready;
                output.printf("SELECTOR_READ_WAIT %d %d %d %d %d %d %d %d %d %d %d %d%n",
                        owner.index, LOWER_NS[i], a.count, a.wall, a.poll, a.control, a.ready, other,
                        a.cpuKnown, a.cpuWall, a.cpuTime, a.max);
            }
            if (owner.work != null) owner.work.printReport(output, owner.index, LOWER_NS);
        }
    }
}
