package l1j.server.server.model.item.Card;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashSet;
import l1j.server.server.model.item.CDefinitionScript;

/** Static card definitions and receipt-owned normalized persistence. Card IDs are stable. */
public final class CTransformCardDB {
    private static final int MAX_CARD_ID = 4095;
    public static final String TABLE = "account_transform_card";
    private static final short[] SLOT_BY_ID = new short[MAX_CARD_ID + 1];
    private static final byte[] FUSION_TIER = new byte[MAX_CARD_ID + 1];
    private static final long[] REGISTRATION_IDS;
    private static final int SLOT_COUNT;

    static {
        Arrays.fill(SLOT_BY_ID, (short) -1);
        int count = 0;
        int registered = 0;
        final int[] itemById = new int[MAX_CARD_ID + 1]; // temporary startup validation
        final byte[] groupById = new byte[MAX_CARD_ID + 1];
        final HashSet<Integer> itemIds = new HashSet<>(); // startup only
        final HashSet<String> oldKeys = new HashSet<>();
        try (var rows = CDefinitionScript.open("transform_cards")) {
            while (rows.next()) {
                final int id = rows.getInt("card_id");
                final int itemId = rows.getInt("item_id");
                final int group = rows.getInt("registration_group");
                final int tier = rows.getInt("fusion_tier");
                final String key = rows.getString("legacy_column");
                if (id <= 0 || id > MAX_CARD_ID || SLOT_BY_ID[id] >= 0
                        || itemId < 0 || group < 0 || group > 6 || tier < 0 || tier > 3
                        || ((itemId == 0) != (group == 0))
                        || (itemId != 0 && !itemIds.add(itemId))
                        || (key != null && !key.isBlank() && !oldKeys.add(key)))
                    throw new SQLException("Invalid transform card definition: " + id);
                SLOT_BY_ID[id] = (short) count++;
                FUSION_TIER[id] = (byte) tier;
                itemById[id] = itemId;
                groupById[id] = (byte) group;
                if (itemId != 0) registered++;
            }
            // Existing client menu IDs and old database migration identities may not disappear.
            requireRange(1, 36, 2);
            requireRange(101, 134, 1);
            requireRange(201, 211, 3);
            requireRange(212, 212, 0);
            requireRange(301, 301, 0);
            requireRange(401, 410, 0);
            // A persisted card ID must never acquire another identity on restart.
            // Legacy identities are fixed; new IDs can be appended without DB DDL.
            final int[] legacy = {
                1, 875640315, 3, 2, 875640358, 4, 3, 875640360, 4, 4, 875640347, 4,
                5, 875640348, 4, 6, 875640349, 4, 7, 875640350, 4, 8, 875640345, 4,
                9, 875640346, 4, 10, 875640351, 4, 11, 875640322, 3, 12, 875640352, 4,
                13, 875640353, 4, 14, 875640325, 3, 15, 875640361, 4, 16, 875640327, 3,
                17, 875640326, 3, 18, 875640362, 4, 19, 875640316, 3, 20, 875640317, 3,
                21, 875640318, 3, 22, 875640319, 3, 23, 875640320, 3, 24, 875640321, 3,
                25, 875640364, 4, 26, 875640355, 4, 27, 875640357, 4, 28, 875640328, 3,
                29, 875640329, 3, 30, 875640330, 3, 31, 875640354, 4, 32, 875640356, 4,
                33, 875640359, 4, 34, 875640363, 4, 35, 875640323, 3, 36, 875640324, 3,
                101, 875640306, 1, 102, 875640307, 1, 103, 875640308, 1, 104, 875640309, 1,
                105, 875640310, 1, 106, 875640311, 1, 107, 875640312, 1, 108, 875640313, 1,
                109, 875640314, 1, 110, 875640366, 2, 111, 875640367, 2, 112, 875640368, 2,
                113, 875640369, 2, 114, 875640371, 2, 115, 875640372, 2, 116, 875640373, 2,
                117, 875640374, 2, 118, 875640375, 2, 119, 875640376, 2, 120, 875640378, 2,
                121, 875640365, 2, 122, 875640370, 2, 123, 875640377, 2, 201, 875640296, 5,
                202, 875640297, 5, 203, 875640298, 5, 204, 875640299, 5, 205, 875640300, 5,
                206, 875640301, 5, 207, 875640303, 5, 208, 875640302, 5, 209, 875640304, 5,
                210, 875640305, 5, 211, 875640380, 5, 301, 875640295, 6
            };
            for (int i = 0; i < legacy.length; i += 3) {
                int id = legacy[i];
                if (itemById[id] != legacy[i + 1] || groupById[id] != legacy[i + 2])
                    throw new SQLException("Changed legacy card identity: " + id);
            }
        } catch (SQLException failure) {
            throw new IllegalStateException("Cannot load transform card definitions", failure);
        }
        SLOT_COUNT = count;
        final long[] registrationIds = new long[registered];
        int index = 0;
        for (int id = 1; id <= MAX_CARD_ID; id++) {
            if (itemById[id] != 0)
                registrationIds[index++] = ((long) itemById[id] << 32) | ((long) groupById[id] << 16) | id;
        }
        Arrays.sort(registrationIds);
        REGISTRATION_IDS = registrationIds;
    }

    private CTransformCardDB() {}
    private static void requireRange(int first, int last, int tier) throws SQLException {
        for (int id = first; id <= last; id++)
            if (SLOT_BY_ID[id] < 0 || FUSION_TIER[id] != tier)
                throw new SQLException("Missing or changed legacy card ID: " + id);
    }
    public static int slotCount() { return SLOT_COUNT; }
    public static int slot(int cardId) {
        return cardId > 0 && cardId <= MAX_CARD_ID ? SLOT_BY_ID[cardId] : -1;
    }
    static boolean allowsFusion(int cardId, int tier) {
        return tier > 0 && tier <= 3 && slot(cardId) >= 0 && FUSION_TIER[cardId] == tier;
    }
    static int registrationCard(int itemId, int group) {
        if (itemId <= 0 || group < 1 || group > 6) return 0;
        int low = 0, high = REGISTRATION_IDS.length - 1;
        while (low <= high) {
            int mid = (low + high) >>> 1;
            long row = REGISTRATION_IDS[mid];
            int item = (int) (row >>> 32);
            if (item < itemId) low = mid + 1;
            else if (item > itemId) high = mid - 1;
            else return ((row >>> 16) & 0xffff) == group ? (int) (row & 0xffff) : 0;
        }
        return 0;
    }

    /** All card mutations lock the account first, inside the existing CacheD receipt. */
    public static void lockAccount(Connection con, String login) throws SQLException {
        try (PreparedStatement ps = con.prepareStatement("SELECT login FROM accounts WHERE login=? FOR UPDATE")) {
            ps.setString(1, login);
            try (var rs = ps.executeQuery()) {
                if (!rs.next()) throw new SQLException("Missing transform card account");
            }
        }
    }

    /** Compare exact preimage. First registration inserts; fusion always retains one copy. */
    public static void replaceCount(Connection con, String login, int cardId, int before, int after)
            throws SQLException {
        if (slot(cardId) < 0 || before < 0 || after <= 0 || Math.abs((long) after - before) != 1L)
            throw new SQLException("Invalid transform card balance change: " + cardId);
        final String sql = before == 0
                ? "INSERT INTO account_transform_card (login,card_id,card_count) VALUES (?,?,?)"
                : "UPDATE account_transform_card SET card_count=? WHERE login=? AND card_id=? AND card_count=?";
        try (PreparedStatement ps = con.prepareStatement(sql)) {
            if (before == 0) {
                ps.setString(1, login); ps.setInt(2, cardId); ps.setInt(3, after);
            } else {
                ps.setInt(1, after); ps.setString(2, login); ps.setInt(3, cardId); ps.setInt(4, before);
            }
            if (ps.executeUpdate() != 1) throw new SQLException("Transform card preimage changed: " + cardId);
        }
    }

    /** Scores are historical independent state; do not infer them from card counts. */
    public static void replaceScore(Connection con, String login, String column, int before, int after)
            throws SQLException {
        if (!("info_col_y".equals(column) || "info_col_m".equals(column)
                || "info_col_l".equals(column) || "info_col_h".equals(column)))
            throw new SQLException("Invalid collection score column");
        // Same-value UPDATE can report 0 when useAffectedRows is enabled. Verify instead.
        if (before == after) {
            try (PreparedStatement ps = con.prepareStatement("SELECT 1 FROM accounts WHERE login=? AND COALESCE(" + column + ",0)=? FOR UPDATE")) {
                ps.setString(1, login); ps.setInt(2, before);
                try (var rs = ps.executeQuery()) {
                    if (!rs.next()) throw new SQLException("Collection score preimage changed");
                }
            }
            return;
        }
        try (PreparedStatement ps = con.prepareStatement("UPDATE accounts SET " + column + "=? WHERE login=? AND COALESCE(" + column + ",0)=?")) {
            ps.setInt(1, after); ps.setString(2, login); ps.setInt(3, before);
            if (ps.executeUpdate() != 1) throw new SQLException("Collection score preimage changed");
        }
    }
}
