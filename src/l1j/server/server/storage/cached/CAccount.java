package l1j.server.server.storage.cached;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;

import java.util.ArrayList;
import java.util.List;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import l1j.server.Config;
import l1j.server.DatabaseFactory;

/** Account-side cached persistence state; not a second copy of the game Account. */
public final class CAccount extends CPendingState {
    public static final int LAST_ACTIVE = 1;
    public static final int LAST_LOGOUT = 1 << 1;
    public static final int BLESS_OF_AIN = 1 << 2;
    public static final int RAID_BUFF = 1 << 3;
    private static final int ALL_FIELDS = LAST_ACTIVE | LAST_LOGOUT | BLESS_OF_AIN | RAID_BUFF;
    private static final String[] UPDATE_SQL = updateStatements();
    private static final String FIND_IDENTITY = "SELECT 1 FROM accounts WHERE login=? AND id=?";

    private static final long DELETE_AFTER_MILLIS = 24L * 60L * 60L * 1000L;
    private static final String CHAR_LIST_SQL =
            "SELECT objid,char_name,Clanname,Type,Sex,Lawful,CurHp,CurMp,level,Ac," +
            "Str,Dex,Con,Wis,Cha,Intel,AccessLevel,BirthDay,DeleteTime FROM characters " +
            "WHERE account_name=? ORDER BY objid";

    /** One selection-screen read. A row is never kept on the account or shared across login requests. */
    public record CharacterInfo(int objectId, String name, String clanName, int type, byte sex, int lawful,
            int hp, int mp, int level, int ac, int str, int dex, int con, int wis, int cha, int intel,
            int accessLevel, int birth, boolean expired) {}

    /** Called on the account's CacheD lane. The same ordered rows drive expiry and the packet list. */
    public static List<CharacterInfo> GetChars(String accountName) throws SQLException {
        final long now = System.currentTimeMillis();
        final boolean serverLevel = Config.CHARACTER_CONFIG_IN_SERVER_SIDE;
        final List<CharacterInfo> rows = new ArrayList<>(8);
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(CHAR_LIST_SQL)) {
            ps.setString(1, accountName);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new CharacterInfo(
                            rs.getInt("objid"), rs.getString("char_name"), rs.getString("Clanname"),
                            rs.getInt("Type"), rs.getByte("Sex"), rs.getInt("Lawful"),
                            Math.clamp(rs.getInt("CurHp"), 1, 32767),
                            Math.clamp(rs.getInt("CurMp"), 1, 32767),
                            serverLevel ? Math.clamp(rs.getInt("level"), 1, 127) : 1,
                            Math.max(-128, rs.getInt("Ac")), rs.getByte("Str"), rs.getByte("Dex"),
                            rs.getByte("Con"), rs.getByte("Wis"), rs.getByte("Cha"), rs.getByte("Intel"),
                            rs.getShort("AccessLevel"), rs.getInt("BirthDay"),
                            IsExpired(rs.getTimestamp("DeleteTime"), now)));
                }
            }
        }
        return rows;
    }

    /** The character and account lanes must both be reserved before checking a previous candidate. */
    public static boolean IsStillExpired(String account, CharacterInfo entry) throws SQLException {
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement ps = con.prepareStatement(
                     "SELECT DeleteTime FROM characters WHERE objid=? AND account_name=? AND char_name=?")) {
            ps.setInt(1, entry.objectId);
            ps.setString(2, account);
            ps.setString(3, entry.name);
            try (ResultSet rows = ps.executeQuery()) {
                return rows.next() && IsExpired(rows.getTimestamp(1), System.currentTimeMillis());
            }
        }
    }

    public static boolean IsExpired(Timestamp deleteTime, long now) {
        return deleteTime != null && now - deleteTime.getTime() >= DELETE_AFTER_MILLIS;
    }

    public final String login;
    // Bound once before this state admits its first dirty image, under the CacheD lock.
    public int accountId;
    public boolean obsolete;
    public String ip;
    public long lastActive;
    public long lastLogout;
    public int blessOfAin;
    public long raidBuffUntil;
    public int dirty;
    // Only CacheD-owned lightweight CUser records, never User copies.
    // Mutated under the existing CacheD lock.
    // One active character and one finishing logout fit without a map.
    // Extra overlaps remain indexed until they drain back to one.
    private CUser firstCharacter;
    private CUser secondCharacter;
    private int firstId, secondId;
    private Int2ObjectOpenHashMap<CUser> characters;

    public void setCharacter(CUser user) {
        if (user == null || user.objectId <= 0 || !login.equals(user.accountName))
            throw new IllegalArgumentException("Invalid account character");
        final int id = user.objectId;
        final CUser old = character(id);
        if (old != null) {
            if (old != user) throw new IllegalStateException("Character ID already cached: " + id);
            return;
        }
        if (characters == null) {
            if (firstCharacter == null) {
                firstId = id;
                firstCharacter = user;
                return;
            }
            if (secondCharacter == null) {
                secondId = id;
                secondCharacter = user;
                return;
            }
            characters = new Int2ObjectOpenHashMap<>(3);
            characters.put(firstId, firstCharacter);
            characters.put(secondId, secondCharacter);
            firstCharacter = secondCharacter = null;
            firstId = secondId = 0;
        }
        characters.put(id, user);
    }

    public boolean deleteCharacter(int objectId, CUser expected) {
        if (expected == null || character(objectId) != expected) return false;
        if (characters != null) {
            characters.remove(objectId);
            if (characters.size() == 1) {
                final var entry = characters.int2ObjectEntrySet().fastIterator().next();
                firstId = entry.getIntKey();
                firstCharacter = entry.getValue();
                characters = null;
            }
        } else {
            if (objectId == firstId) {
                firstCharacter = secondCharacter;
                firstId = secondId;
            }
            secondCharacter = null;
            secondId = 0;
        }
        return true;
    }

    public CUser character(int objectId) {
        if (characters != null) return characters.get(objectId);
        if (objectId == firstId) return firstCharacter;
        return objectId == secondId ? secondCharacter : null;
    }

    public boolean hasCharacters() { return firstCharacter != null || characters != null; }

    public int characterCount() {
        if (characters != null) return characters.size();
        if (secondCharacter != null) return 2;
        return firstCharacter == null ? 0 : 1;
    }

    public CAccount(String login) { this.login = login; }

    /** Called under the CacheD lock. */
    public void changed(int mask) {
        dirty |= mask;
        version++;
    }

    /** Immutable DB write image; later account updates remain in the owner. */
    public static final class Snapshot {
        public final String login;
        public final int accountId;
        public final int mask;
        public final long version;
        public final String ip;
        public final long lastActive;
        public final long lastLogout;
        public final int blessOfAin;
        public final long raidBuffUntil;

        public Snapshot(CAccount owner) {
            this.login = owner.login;
            this.accountId = owner.accountId;
            this.mask = owner.dirty;
            this.version = owner.version;
            this.ip = owner.ip;
            this.lastActive = owner.lastActive;
            this.lastLogout = owner.lastLogout;
            this.blessOfAin = owner.blessOfAin;
            this.raidBuffUntil = owner.raidBuffUntil;
        }
    }

    private static String[] updateStatements() {
        String[] statements = new String[ALL_FIELDS + 1];
        for (int mask = 1; mask < statements.length; mask++) {
            statements[mask] = updateStatement(mask);
        }
        return statements;
    }

    private static String updateStatement(int mask) {
        StringBuilder sql = new StringBuilder(160);
        sql.append("UPDATE accounts SET ");
        if ((mask & CAccount.LAST_ACTIVE) != 0) {
            sql.append("lastactive=?,ip=?,");
        }
        if ((mask & CAccount.LAST_LOGOUT) != 0) {
            sql.append("last_log_out=?,");
        }
        if ((mask & CAccount.BLESS_OF_AIN) != 0) {
            sql.append("bless_of_ain=?,");
        }
        if ((mask & CAccount.RAID_BUFF) != 0) {
            sql.append("raid_buff=?,");
        }
        sql.setLength(sql.length() - 1);
        sql.append(" WHERE login=? AND id=?");
        return sql.toString();
    }

    public static void persist(Snapshot snapshot) throws SQLException {
        int mask = snapshot.mask;
        if (mask == 0) return;
        final String sql = (mask & ~ALL_FIELDS) == 0 ? UPDATE_SQL[mask] : updateStatement(mask);

        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            try (PreparedStatement ps = con.prepareStatement(sql)) {
                int idx = 1;
                if ((mask & CAccount.LAST_ACTIVE) != 0) {
                    ps.setTimestamp(idx++, new Timestamp(snapshot.lastActive));
                    ps.setString(idx++, snapshot.ip);
                }
                if ((mask & CAccount.LAST_LOGOUT) != 0) {
                    ps.setTimestamp(idx++, new Timestamp(snapshot.lastLogout));
                }
                if ((mask & CAccount.BLESS_OF_AIN) != 0) {
                    ps.setInt(idx++, snapshot.blessOfAin);
                }
                if ((mask & CAccount.RAID_BUFF) != 0) {
                    ps.setTimestamp(idx++, new Timestamp(snapshot.raidBuffUntil));
                }
                ps.setString(idx++, snapshot.login);
                ps.setInt(idx, snapshot.accountId);
                if (ps.executeUpdate() != 0) return;
            }

            // With changed-row counts, an unchanged update also returns zero.
            try (PreparedStatement ps = con.prepareStatement(FIND_IDENTITY)) {
                ps.setString(1, snapshot.login);
                ps.setInt(2, snapshot.accountId);
                try (ResultSet rs = ps.executeQuery()) {
                    if (!rs.next()) throw new MissingAccountException(snapshot.accountId);
                }
            }
        }
    }

    public static final class MissingAccountException extends SQLException {
        private static final long serialVersionUID = 1L;

        private MissingAccountException(int accountId) {
            super("Account row no longer exists for ID " + accountId);
        }
    }
}
