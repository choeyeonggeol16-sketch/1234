import java.time.Duration;

/** CPU time of the server JVM and the driver JVM at a measurement boundary. */
final class BenchmarkCpu {
    private static final ProcessHandle DRIVER = ProcessHandle.current();

    record Sample(long wall, long server, long driver) {}

    private BenchmarkCpu() {}

    static Sample sample(ProcessHandle server) {
        long wall = System.nanoTime();
        return new Sample(wall, cpuNanos(server), cpuNanos(DRIVER));
    }

    static long serverNanos(Sample start, Sample end) {
        return delta(start.server(), end.server());
    }

    static void report(Sample start, Sample end) {
        System.out.printf("CPU %d %d %d%n", end.wall() - start.wall(),
                serverNanos(start, end), delta(start.driver(), end.driver()));
    }

    private static long cpuNanos(ProcessHandle process) {
        return process == null ? -1 : process.info().totalCpuDuration().map(Duration::toNanos).orElse(-1L);
    }

    private static long delta(long start, long end) {
        return start < 0 || end < start ? -1 : end - start;
    }
}
