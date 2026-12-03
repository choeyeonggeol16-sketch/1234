package l1j.server.server.storage;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;

/** Character-owned absolute reuse deadline for Halphas Divinity. */
public final class CHalphasDivineReuse {
    public static final long UNAVAILABLE = -1L;
    public static final long UNAVAILABLE_DEADLINE = Long.MAX_VALUE;

    private static final String COLUMN = "halphas_divine_reuse_until";
    private static final String READ = "SELECT " + COLUMN + " FROM characters WHERE objid=?";
    private static final String CLAIM = "UPDATE characters SET " + COLUMN + "=? WHERE objid=? AND " + COLUMN + " BETWEEN 0 AND ?";
    private static final String RELEASE = "UPDATE characters SET " + COLUMN + "=0 WHERE objid=? AND " + COLUMN + "=?";
    private static final int CHECKOUT_TIMEOUT_MS = 250;
    private static final int NETWORK_TIMEOUT_MS = 500;
    private static final int STATEMENT_TIMEOUT_SECONDS = 1;
    private static final Executor DIRECT_EXECUTOR = Runnable::run;
    private static final Logger LOG = Logger.getLogger(CHalphasDivineReuse.class.getName());
    private static final AtomicBoolean MISSING_COLUMN_LOGGED = new AtomicBoolean();
    private static final AtomicLong LAST_FAILURE_LOG = new AtomicLong(Long.MIN_VALUE);

    private CHalphasDivineReuse() {}

    /** The login query already reads the character row for the ordered login job. */
    static long load(ResultSet row) throws SQLException {
        final int index;
        try {
            index = row.findColumn(COLUMN);
        } catch (SQLException failure) {
            // Older installers have no reuse column. Keep login available,
            // but withhold Divinity for this session until authoritative load.
            final var columns = row.getMetaData();
            for (int i = 1; i <= columns.getColumnCount(); i++) {
                if (COLUMN.equalsIgnoreCase(columns.getColumnLabel(i))) throw failure;
            }
            logMissingColumn();
            return UNAVAILABLE_DEADLINE;
        }
        final long deadline = row.getLong(index);
        return deadline < 0L || row.wasNull() ? UNAVAILABLE_DEADLINE : deadline;
    }

    /**
     * A positive result confirms one committed claim. A value below -1 is
     * the negative of a previously committed deadline. -1 authorizes no heal.
     */
    public static long claim(int characterId, long nowMillis, long reuseMillis) {
        if (characterId <= 0 || nowMillis <= 0L || reuseMillis <= 0L
                || reuseMillis >= Long.MAX_VALUE - nowMillis) return UNAVAILABLE;
        final long deadline = nowMillis + reuseMillis;
        long outcome = UNAVAILABLE;
        try (Connection con = open()) {
            try (PreparedStatement claim = prepare(con, CLAIM)) {
                claim.setLong(1, deadline);
                claim.setInt(2, characterId);
                claim.setLong(3, nowMillis);
                if (claim.executeUpdate() == 1) outcome = deadline;
            }
            if (outcome == UNAVAILABLE) {
                try (PreparedStatement read = prepare(con, READ)) {
                    read.setInt(1, characterId);
                    try (ResultSet row = read.executeQuery()) {
                        if (row.next()) {
                            final long existing = row.getLong(1);
                            if (existing > nowMillis) outcome = -existing;
                        }
                    }
                }
            }
        } catch (SQLException | RuntimeException failure) {
            // A reply lost before executeUpdate returned does not grant the
            // effect. If execution already acknowledged an exact mutation,
            // later statement/connection cleanup does not undo that commit.
            logFailure("claim", failure);
        }
        return outcome;
    }

    /** Clear only an acknowledged claim whose gameplay effect was never applied. */
    public static boolean release(int characterId, long exactReservedUntil) {
        if (characterId <= 0 || exactReservedUntil <= 0L || exactReservedUntil == UNAVAILABLE_DEADLINE)
            return false;
        boolean released = false;
        try (Connection con = open(); PreparedStatement release = prepare(con, RELEASE)) {
            release.setInt(1, characterId);
            release.setLong(2, exactReservedUntil);
            released = release.executeUpdate() == 1;
        } catch (SQLException | RuntimeException failure) {
            logFailure("release", failure);
        }
        return released;
    }

    private static Connection open() throws SQLException {
        final Connection con = DatabaseFactory.getInstance().getConnection(CHECKOUT_TIMEOUT_MS);
        try {
            if (!con.getAutoCommit()) throw new SQLException("Halphas reuse requires autocommit");
            // Hikari's ProxyConnection tracks this property and restores its
            // pool default on return. No other borrower inherits the short timeout.
            con.setNetworkTimeout(DIRECT_EXECUTOR, NETWORK_TIMEOUT_MS);
            return con;
        } catch (SQLException | RuntimeException failure) {
            try { con.close(); }
            catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private static PreparedStatement prepare(Connection con, String sql) throws SQLException {
        final PreparedStatement statement = con.prepareStatement(sql);
        try {
            statement.setQueryTimeout(STATEMENT_TIMEOUT_SECONDS);
            return statement;
        } catch (SQLException | RuntimeException failure) {
            try { statement.close(); }
            catch (SQLException closeFailure) { failure.addSuppressed(closeFailure); }
            throw failure;
        }
    }

    private static void logMissingColumn() {
        if (MISSING_COLUMN_LOGGED.compareAndSet(false, true)) {
            LOG.warning("Halphas Divinity disabled for sessions loaded before the character reuse migration.");
        }
    }

    private static void logFailure(String operation, Exception failure) {
        for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
            if (cause instanceof SQLException sql && ("42S22".equals(sql.getSQLState()) || sql.getErrorCode() == 1054)) {
                logMissingColumn();
                return;
            }
        }
        final long now = System.nanoTime();
        final long last = LAST_FAILURE_LOG.get();
        if ((last == Long.MIN_VALUE || now - last >= TimeUnit.SECONDS.toNanos(10))
                && LAST_FAILURE_LOG.compareAndSet(last, now)) {
            LOG.log(Level.WARNING, "Halphas Divinity reuse " + operation + " failed", failure);
        }
    }
}
