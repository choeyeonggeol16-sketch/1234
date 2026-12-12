package l1j.server.server.model.world.siege;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.HashSet;
import java.util.List;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.storage.cached.CTransaction;

/** Loads the complete castle configuration before the manager publishes a replacement. */
final class CastleSiegeTable {
    record Entry(int castleId, String name, CastleSiegeSchedule schedule, int taxRate, int publicMoney,
                 CastleSiegeState phase) {}

    private static final String ROUND_COLUMNS = "war_time,siege_phase,siege_end_ms,siege_limit_ms";

    private CastleSiegeTable() {}

    static List<Entry> load() throws SQLException {
        try (var connection = DatabaseFactory.getInstance().getConnection()) {
            CTransaction.requireTransactionalTables(connection, "castle", "clan_data");
            return load(connection);
        }
    }

    private static List<Entry> load(Connection connection) throws SQLException {
        var entries = new ArrayList<Entry>();
        var castleIds = new HashSet<Integer>();
        try (var statement = connection.prepareStatement(
                     "SELECT castle_id,name,tax_rate,public_money," + ROUND_COLUMNS + " FROM castle");
             var rows = statement.executeQuery()) {
            while (rows.next()) {
                int id = rows.getInt("castle_id");
                Calendar start = CGameTime.getRealTimeCalendar();
                Timestamp time = rows.getTimestamp("war_time", start);
                if (time == null || id <= 0 || !castleIds.add(id)) {
                    throw new SQLException("Invalid siege schedule for castle " + id);
                }
                start.setTimeInMillis(time.getTime());
                try {
                    CastleSiegeState phase = CastleSiegeState.fromInt(Math.toIntExact(required(rows, "siege_phase")));
                    CastleSiegeSchedule schedule = CastleSiegeSchedule.restore(start, phase,
                            required(rows, "siege_end_ms"), required(rows, "siege_limit_ms"));
                    entries.add(new Entry(id, rows.getString("name"), schedule, rows.getInt("tax_rate"),
                            rows.getInt("public_money"), phase));
                } catch (IllegalArgumentException invalid) {
                    throw new SQLException("Invalid siege state for castle " + id, invalid);
                }
            }
        }
        return entries;
    }

    private static long required(ResultSet rows, String field) throws SQLException {
        long value = rows.getLong(field);
        if (rows.wasNull()) throw new SQLException("Missing castle field " + field);
        return value;
    }

    static void capture(Connection con, int castleId, int oldOwner, int winner,
            String name, CastleSiegeSchedule round, CastleSiegeSchedule defenseTime, int taxRate) throws SQLException {
        if (con.getAutoCommit() || !round.tracked || round.startMillis != defenseTime.startMillis
                || round.limitMillis != defenseTime.limitMillis)
            throw new SQLException("Invalid siege capture transaction");
        CTransaction.requireTransactionalTables(con, "castle", "clan_data");
        if (!matches(con, castleId, CastleSiegeState.RUN, round))
            throw new SQLException("Castle round changed " + castleId);
        requireOwner(con, castleId, oldOwner);
        if (oldOwner != 0) changeOwnership(con, oldOwner, castleId, 0);
        changeOwnership(con, winner, 0, castleId);
        // The round was locked above. A recapture at the original cap may
        // produce an unchanged row even though clan ownership changed.
        try (var statement = con.prepareStatement(
                "UPDATE castle SET name=?,tax_rate=?,siege_end_ms=? WHERE castle_id=?")) {
            statement.setString(1, name);
            statement.setInt(2, taxRate);
            statement.setLong(3, defenseTime.endMillis);
            statement.setInt(4, castleId);
            statement.executeUpdate();
        }
    }

    static void assign(Connection con, int clanId, int before, int after) throws SQLException {
        CTransaction.requireTransactionalTables(con, "castle", "clan_data");
        if (before != 0) {
            lockCastle(con, before);
            requireOwner(con, before, clanId);
        }
        if (after != 0) {
            lockCastle(con, after);
            requireOwner(con, after, 0);
        }
        changeOwnership(con, clanId, before, after);
    }

    private static void lockCastle(Connection con, int id) throws SQLException {
        try (var statement = con.prepareStatement("SELECT castle_id FROM castle WHERE castle_id=? FOR UPDATE")) {
            statement.setInt(1, id);
            try (var rows = statement.executeQuery()) {
                if (!rows.next() || rows.next()) throw new SQLException("Missing or duplicate castle " + id);
            }
        }
    }

    private static void requireOwner(Connection con, int castleId, int expected) throws SQLException {
        try (var statement = con.prepareStatement("SELECT clan_id FROM clan_data WHERE hascastle=? FOR UPDATE")) {
            statement.setInt(1, castleId);
            try (var rows = statement.executeQuery()) {
                if (expected == 0 ? rows.next() : !rows.next() || rows.getInt(1) != expected || rows.next())
                    throw new SQLException("Castle owner changed " + castleId);
            }
        }
    }

    private static void changeOwnership(Connection con, int clanId, int before, int after) throws SQLException {
        try (var statement = con.prepareStatement("UPDATE clan_data SET hascastle=? WHERE clan_id=? AND hascastle=?")) {
            statement.setInt(1, after);
            statement.setInt(2, clanId);
            statement.setInt(3, before);
            if (statement.executeUpdate() != 1) throw new SQLException("Clan ownership changed " + clanId);
        }
    }

    /** A single conditional update publishes the whole round. Closing and
     * advancing the date are indivisible, including the normal tax reset. */
    static boolean transition(Connection con, int castleId, CastleSiegeState before,
            CastleSiegeSchedule previous, CastleSiegeState after, CastleSiegeSchedule next,
            boolean resetTax) throws SQLException {
        if (after == CastleSiegeState.CLOSING || (after != CastleSiegeState.RUN && next.endMillis != next.limitMillis))
            throw new SQLException("Invalid siege phase transition");
        String tax = resetTax ? ",tax_rate=?" : "";
        try (PreparedStatement statement = con.prepareStatement(
                "UPDATE castle SET war_time=?,siege_phase=?,siege_end_ms=?,siege_limit_ms=?" + tax
                + " WHERE castle_id=? AND war_time=? AND siege_phase=? AND siege_end_ms=? AND siege_limit_ms=?")) {
            // war_time is a local KST DATETIME, independent of the JVM default zone.
            Calendar kst = CGameTime.getRealTimeCalendar();
            statement.setTimestamp(1, new Timestamp(next.startMillis), kst);
            statement.setInt(2, after.toInt());
            statement.setLong(3, next.endMillis);
            statement.setLong(4, next.limitMillis);
            int index = 5;
            if (resetTax) statement.setInt(index++, Config.Tax_Rate);
            statement.setInt(index++, castleId);
            statement.setTimestamp(index++, new Timestamp(previous.startMillis), kst);
            statement.setInt(index++, before.toInt());
            statement.setLong(index++, previous.tracked ? previous.endMillis : 0);
            statement.setLong(index, previous.tracked ? previous.limitMillis : 0);
            int updated = statement.executeUpdate();
            if (updated == 1) return true;
            if (updated > 1) throw new SQLException("Duplicate castle identity");
        }
        // A lost commit acknowledgement must not start a second siege.
        if (matches(con, castleId, after, next)) return false;
        throw new SQLException("Castle round changed " + castleId);
    }

    private static boolean matches(Connection con, int castleId, CastleSiegeState phase,
            CastleSiegeSchedule round) throws SQLException {
        try (var statement = con.prepareStatement(
                "SELECT " + ROUND_COLUMNS + " FROM castle WHERE castle_id=? FOR UPDATE")) {
            statement.setInt(1, castleId);
            try (var rows = statement.executeQuery()) {
                if (!rows.next()) return false;
                Timestamp start = rows.getTimestamp("war_time", CGameTime.getRealTimeCalendar());
                return start != null && start.getTime() == round.startMillis
                        && rows.getInt("siege_phase") == phase.toInt()
                        && rows.getLong("siege_end_ms") == round.endMillis
                        && rows.getLong("siege_limit_ms") == round.limitMillis && !rows.next();
            }
        }
    }

    static void saveMetadata(int castleId, String name, int taxRate) {
        // A delayed tax write must never replace a newer phase, start or deadline.
        try (var connection = DatabaseFactory.getInstance().getConnection();
             var statement = connection.prepareStatement(
                     "UPDATE castle SET name=?,tax_rate=? WHERE castle_id=?")) {
            statement.setString(1, name);
            statement.setInt(2, taxRate);
            statement.setInt(3, castleId);
            if (statement.executeUpdate() > 1) throw new SQLException("Duplicate castle identity");
        } catch (SQLException failure) {
            throw new IllegalStateException("Castle metadata save", failure);
        }
    }
}
