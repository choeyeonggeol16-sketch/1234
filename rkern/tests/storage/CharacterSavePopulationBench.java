import java.lang.management.ManagementFactory;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.atomic.LongAdder;
import com.sun.management.ThreadMXBean;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.storage.CacheD;

/** Run against a disposable MariaDB server. Arguments: JDBC server URL, DDL schema, population. */
public final class CharacterSavePopulationBench {
    private static final String[] TABLES = {"characters","character_items", "character_warehouse", "clan_warehouse",
        "character_elf_warehouse", "character_special_warehouse", "character_supplementary_service",
        "character_quests","character_level_gifts"};
    private static final ThreadMXBean CPU = (ThreadMXBean) ManagementFactory.getThreadMXBean();
    private static final LongAdder SQL = new LongAdder();
    private static long[] workers;
    public static void main(String[] args) throws Exception {
        String jdbc = args[0];
        String reference = args[1];
        if (!reference.matches("[A-Za-z0-9_]+")) throw new IllegalArgumentException("Invalid DDL schema");
        int count = Integer.parseInt(args[2]);
        if (count <= 0 || count > 5000) throw new IllegalArgumentException("Expected 1 to 5000 characters");
        Config.CACHE_MAP_FILES = true;
        Config.TIME_ZONE = "UTC";
        String password = System.getenv().getOrDefault("RKERN_STORAGE_TEST_PASSWORD", "");
        String schema = "rkern_autosave_" + UUID.randomUUID().toString().replace("-", "");
        try (var admin = DriverManager.getConnection(jdbc, "root", password); var ddl = admin.createStatement()) {
            ddl.execute("CREATE DATABASE " + schema);
            try {
                for (String table : TABLES) ddl.execute("CREATE TABLE " + schema + "." + table + " LIKE " + reference + "." + table);
                admin.setCatalog(schema);
                try (var add = admin.prepareStatement("INSERT INTO characters(account_name,objid,char_name,Clanname,notes,ReturnStat,level,HighLevel,Exp,Type,Class)"
                                       + " VALUES (?, ?, ?, '', '', 0, 20, 20, 0, 0, 0)")) {
                    for (int i = 0; i < count; i++) {
                        add.setString(1, "acct" + i);
                        add.setInt(2, 10_000 + i);
                        add.setString(3, "Actor" + i);
                        add.addBatch();
                    }
                    add.executeBatch();
                }
                var config = new HikariConfig();
                config.setJdbcUrl(jdbc);
                config.setUsername("root");
                config.setPassword(password);
                config.setCatalog(schema);
                config.setMaximumPoolSize(10);
                try (var pool = new HikariDataSource(config) {
                    @Override public Connection getConnection() throws SQLException {
                        var actual = super.getConnection();
                        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                                new Class<?>[]{Connection.class}, (proxy, method, arguments) -> {
                                    var value = invoke(actual, method, arguments);
                                    if (!method.getName().equals("prepareStatement") || !(arguments[0] instanceof String sql)
                                            || !sql.startsWith("UPDATE characters SET level=")) return value;
                                    return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                                            (ps, statement, params) -> {
                                                var response = invoke(value, statement, params);
                                                if (statement.getName().equals("executeUpdate")) SQL.increment();
                                                return response;
                                            });
                                });
                    }
                }) {
                    var factory = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
                    factory.setAccessible(true);
                    factory.set(null, pool);
                    var cache = CacheD.getInstance();
                    check(cache.flushAll(5000), "schema");
                    workers = Thread.getAllStackTraces().keySet().stream()
                            .filter(thread -> thread.getName().startsWith("CacheD-Worker-"))
                            .mapToLong(Thread::threadId).toArray();
                    L1PcInstance[] pcs = new L1PcInstance[count];
                    for (int i = 0; i < count; i++) {
                        var pc = new L1PcInstance();
                        pc.setId(10_000 + i);
                        pc.setAccountName("acct" + i);
                        pc.setName("Actor" + i);
                        pc.setClanname("");
                        pc.setClanMemberNotes("");
                        pc.setLevel(20);
                        pc.setHighLevel(20);
                        pc.setCacheDSessionEpoch(cache.registerLoadedCharacterSession(pc.getAccountName(), pc.getName(), pc.getId()));
                        pcs[i] = pc;
                    }
                    run(cache, pcs, "warm", true);
                    for (int i = 0; i < 3; i++) {
                        run(cache, pcs, "unchanged" + i, false);
                        run(cache, pcs, "changed" + i, true);
                    }
                    check(cache.shutdown(5000), "shutdown");
                }
            } finally {
                ddl.execute("DROP DATABASE " + schema);
            }
        }
    }
    private static long dbCpu() {
        return Arrays.stream(workers).map(CPU::getThreadCpuTime).sum();
    }
    private static void run(CacheD cache, L1PcInstance[] pcs, String label, boolean mutate) {
        long[] timings = new long[pcs.length];
        long count = SQL.sum();
        int peak = 0;
        long workerStart = dbCpu();
        long cpuStart = CPU.getCurrentThreadCpuTime();
        long allocated = CPU.getCurrentThreadAllocatedBytes();
        for (int i = 0; i < pcs.length; i++) {
            if (mutate) pcs[i].setTitle(label);
            long before = System.nanoTime();
            check(pcs[i].saveIfReady(), "admission");
            timings[i] = System.nanoTime() - before;
            if ((i & 31) == 0) peak = Math.max(peak, cache.pendingCharacters());
        }
        long bytes = CPU.getCurrentThreadAllocatedBytes() - allocated;
        long callerCpu = CPU.getCurrentThreadCpuTime() - cpuStart;
        long flush = System.nanoTime();
        check(cache.flushAll(45_000), "cache flush");
        long drain = System.nanoTime() - flush;
        long writes = SQL.sum() - count;
        check(writes == (mutate ? pcs.length : 0), label + " expected SQL, got " + writes);
        Arrays.sort(timings);
        System.out.printf(Locale.ROOT, "%d %s writes=%d bytes/save=%.1f CPU-ms=%.2f workers-ms=%.2f p95-us=%.2f p99-us=%.2f peak=%d flush-ms=%.2f%n",
                pcs.length, label, writes, (double) bytes / pcs.length, callerCpu / 1e6, (dbCpu() - workerStart) / 1e6,
                timings[pcs.length * 95 / 100] / 1e3, timings[pcs.length * 99 / 100] / 1e3, peak, drain / 1e6);
    }
    private static Object invoke(Object target, java.lang.reflect.Method method, Object[] args) throws Throwable {
        try { return method.invoke(target, args); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static void check(boolean value, String reason) {
        if (!value) throw new AssertionError(reason);
    }
}
