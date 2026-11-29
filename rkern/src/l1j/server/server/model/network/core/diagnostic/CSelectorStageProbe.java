package l1j.server.server.model.network.core.diagnostic;

import java.io.PrintStream;
import java.util.SplittableRandom;
import java.util.concurrent.ConcurrentLinkedQueue;

/** Sampled timings for a single benchmark measurement window. */
public final class CSelectorStageProbe {
    public enum Stage { READ_READY_WAIT, PACKET_HANDLER, WRITE_ARMED_WAIT }

    public static final boolean ENABLED = Boolean.getBoolean("rkern.bench.selectorStages");
    public static final boolean COUNT_WRITES = Boolean.getBoolean("rkern.bench.selectorWriteCalls");
    private static final boolean OWNER_READ_TIMINGS = Boolean.getBoolean("rkern.bench.selectorOwnerReadTimings");
    private static final int SAMPLE_RATE = 32;
    private static final int BUCKET_BITS = 5;
    private static final int BUCKETS = (Long.SIZE - BUCKET_BITS) << BUCKET_BITS;
    private static final ConcurrentLinkedQueue<ThreadSamples> THREADS = new ConcurrentLinkedQueue<>();
    private static final ThreadLocal<ThreadSamples> LOCAL = ThreadLocal.withInitial(() -> {
        ThreadSamples samples = new ThreadSamples();
        THREADS.add(samples);
        return samples;
    });
    private static volatile boolean measuring;

    private CSelectorStageProbe() {}

    public static void begin() {
        measuring = true;
    }

    public static void end() {
        measuring = false;
    }

    public static long startSample() {
        return measuring && LOCAL.get().random.nextInt(SAMPLE_RATE) == 0 ? System.nanoTime() : 0L;
    }

    public static boolean finishSample(Stage stage, long started) {
        if (started == 0L || !measuring) return false;
        long nanos = System.nanoTime() - started;
        int shift = Math.max(0, Long.SIZE - 1 - Long.numberOfLeadingZeros(nanos) - BUCKET_BITS);
        int bucket = (shift << BUCKET_BITS) + (int) (nanos >>> shift);
        ThreadSamples samples = LOCAL.get();
        int index = stage.ordinal();
        samples.buckets[index][bucket]++;
        samples.max[index] = Math.max(nanos, samples.max[index]);
        return true;
    }

    public static void recordWrite(boolean gather, long bytes) {
        if (!measuring) return;
        ThreadSamples samples = LOCAL.get();
        samples.writes++;
        if (gather) samples.gathers++;
        if (bytes == 0) samples.zeroWrites++;
        samples.bytes += bytes;
    }

    public static void recordDirectTail() {
        if (measuring) LOCAL.get().directTails++;
    }

    public static void recordReadGroup(int reads, int writes) {
        if (!measuring) return;
        ThreadSamples samples = LOCAL.get();
        samples.readGroups++;
        samples.groupedReads += reads;
        samples.deferredWrites += writes;
    }

    /** Read the owner-local histograms after all CIO owners have stopped. */
    public static void printReport(PrintStream output) {
        for (Stage stage : Stage.values()) {
            long[] merged = new long[BUCKETS];
            long count = 0L;
            long max = 0L;
            for (ThreadSamples sample : THREADS) {
                for (int i = 0; i < BUCKETS; i++) {
                    long n = sample.buckets[stage.ordinal()][i];
                    merged[i] += n;
                    count += n;
                }
                max = Math.max(max, sample.max[stage.ordinal()]);
            }
            output.printf("SELECTOR_STAGE %s %d %d %d %d %d %d%n", stage, count,
                    percentile(merged, count, 500, max), percentile(merged, count, 950, max),
                    percentile(merged, count, 990, max), percentile(merged, count, 999, max), max);
        }
        if (CSelectorReadWaitAudit.ENABLED) CSelectorReadWaitAudit.printReport(output);
        long writes = 0, gathers = 0, zeros = 0, bytes = 0, tails = 0;
        long groups = 0, reads = 0, deferred = 0;
        for (ThreadSamples sample : THREADS) {
            writes += sample.writes;
            gathers += sample.gathers;
            zeros += sample.zeroWrites;
            bytes += sample.bytes;
            tails += sample.directTails;
            groups += sample.readGroups;
            reads += sample.groupedReads;
            deferred += sample.deferredWrites;
        }
        if (COUNT_WRITES) output.printf("SELECTOR_SEND_COUNTS %d %d %d %d %d%n", writes, gathers, zeros, bytes, tails);
        if (ENABLED) output.printf("SELECTOR_READ_GROUPS %d %d %d%n", groups, reads, deferred);
        if (OWNER_READ_TIMINGS) printOwnerReadTimings(output);
    }

    private static void printOwnerReadTimings(PrintStream output) {
        int index = Stage.READ_READY_WAIT.ordinal();
        for (ThreadSamples sample : THREADS) {
            long[] buckets = sample.buckets[index];
            long count = 0L;
            for (long bucket : buckets) count += bucket;
            if (count == 0L) continue;
            long max = sample.max[index];
            output.printf("SELECTOR_OWNER_READ %s %d %d %d %d%n", sample.name, count,
                    percentile(buckets, count, 950, max), percentile(buckets, count, 990, max), max);
        }
    }

    private static long percentile(long[] buckets, long count, int permille, long max) {
        long rank = (count * permille + 999) / 1000;
        for (int bucket = 0; bucket < buckets.length; bucket++) {
            rank -= buckets[bucket];
            if (rank <= 0) {
                int shift = Math.max(0, (bucket >>> BUCKET_BITS) - 1);
                long upper = (((long) bucket - (shift << BUCKET_BITS) + 1) << shift) - 1;
                return Math.min(upper, max);
            }
        }
        throw new IllegalStateException("Invalid histogram count");
    }

    private static final class ThreadSamples {
        final String name = Thread.currentThread().getName();
        final SplittableRandom random = new SplittableRandom();
        final long[][] buckets = new long[Stage.values().length][BUCKETS];
        final long[] max = new long[buckets.length];
        long writes, gathers, zeroWrites, bytes, directTails;
        long readGroups, groupedReads, deferredWrites;
    }
}
