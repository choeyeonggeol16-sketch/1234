import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.Arrays;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;

/** Identical isolated H2 workload against pre-diagnostics, disabled and enabled JVMs. */
public final class QueryLoad {
    private static final int CALLS = 1024;
    private static volatile long sink;
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    private static Object profile(String method) throws Exception {
        return Class.forName("l1j.server.diagnostics.CProfile").getMethod(method).invoke(null);
    }

    private static int batch() throws Exception {
        int wrappers = 0;
        long sum = 0;
        for (int i = 0; i < CALLS; i++) {
            try (var c = DatabaseFactory.getConnectionInstance();
                 var ps = c.prepareStatement("SELECT CAST(? AS INTEGER) + 1")) {
                if (Proxy.isProxyClass(c.getClass())) wrappers++;
                ps.setInt(1, i);
                try (var rs = ps.executeQuery()) {
                    check(rs.next());
                    sum += rs.getInt(1);
                }
            }
        }
        check(sum == CALLS * (CALLS + 1L) / 2);
        sink = sum;
        return wrappers;
    }

    private static void measure(boolean on) throws Exception {
        var meter = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        if (!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        long[] cpu = new long[7], bytes = new long[7];
        int warm = 0, timed = 0;
        if (on) check(Boolean.TRUE.equals(profile("StartProfile")));
        for (int pass = -5; pass < 7; pass++) {
            long allocated = meter.getCurrentThreadAllocatedBytes();
            long start = meter.getCurrentThreadCpuTime();
            int samples = batch();
            long elapsed = meter.getCurrentThreadCpuTime() - start;
            allocated = meter.getCurrentThreadAllocatedBytes() - allocated;
            if (pass < 0) {
                warm += samples;
            } else {
                cpu[pass] = elapsed;
                bytes[pass] = allocated;
                timed += samples;
            }
        }
        if (on) {
            check(Boolean.TRUE.equals(profile("IsActive")));
            profile("StopProfile");
            check(warm > 0 && timed > 0 && timed < CALLS * 7);
        } else {
            check(warm == 0 && timed == 0);
        }
        Arrays.sort(cpu);
        Arrays.sort(bytes);
        System.out.println("OBSERVATION H2 profile=" + (on ? "on" : "off")
                + " callsPerPass=" + CALLS + " measuredPasses=7 measuredWrappers=" + timed
                + " cpuNsPerCall=" + cpu[3] / CALLS + " bytesPerCall=" + bytes[3] / CALLS);
    }

    public static void main(String[] args) throws Exception {
        check(args.length == 1 && ("on".equals(args[0]) || "off".equals(args[0])));
        check(!Boolean.getBoolean("l1j.jdbc.trace"));
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:h2:mem:rkern_qs_load");
        config.setMinimumIdle(0);
        config.setMaximumPoolSize(1);
        Field pool = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        pool.setAccessible(true);
        check(pool.get(null) == null);
        try (HikariDataSource ds = new HikariDataSource(config)) {
            pool.set(null, ds);
            measure("on".equals(args[0]));
            check(ds.getHikariPoolMXBean().getActiveConnections() == 0);
        } finally {
            pool.set(null, null);
        }
        System.out.println("PASS H2 checkout, prepare, bind, execute, read, release, 12288 calls");
    }
}
