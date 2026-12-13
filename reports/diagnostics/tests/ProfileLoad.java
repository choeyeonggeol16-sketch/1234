package l1j.server.diagnostics;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import java.util.SplittableRandom;

/**
 * Synthetic cost of the same 32-candidate tile filter with no hooks, inactive hooks
 * and an active warmed capture. No server/network/DB. Time excludes session
 * setup and formatting. Each active block gets a fresh sample budget.
 */
public final class ProfileLoad {
    private static final com.sun.management.ThreadMXBean METER =
            ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
    private static final int ITERATIONS = 65536, TRIALS = 12;
    private static final int[][] ORDER = {{0,1,2},{1,2,0},{2,0,1},{2,1,0},{1,0,2},{0,2,1}};
    private static final String[] MODE = {"unhooked", "disabled", "enabled"};
    private static final int[] TILES = new int[4096];
    private static volatile long sink;

    private static int visible(int index) {
        int start = index * 73 & (TILES.length - 1);
        int x = TILES[start] >>> 16, y = TILES[start] & 65535;
        int count = 0;
        for (int j = 1; j <= 32; j++) {
            int tile = TILES[(start + j) & (TILES.length - 1)];
            int dx = Math.abs((tile >>> 16) - x), dy = Math.abs((tile & 65535) - y);
            if (dx <= 18 && dy <= 18 && dx + dy <= 24) count++;
        }
        return count;
    }

    private static long work(boolean instrument, int seed) {
        long hits = 0;
        for (int i = seed; i < seed + ITERATIONS; i++) {
            long stamp = instrument ? CProfile.Begin(CProfile.AI) : 0;
            try {
                hits += visible(i);
            } finally {
                if (stamp != 0) CProfile.End(CProfile.AI, 40_000 + (i & 127), stamp, i & 15);
            }
        }
        return hits;
    }

    private static double median(double[] data) {
        double[] copy = data.clone();
        Arrays.sort(copy);
        return (copy[TRIALS / 2 - 1] + copy[TRIALS / 2]) * .5;
    }

    public static void main(String[] args) {
        if (!METER.isThreadCpuTimeEnabled()) METER.setThreadCpuTimeEnabled(true);
        if (!METER.isThreadAllocatedMemoryEnabled()) METER.setThreadAllocatedMemoryEnabled(true);
        SplittableRandom random = new SplittableRandom(4398081);
        for (int i = 0; i < TILES.length; i++) {
            TILES[i] = ((32768 + random.nextInt(48)) << 16) | (32768 + random.nextInt(48));
        }
        double[][] cpu = new double[3][TRIALS];
        long[][] allocations = new long[3][TRIALS];
        int minSamples = Integer.MAX_VALUE, maxSamples = 0;
        for (int trial = -6; trial < TRIALS; trial++) {
            long expected = -1;
            for (int mode : ORDER[Math.floorMod(trial, ORDER.length)]) {
                if (mode == 2 && !CProfile.StartProfile()) throw new AssertionError("overlap");
                if (CProfile.IsActive() != (mode == 2)) throw new AssertionError("mode");
                long bytes = METER.getCurrentThreadAllocatedBytes();
                long start = METER.getCurrentThreadCpuTime();
                long result = work(mode != 0, trial * 17);
                long spent = METER.getCurrentThreadCpuTime() - start;
                bytes = METER.getCurrentThreadAllocatedBytes() - bytes;
                sink = result;
                if (result <= 0 || (expected != -1 && expected != result)) throw new AssertionError("filter mismatch");
                expected = result;
                if (mode == 2) {
                    String report = CProfile.StopProfile();
                    String line = report.lines().filter(s -> s.startsWith("NPC AI ")).findFirst().orElseThrow();
                    if (!line.contains("호출 " + ITERATIONS + "건")) throw new AssertionError(line);
                    int n = Integer.parseInt(line.split("완료 표본 ")[1].split(" ")[0]);
                    if (n <= 0 || n >= 2048) throw new AssertionError("inactive or exhausted sample budget");
                    if (trial >= 0) {
                        minSamples = Math.min(minSamples, n);
                        maxSamples = Math.max(maxSamples, n);
                    }
                }
                if (trial >= 0) {
                    cpu[mode][trial] = (double)spent / ITERATIONS;
                    allocations[mode][trial] = bytes;
                }
            }
        }
        CProfile.ResetProfile();
        for (int mode = 0; mode < MODE.length; mode++) {
            double[] pairedDelta = new double[TRIALS];
            for (int t = 0; t < TRIALS; t++) pairedDelta[t] = cpu[mode][t] - cpu[0][t];
            System.out.printf(Locale.ROOT, "OBSERVATION mode=%s cpuNsPerOperation=%s medianNs=%.2f pairedDeltaNs=%.2f allocatedBytesPerBlock=%s%n",
                    MODE[mode], Arrays.toString(cpu[mode]), median(cpu[mode]), median(pairedDelta),
                    Arrays.toString(allocations[mode]));
        }
        System.out.printf("OBSERVATION samplesPerBlock=%d..%d%n", minSamples, maxSamples);
        System.out.println("PASS identical 32-candidate filter, 6 warmups and 12 order-balanced blocks per mode, 65536 calls per block");
    }
}
