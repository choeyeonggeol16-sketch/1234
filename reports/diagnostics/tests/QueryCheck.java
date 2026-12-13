import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.Map;
import java.util.logging.Level;
import java.util.logging.Logger;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.diagnostics.CProfile;
import l1j.server.diagnostics.CQueryStat;

/** Isolated JVM. The only JDBC target is an in-memory H2 database. */
public final class QueryCheck {
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    public static int pause(int ms) throws InterruptedException {
        Thread.sleep(ms);
        return ms;
    }

    private static void noSQL(Object proxy) throws Exception {
        Object handler = Proxy.getInvocationHandler(proxy);
        for (Field f : handler.getClass().getDeclaredFields()) {
            if (f.getType() == String.class) {
                f.setAccessible(true);
                check(f.get(handler) == null);
            }
        }
    }

    private static void sample() throws Exception {
        check(CProfile.StartProfile());
        try (Connection c = DatabaseFactory.getInstance().getConnection(2000);
             var stmt = c.createStatement();
             var insert = c.prepareStatement("INSERT INTO qs_test VALUES (?, ?)");
             var slow = c.prepareCall("CALL QS_WAIT(?)")) {
            check(Proxy.isProxyClass(c.getClass()) && c.equals(c));
            check(c.isWrapperFor(org.h2.jdbc.JdbcConnection.class));
            check(c.unwrap(org.h2.jdbc.JdbcConnection.class) != null);
            check(insert.getConnection() == c && stmt.getConnection() == c && slow.getConnection() == c);
            check(insert.unwrap(org.h2.jdbc.JdbcPreparedStatement.class) != null);
            c.setAutoCommit(false);
            insert.setInt(1, 1);
            insert.setString(2, "sample-value");
            check(insert.executeUpdate() == 1);
            try {
                insert.executeUpdate();
                throw new AssertionError("Missing duplicate-key failure");
            } catch (SQLException duplicate) {
                check("23505".equals(duplicate.getSQLState()));
            }
            c.commit();
            var savepoint = c.setSavepoint();
            for (int i=2; i<4; i++) {
                insert.setInt(1, i);
                insert.addBatch();
            }
            check(insert.executeBatch().length == 2);
            c.rollback(savepoint);
            stmt.addBatch("INSERT INTO qs_test VALUES(4, 'sample-private')");
            noSQL(stmt);
            noSQL(insert);
            check(stmt.executeLargeBatch().length == 1);
            stmt.clearBatch();
            c.rollback();
            try (var result = stmt.executeQuery("SELECT COUNT(*) FROM qs_test WHERE marker='sample-value'")) {
                check(result.next() && result.getInt(1) == 1);
            }
            slow.setInt(1, 35);
            try (var result = slow.executeQuery()) {
                check(result.next() && result.getInt(1) == 35);
            }
            CProfile.StopProfile();
            String report = CQueryStat.QsReport();
            check(report.contains("DB 풀 현재 상태") && report.contains("사용 1"));
            check(report.contains("실행 6회") && report.contains("실패 1회"));
            check(report.contains("최장 실행") && report.contains("CALL #") && report.contains("INSERT #"));
            check(!report.contains("sample-") && !report.contains("qs_test") && !report.contains("marker"));
            try (var result = stmt.executeQuery("SELECT 1")) { check(result.next()); }
            check(report.equals(CQueryStat.QsReport()));
            check(CProfile.StartProfile());
            try (var result = stmt.executeQuery("SELECT 2")) { check(result.next()); }
            check(CQueryStat.QsReport().contains("실행 0회"));
            CProfile.StopProfile();
        }
        System.out.println("PASS H2 sampled checkout, unwrap, savepoint, batch, rollback, commit, failure, slow SQL and no SQL retention");
    }

    private static void lifecycle(HikariDataSource ds) throws Exception {
        check(CProfile.StartProfile());
        org.h2.jdbc.JdbcConnection retired;
        try (Connection c = DatabaseFactory.getConnectionInstance()) {
            check(Proxy.isProxyClass(c.getClass()));
            retired = c.unwrap(org.h2.jdbc.JdbcConnection.class);
            DatabaseFactory.discardConnection(c);
        }
        CProfile.StopProfile();
        try (Connection c = DatabaseFactory.getConnectionInstance()) {
            check(!Proxy.isProxyClass(c.getClass()));
            check(c.unwrap(org.h2.jdbc.JdbcConnection.class) != retired);
            check(CProfile.StartProfile());
            Logger logger = Logger.getLogger(DatabaseFactory.class.getName());
            Level old = logger.getLevel();
            try {
                logger.setLevel(Level.OFF);
                DatabaseFactory.getInstance().getConnection(35);
                throw new AssertionError("expected pool timeout");
            } catch (RuntimeException timeout) {
                check(timeout.getCause() instanceof SQLException);
            } finally {
                logger.setLevel(old);
            }
            check(CProfile.StopProfile().contains("실패 1"));
        }
        check(ds.getHikariPoolMXBean().getActiveConnections() == 0);
        check(CProfile.ResetProfile());
        check(!CQueryStat.QsReport().contains("실행 6회"));
        System.out.println("PASS DB checkout timeout, eviction, zero open checkouts, inactive proxy bypass and cross-window isolation");
    }

    private static void bounded() {
        check(CProfile.StartProfile());
        long epoch = CProfile.GetEpoch();
        check(CQueryStat.QueryId("SELECT 'alpha'") == CQueryStat.QueryId("select 'beta'"));
        for (int i = 1; i <= 10000; i++) CQueryStat.RecordQuery(epoch, i, 30000000L, false);
        CProfile.StopProfile();
        String report = CQueryStat.QsReport();
        check(report.contains("실행 10000회") && report.contains("초과 그룹") && report.length() < 4096);
        CQueryStat.RecordQuery(epoch, 1, 20, true);
        check(report.equals(CQueryStat.QsReport()));
        check(CProfile.ResetProfile());
        System.out.println("PASS SQL 10000 shapes, overflow, bounded report, frozen after stop and reset");
    }

    public static void main(String[] args) throws Exception {
        check(!Boolean.getBoolean("l1j.jdbc.trace"));
        check(CQueryStat.QsReport().contains("DB 풀 미시작"));
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:h2:mem:rkern_qs;DB_CLOSE_DELAY=-1");
        config.setMinimumIdle(0);
        config.setMaximumPoolSize(1);
        Field pool = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        pool.setAccessible(true);
        check(pool.get(null) == null);
        try (HikariDataSource ds = new HikariDataSource(config)) {
            pool.set(null, ds);
            try (var c = DatabaseFactory.getConnectionInstance(); var stmt = c.createStatement()) {
                check(!Proxy.isProxyClass(c.getClass()));
                stmt.execute("CREATE TABLE qs_test(id INT PRIMARY KEY, marker VARCHAR(100))");
                stmt.execute("CREATE ALIAS QS_WAIT FOR \"QueryCheck.pause\"");
            }
            sample();
            lifecycle(ds);
            bounded();
            Field logged = DatabaseFactory.class.getDeclaredField("JDBC_LOGGED_SITES");
            logged.setAccessible(true);
            check(((Map<?, ?>)logged.get(null)).isEmpty());
        } finally {
            pool.set(null, null);
            if (CProfile.IsActive()) CProfile.StopProfile();
            CProfile.ResetProfile();
        }
    }
}
