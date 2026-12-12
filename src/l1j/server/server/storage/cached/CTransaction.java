package l1j.server.server.storage.cached;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Timestamp;
import java.util.Arrays;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.regex.Pattern;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.storage.cached.CCachedItem.ItemSnapshot;

/**
 * SQL settlement half of a transaction. Game state remains owned by the game
 * executor, and CacheD schedules this on its existing ordered DB workers.
 */
public final class CTransaction {
    private static final Logger LOG = Logger.getLogger(CTransaction.class.getName());
    private static final Pattern TABLE_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]*");

    private CTransaction() {}

    /**
     * The driver cannot prove whether COMMIT took effect (or ROLLBACK succeeded).
     * CacheD must fence the owners and must never replay an uncertain transaction.
     */
    public static final class OutcomeUnknownException extends SQLException {
        private static final long serialVersionUID = 1L;
        public OutcomeUnknownException(String message, Throwable cause) {
            super(message, "08007", cause);
        }
    }

    /** An economy precondition failed. CacheD still rolls back and releases owner lanes. */
    public static final class ReceiptRejectedException extends SQLException {
        private static final long serialVersionUID = 1L;

        public ReceiptRejectedException(String message) {
            super(message);
        }
    }

    private static void logTransaction(Level level, String message, Throwable failure) {
        try { LOG.log(level, message, failure); }
        catch (RuntimeException ignored) { /* A logging handler cannot change the transaction outcome. */ }
    }

    @FunctionalInterface
    public interface Mutation {
        void apply(Connection connection) throws SQLException;
    }

    private static final String[] TRANSACTION_TABLES = {
            "character_items", "character_warehouse",
            "clan_warehouse", "character_elf_warehouse",
            "character_special_warehouse", "character_supplementary_service",
            "characters", "character_quests", "character_level_gifts", "account_transform_card"
    };

    /** Verify on a DB worker, never on a game/CIO owner thread. A missing table
     * or a nontransactional storage engine would silently defeat atomic COMMIT.
     */
    public static void verifySchema() throws SQLException {
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            requireTransactionalTables(con, TRANSACTION_TABLES);
            // These unique domain keys prevent duplicate quest and level gift awards.
            requireUniqueIndex(con, "character_quests", "char_id", "quest_id");
            requireUniqueIndex(con, "character_level_gifts", "char_id", "gift_level");
            requireUniqueIndex(con, "account_transform_card", "login", "card_id");
        }
    }

    /** Require a complete, non-prefix UNIQUE index, not merely a leading
     * column of a larger composite key. Called once during CacheD startup.
     * No game-thread SQL or hot-path schema queries are introduced.
     */
    private static void requireUniqueIndex(Connection con, String table,
                                           String firstColumn, String secondColumn) throws SQLException {
        final boolean pair = secondColumn != null;
        final String query = "SELECT INDEX_NAME FROM information_schema.STATISTICS "
                + "WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME=? AND NON_UNIQUE=0 "
                + "GROUP BY INDEX_NAME HAVING COUNT(*)=" + (pair ? "2" : "1")
                + " AND SUM(CASE WHEN SEQ_IN_INDEX=1 AND COLUMN_NAME=? AND SUB_PART IS NULL "
                + "THEN 1 ELSE 0 END)=1"
                + (pair ? " AND SUM(CASE WHEN SEQ_IN_INDEX=2 AND COLUMN_NAME=? "
                        + "AND SUB_PART IS NULL THEN 1 ELSE 0 END)=1" : "")
                + " LIMIT 1";
        try (PreparedStatement ps = con.prepareStatement(query)) {
            ps.setString(1, table);
            ps.setString(2, firstColumn);
            if (pair) ps.setString(3, secondColumn);
            try (ResultSet rows = ps.executeQuery()) {
                if (!rows.next())
                    throw new SQLException("Missing full UNIQUE index for atomic replay: "
                            + table + " (" + firstColumn
                            + (pair ? "," + secondColumn : "") + ")");
            }
        }
    }

    public static void persistWarehouseMove(Mutation[] operations) throws SQLException {
        persistWarehouseMove(GameRandom.receiptId(), 0, 0, operations);
    }

    public static void persistWarehouseMove(String txId, int firstOwner, int secondOwner,
                                            Mutation[] operations) throws SQLException {
        if (operations == null || operations.length < 2)
            throw new SQLException("Incomplete warehouse movement");
        persistAtomic(txId, firstOwner, secondOwner, operations);
    }

    /** Atomic inventory settlement including its authoritative auxiliary rows. */
    public static void persistEconomy(String txId, int firstOwner, int secondOwner,
                                      Mutation[] operations) throws SQLException {
        if (operations == null || operations.length == 0)
            throw new SQLException("Empty economy transaction");
        persistAtomic(txId, firstOwner, secondOwner, operations);
    }

    public static void requireTransactionalTables(Connection con, String... tables) throws SQLException {
        if (tables.length == 0) return;
        for (String table : tables) {
            if (table == null || !TABLE_NAME.matcher(table).matches())
                throw new SQLException("Invalid transaction table name");
        }

        // Check the current engines on this connection. Keep the check live
        // so a schema change cannot stay hidden behind a cached result.
        final String query = "SELECT TABLE_NAME, ENGINE FROM information_schema.TABLES "
                + "WHERE TABLE_SCHEMA=DATABASE() AND TABLE_NAME IN ("
                + "?,".repeat(tables.length - 1) + "?)";
        final boolean[] found = new boolean[tables.length];
        try (PreparedStatement ps = con.prepareStatement(query)) {
            for (int i = 0; i < tables.length; i++) ps.setString(i + 1, tables[i]);
            try (ResultSet rows = ps.executeQuery()) {
                while (rows.next()) {
                    final String table = rows.getString(1);
                    if (!"InnoDB".equalsIgnoreCase(rows.getString(2)))
                        throw new SQLException("Atomic economy requires InnoDB table: " + table);
                    for (int i = 0; i < tables.length; i++) {
                        if (tables[i].equals(table)) found[i] = true;
                    }
                }
            }
        }
        for (int i = 0; i < tables.length; i++) {
            if (!found[i]) throw new SQLException("Atomic economy requires InnoDB table: " + tables[i]);
        }
    }

    /** One exact primary-key read for each sorted existing row. Prepare once for a multi-item receipt. */
    public static PreparedStatement prepareItemPreimageCheck(Connection con) throws SQLException {
        return con.prepareStatement("SELECT char_id,item_id,count,is_equipped,enchantlvl,is_id,durability,"
                + "charge_count,remaining_time,bless,attr_enchantlvl,special_enchant,package,bless_level,"
                + "bless_level2,item_level,last_used,end_time,Hotel_Town FROM character_items WHERE id=? FOR UPDATE");
    }

    public static void verifyItemPreimage(Connection con, ItemSnapshot v) throws SQLException {
        try (PreparedStatement ps = prepareItemPreimageCheck(con)) { verifyItemPreimage(ps, v); }
    }

    /** Rebind the statement from prepareItemPreimageCheck only after the previous row verified. */
    public static void verifyItemPreimage(PreparedStatement ps, ItemSnapshot v) throws SQLException {
        ps.setInt(1, v.id);
        try (ResultSet r = ps.executeQuery()) {
            // Keep the strict owner/type/count check: a mismatch here is
            // never an invitation to replay a debit or overwrite SQL.
            if (!r.next()) throw preimageFailure(v.id, "missing row", "absent", "present");
            requirePreimageInt(v.id, "char_id", r.getInt(1), v.ownerId);
            requirePreimageInt(v.id, "item_id", r.getInt(2), v.itemId);
            requirePreimageInt(v.id, "count", r.getInt(3), v.count);
            requirePreimageInt(v.id, "is_equipped", r.getInt(4), v.equipped);
            requirePreimageInt(v.id, "enchantlvl", r.getInt(5), v.enchant);
            requirePreimageInt(v.id, "is_id", r.getInt(6), v.identified);
            requirePreimageInt(v.id, "durability", r.getInt(7), v.durability);
            requirePreimageInt(v.id, "charge_count", r.getInt(8), v.charge);
            requirePreimageInt(v.id, "remaining_time", r.getInt(9), v.remaining);
            requirePreimageInt(v.id, "bless", r.getInt(10), v.bless);
            requirePreimageInt(v.id, "attr_enchantlvl", r.getInt(11), v.attr);
            requirePreimageInt(v.id, "special_enchant", r.getInt(12), v.special);
            requirePreimageInt(v.id, "package", r.getInt(13), v.pack);
            requirePreimageInt(v.id, "bless_level", r.getInt(14), v.blessLevel);
            requirePreimageInt(v.id, "bless_level2", r.getInt(15), v.blessLevel2);
            requirePreimageInt(v.id, "item_level", r.getInt(16), v.itemLevel);
            requirePreimageObject(v.id, "Hotel_Town", r.getString(19), v.hotelTown);
            verifyItemTimeValues(ps, r, v.id, 17, v.lastUsed, 18, v.endTime);
        }
    }

    /** Final check on a selected row. Releases its result set before a native conversion.
     * A zero endIndex means that the table does not store an end time. */
    public static void verifyItemTimeValues(PreparedStatement select, ResultSet rows, int id,
            int lastIndex, ItemTime lastUsed, int endIndex, ItemTime endTime) throws SQLException {
        Timestamp storedLast = rows.getTimestamp(lastIndex);
        Timestamp storedEnd = endIndex == 0 ? null : rows.getTimestamp(endIndex);
        int lastScale = timestampScale(rows, lastIndex, id, "last_used", storedLast, lastUsed);
        int endScale = endIndex == 0 ? -1 : timestampScale(rows, endIndex, id, "end_time", storedEnd, endTime);
        if (lastScale < 0 && endScale < 0) return;
        // Servers can round or truncate, including across a second boundary.
        // Reuse the original JDBC session and binding. Never accept a tolerance window.
        rows.close();
        String sql = "SELECT CAST(? AS DATETIME(" + Math.max(0, lastScale)
                + ")), CAST(? AS DATETIME(" + Math.max(0, endScale) + "))";
        try (PreparedStatement cast = select.getConnection().prepareStatement(sql)) {
            cast.setTimestamp(1, lastScale < 0 ? null : ItemTime.toTimestamp(lastUsed));
            cast.setTimestamp(2, endScale < 0 ? null : ItemTime.toTimestamp(endTime));
            try (ResultSet normalized = cast.executeQuery()) {
                if (!normalized.next()) throw new SQLException("Timestamp conversion failed for item " + id);
                if (lastScale >= 0) requirePreimageObject(id, "last_used", storedLast, normalized.getTimestamp(1));
                if (endScale >= 0) requirePreimageObject(id, "end_time", storedEnd, normalized.getTimestamp(2));
            }
        }
    }

    private static int timestampScale(ResultSet rows, int index, int id, String field,
            Timestamp stored, ItemTime expected) throws SQLException {
        if (expected == null ? stored == null : expected.matches(stored)) return -1;
        if (stored != null && expected != null && expected.nanoOfSecond() != 0) {
            ResultSetMetaData meta = rows.getMetaData();
            String type = meta.getColumnTypeName(index);
            int precision = meta.getScale(index);
            if (("DATETIME".equalsIgnoreCase(type) || "TIMESTAMP".equalsIgnoreCase(type))
                    && precision >= 0 && precision <= 6) return precision;
        }
        throw preimageFailure(id, field, stored, ItemTime.toTimestamp(expected));
    }

    private static SQLException preimageFailure(int id, String field, Object persisted, Object expected) {
        return new SQLException("Economy item preimage changed: " + id + " field=" + field
                + " db=" + persisted + " memory=" + expected);
    }

    private static void requirePreimageInt(int id, String field, int persisted, int expected)
            throws SQLException {
        if (persisted != expected) throw preimageFailure(id, field, persisted, expected);
    }

    private static void requirePreimageObject(int id, String field, Object persisted, Object expected)
            throws SQLException {
        if (!java.util.Objects.equals(persisted, expected))
            throw preimageFailure(id, field, persisted, expected);
    }

    private static OutcomeUnknownException abandonTransaction(Connection con, String txId,
            String boundary, Throwable failure) {
        try { DatabaseFactory.discardConnection(con); }
        catch (SQLException | RuntimeException | Error discard) { failure.addSuppressed(discard); }
        return new OutcomeUnknownException(boundary + " outcome unknown, transaction=" + txId, failure);
    }

    private static void persistAtomic(String txId, int firstOwner, int secondOwner, Mutation[] operations)
            throws SQLException {
        if (txId == null || txId.length() != 36)
            throw new SQLException("Invalid transaction identifier");
        boolean committed = false;
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            final boolean restoreAutoCommit = con.getAutoCommit();
            if (restoreAutoCommit) con.setAutoCommit(false);
            try {
                for (Mutation operation : operations) operation.apply(con);
            } catch (SQLException | RuntimeException | Error failure) {
                try { con.rollback(); }
                catch (SQLException | RuntimeException | Error rollback) {
                    failure.addSuppressed(rollback);
                    throw abandonTransaction(con, txId, "ROLLBACK", failure);
                }
                throw failure;
            }
            try {
                // JDBC commits when auto-commit changes from false to true.
                if (restoreAutoCommit) con.setAutoCommit(true);
                else con.commit();
                committed = true;
            } catch (SQLException | RuntimeException | Error failure) {
                // The absence of a COMMIT reply cannot prove a rollback. Drop
                // the JDBC session and let CacheD fence both owners on ambiguity.
                throw abandonTransaction(con, txId, "COMMIT response", failure);
            }
        } catch (OutcomeUnknownException uncertain) {
            logTransaction(Level.SEVERE, "CacheD transaction result unresolved: " + txId
                    + ", owners=" + firstOwner + "/" + secondOwner, uncertain);
            throw uncertain;
        } catch (SQLException | RuntimeException failure) {
            if (!committed) throw failure;
            logTransaction(Level.WARNING, "Committed connection cleanup failed: " + txId, failure);
        }
    }

    public static void writeCharacterMoveRow(Connection con, ItemSnapshot snapshot,
                                             boolean insert, int previousCount) throws SQLException {
        if (insert) {
            // A plain INSERT verifies absence through the primary key. A
            // locking read of the missing row would take a gap lock and can
            // deadlock with an unrelated move inserting in the same gap.
            CCachedItem.insertTradeSnapshot(con, snapshot);
            return;
        }
        CCachedItem.updateWarehouseSnapshot(con, snapshot, previousCount);
    }

    public static void deleteCharacterMoveRow(Connection con, int id, int ownerId,
                                              int itemId, int previousCount) throws SQLException {
        if (previousCount <= 0) throw new SQLException("Missing character source quantity: " + id);
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM character_items WHERE id=? AND char_id=? AND item_id=? AND count=?")) {
            ps.setInt(1, id);
            ps.setInt(2, ownerId);
            ps.setInt(3, itemId);
            ps.setInt(4, previousCount);
            if (ps.executeUpdate() != 1)
                throw new SQLException("Character move source quantity/owner changed: " + id);
        }
    }

    // A trade is allowed to modify rows owned by its TWO participants only.
    // Lock every existing item row before any UPSERT/DELETE: an upsert must
    // never silently steal a row belonging to a third character.
    private static int[] lockAndVerify(Connection con, ItemSnapshot[] writes,
                                      int[] deletes, int firstOwner, int secondOwner) throws SQLException {
        if (firstOwner <= 0 || secondOwner <= 0 || firstOwner == secondOwner)
            throw new SQLException("Invalid trade participants");
        final int[] ids = new int[writes.length + deletes.length];
        int size = 0;
        for (ItemSnapshot snapshot : writes) {
            if (snapshot == null || snapshot.id <= 0 || snapshot.itemId <= 0
                    || snapshot.count <= 0 || (snapshot.ownerId != firstOwner && snapshot.ownerId != secondOwner))
                throw new SQLException("Invalid trade item write");
            ids[size++] = snapshot.id;
        }
        for (int id : deletes) {
            if (id <= 0) throw new SQLException("Invalid trade item deletion");
            ids[size++] = id;
        }
        final int[] previous = new int[writes.length + deletes.length];
        if (size == 0) return previous;
        Arrays.sort(ids);
        for (int i = 1; i < size; i++) {
            if (ids[i] == ids[i - 1])
                throw new SQLException("Duplicate trade item operation: " + ids[i]);
        }
        StringBuilder sql = new StringBuilder(96 + size * 2);
        sql.append("SELECT id, char_id, item_id FROM character_items WHERE id IN (");
        for (int i = 0; i < size; i++) {
            if (i != 0) sql.append(',');
            sql.append('?');
        }
        sql.append(") ORDER BY id FOR UPDATE");
        try (PreparedStatement ps = con.prepareStatement(sql.toString())) {
            for (int i = 0; i < size; i++) ps.setInt(i + 1, ids[i]);
            try (ResultSet rows = ps.executeQuery()) {
                while (rows.next()) {
                    int id = rows.getInt("id");
                    int owner = rows.getInt("char_id");
                    if (Arrays.binarySearch(ids, id) < 0 || (owner != firstOwner && owner != secondOwner))
                        throw new SQLException("Trade item ownership conflict: item=" + id + " DB owner=" + owner);
                    for (int j = 0; j < writes.length; j++) {
                        ItemSnapshot snapshot = writes[j];
                        if (snapshot.id == id) {
                            if (snapshot.itemId != rows.getInt("item_id"))
                                throw new SQLException("Trade item identity conflict: item=" + id);
                            previous[j] = owner;
                        }
                    }
                    for (int j = 0; j < deletes.length; j++) {
                        if (deletes[j] == id) previous[writes.length + j] = owner;
                    }
                }
            }
        }
        // A split-stack escrow item can be created and merged entirely in
        // memory before the first SQL INSERT. Such an item has no persisted
        // row to delete; only delete rows observed under FOR UPDATE.
        return previous;
    }

    public static void persist(ItemSnapshot[] writes, int[] deletes,
                               int firstOwner, int secondOwner) throws SQLException {
        persist(GameRandom.receiptId(), writes, deletes, firstOwner, secondOwner);
    }

    public static void persist(String txId, ItemSnapshot[] writes, int[] deletes,
                               int firstOwner, int secondOwner) throws SQLException {
        // Lock/verify the complete trade batch on the same JDBC transaction.
        persistAtomic(txId, firstOwner, secondOwner, new Mutation[] { con -> {
            final int[] priorOwners = lockAndVerify(con, writes, deletes, firstOwner, secondOwner);
            for (int i = 0; i < writes.length; i++) {
                if (priorOwners[i] == 0)
                    CCachedItem.insertTradeSnapshot(con, writes[i]);
                else
                    CCachedItem.updateTradeSnapshot(con, writes[i], priorOwners[i]);
            }
            for (int i = 0; i < deletes.length; i++) {
                final int previousOwner = priorOwners[writes.length + i];
                if (previousOwner > 0)
                    CCachedItem.deleteTradeSnapshot(con, deletes[i], previousOwner);
            }
        } });
    }
}
