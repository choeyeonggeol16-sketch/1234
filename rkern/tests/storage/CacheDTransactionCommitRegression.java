import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.storage.cached.CTransaction;

/** Run against an isolated MariaDB server. No receipt table is created. */
public final class CacheDTransactionCommitRegression {
    private enum Fault { NONE, BEFORE_COMMIT, AFTER_COMMIT, ROLLBACK, CLOSE_AFTER_COMMIT }

    private final String url;
    private final String user;
    private final String password;
    private final String schema = "rkern_commit_" + UUID.randomUUID().toString().replace("-", "");
    private final AtomicReference<Fault> fault = new AtomicReference<>(Fault.NONE);
    private final AtomicInteger commits = new AtomicInteger();
    private final AtomicInteger aborted = new AtomicInteger();
    private boolean initialAutoCommit = true;

    private CacheDTransactionCommitRegression(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    public static void main(String[] args) throws Exception {
        new CacheDTransactionCommitRegression(args[0], args[1], args.length > 2 ? args[2] : "").run();
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    private void run() throws Exception {
        var field = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        field.setAccessible(true);
        try (Connection admin = connect()) {
            sql(admin, "CREATE DATABASE " + schema);
            admin.setCatalog(schema);
            try (var pool = new HikariDataSource() {
                @Override public Connection getConnection() throws SQLException { return instrument(); }
            }) {
                field.set(null, pool);
                try {
                    sql(admin, "CREATE TABLE debit (amount INT NOT NULL) ENGINE=InnoDB");
                    sql(admin, "CREATE TABLE credit (amount INT NOT NULL) ENGINE=InnoDB");
                    sql(admin, "INSERT INTO debit VALUES (10)");
                    sql(admin, "INSERT INTO credit VALUES (0)");

                    move(false);
                    check(commits.get() == 1 && balances(admin, 9, 1), "one COMMIT settles both rows");
                    initialAutoCommit = false;
                    move(false);
                    initialAutoCommit = true;
                    check(commits.get() == 2 && balances(admin, 8, 2), "connection starting with auto-commit off");

                    var rollback = expectFailure(true);
                    check(!(rollback instanceof CTransaction.OutcomeUnknownException)
                            && balances(admin, 8, 2), "confirmed rollback undoes the first mutation");

                    fault.set(Fault.BEFORE_COMMIT);
                    check(expectFailure(false) instanceof CTransaction.OutcomeUnknownException
                            && aborted.get() == 1 && balances(admin, 8, 2), "lost pre-COMMIT response leaves no writes");
                    fault.set(Fault.AFTER_COMMIT);
                    check(expectFailure(false) instanceof CTransaction.OutcomeUnknownException
                            && aborted.get() == 2 && balances(admin, 7, 3),
                            "lost post-COMMIT response leaves one transfer and an unknown outcome");
                    fault.set(Fault.ROLLBACK);
                    check(expectFailure(true) instanceof CTransaction.OutcomeUnknownException
                            && aborted.get() == 3 && balances(admin, 7, 3),
                            "lost rollback response discards the SQL session without committing");

                    fault.set(Fault.CLOSE_AFTER_COMMIT);
                    move(false);
                    check(balances(admin, 6, 4), "cleanup failure cannot change an acknowledged COMMIT");

                    sql(admin, "ALTER TABLE credit ENGINE=MyISAM");
                    check(expectFailure(false).getMessage().contains("InnoDB")
                            && balances(admin, 6, 4), "nontransactional table rejected before either write");
                    check(fault.get() == Fault.NONE, "all injected failures were exercised");
                } finally {
                    field.set(null, null);
                }
            } finally {
                sql(admin, "DROP DATABASE " + schema);
            }
        }
        System.out.println("PASS single COMMIT, rollback and uncertain outcomes without an SQL receipt store");
    }

    private Connection instrument() throws SQLException {
        final Connection physical = connect();
        physical.setCatalog(schema);
        physical.setAutoCommit(initialAutoCommit);
        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Connection.class},
                (proxy, method, args) -> {
                    String name = method.getName();
                    if (name.equals("commit") || name.equals("setAutoCommit") && Boolean.TRUE.equals(args[0])) {
                        if (fault.compareAndSet(Fault.BEFORE_COMMIT, Fault.NONE)) throw lostResponse();
                        commits.incrementAndGet();
                        if (fault.compareAndSet(Fault.AFTER_COMMIT, Fault.NONE)) {
                            if (name.equals("commit")) physical.commit();
                            else physical.setAutoCommit(true);
                            throw lostResponse();
                        }
                    } else if (name.equals("rollback") && fault.compareAndSet(Fault.ROLLBACK, Fault.NONE)) {
                        throw lostResponse();
                    } else if (name.equals("close") && fault.compareAndSet(Fault.CLOSE_AFTER_COMMIT, Fault.NONE)) {
                        physical.close();
                        throw lostResponse();
                    } else if (name.equals("abort")) {
                        aborted.incrementAndGet();
                    }
                    try { return method.invoke(physical, args); }
                    catch (InvocationTargetException failure) { throw failure.getCause(); }
                });
    }

    private static SQLException lostResponse() {
        return new SQLException("Fixture lost DB response", "08S01");
    }

    private static void move(boolean failAfterDebit) throws SQLException {
        CTransaction.persistEconomy(UUID.randomUUID().toString(), 1, 2, new CTransaction.Mutation[] {
                con -> CTransaction.requireTransactionalTables(con, "debit", "credit"),
                con -> sql(con, "UPDATE debit SET amount=amount-1"),
                con -> {
                    if (failAfterDebit) throw new SQLException("Fixture credit rejected", "45000");
                    sql(con, "UPDATE credit SET amount=amount+1");
                }
        });
    }

    private static SQLException expectFailure(boolean failAfterDebit) throws SQLException {
        try { move(failAfterDebit); }
        catch (SQLException failure) { return failure; }
        throw new AssertionError("Expected transaction failure");
    }

    private static boolean balances(Connection admin, int debit, int credit) throws SQLException {
        try (var stmt = admin.createStatement(); var row = stmt.executeQuery("SELECT debit.amount,credit.amount FROM debit,credit")) {
            return row.next() && row.getInt(1) == debit && row.getInt(2) == credit && !row.next();
        }
    }

    private static void sql(Connection con, String command) throws SQLException {
        try (var stmt = con.createStatement()) { stmt.executeUpdate(command); }
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
