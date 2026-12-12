package l1j.server.server.storage.cached;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.Arrays;
import java.util.Objects;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CSetting;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.world.town.CResidenceSettlement;
import l1j.server.server.model.world.town.CTownMembership;

/** CacheD-side character persistence ownership, distinct from L1PcInstance. */
public final class CUser extends CPendingState {
    public final String name;
    public int objectId;
    public long sessionEpoch;
    public int characterReceiptRevision;
    public String accountName;
    public CharacterSnapshot latest;
    // Keep only the last SQL-committed snapshot while this owner is active.
    // It lets unchanged periodic saves skip JDBC entirely (no hash collisions).
    public CharacterSnapshot persisted;

    public CUser(String name) { this.name = name; }

    /** Called under the CacheD lock. */
    public void bind(String login, int id) {
        if (login == null || login.isEmpty() || id <= 0)
            throw new IllegalArgumentException("Character owner");
        if (objectId != 0 && objectId != id)
            throw new IllegalStateException("Character ID changed: " + name);
        if (accountName != null && !accountName.equals(login))
            throw new IllegalStateException("Character account changed: " + name);
        accountName = login;
        objectId = id;
    }

    /** Called under the CacheD lock. */
    public void SetChanged(CharacterSnapshot snapshot) {
        if (objectId != 0 && objectId != snapshot.objectId)
            throw new IllegalStateException("Character ID changed: " + name);
        objectId = snapshot.objectId;
        latest = snapshot;
        version++;
    }
    public static void Save(CharacterSnapshot snapshot) throws SQLException {
        snapshot.write();
    }

    private static final int[] EMPTY_SLOTS = new int[0];

    public static int[] LoadSlots(int charId) throws SQLException {
        final String sql = "SELECT slot_number, item_objid FROM character_slot_items "
                + "WHERE char_id = ? AND slot_number IN (0, 1) ORDER BY slot_number";
        int[] slots = EMPTY_SLOTS;
        int count = 0;

        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement pstm = con.prepareStatement(sql)) {

            pstm.setInt(1, charId);

            try (ResultSet rs = pstm.executeQuery()) {
                while (rs.next()) {
                    if (count == slots.length) {
                        slots = Arrays.copyOf(slots, count == 0 ? 16 : count << 1);
                    }
                    slots[count++] = rs.getInt("slot_number");
                    slots[count++] = rs.getInt("item_objid");
                }
            }
        }
        return count == slots.length ? slots : Arrays.copyOf(slots, count);
    }

    public static void SaveSlots(int charId, int[] ids, int firstSlotCount) throws SQLException {
        SaveSlots(charId, ids, firstSlotCount, 3);
    }

    public static void SaveSlots(int charId, int[] ids, int firstSlotCount, int mask) throws SQLException {
        if (mask < 1 || mask > 3 || firstSlotCount < 0 || firstSlotCount > ids.length
                || (mask == 1 && firstSlotCount != ids.length) || (mask == 2 && firstSlotCount != 0))
            throw new IllegalArgumentException("Invalid character slot snapshot");
        CTransaction.persistEconomy(l1j.server.server.shared.GameRandom.receiptId(), charId, 0,
                new CTransaction.Mutation[] {con -> {
                    CTransaction.requireTransactionalTables(con, "characters", "character_slot_items");
                    try (var owner = con.prepareStatement("SELECT objid FROM characters WHERE objid=? FOR UPDATE")) {
                        owner.setInt(1, charId);
                        try (var row = owner.executeQuery()) {
                            if (!row.next()) throw new SQLException("Character slot owner missing: " + charId);
                        }
                    }
                    DeleteSlots(con, charId, mask);
                    if (ids.length == 0) return;
                    try (var insert = con.prepareStatement(
                            "INSERT INTO character_slot_items (item_objid,char_id,slot_number) VALUES (?,?,?)")) {
                        for (int i = 0; i < ids.length; i++) {
                            insert.setInt(1, ids[i]);
                            insert.setInt(2, charId);
                            insert.setInt(3, i < firstSlotCount ? 0 : 1);
                            insert.addBatch();
                        }
                        insert.executeBatch();
                    }
                }});
    }

    /** Caller holds the character row lock. Delete only existing primary keys:
     * a range DELETE on an empty owner can block another owner's INSERT. */
    public static void DeleteSlots(Connection con, int charId) throws SQLException {
        DeleteSlots(con, charId, 0);
    }

    private static void DeleteSlots(Connection con, int charId, int mask) throws SQLException {
        // Only character deletion (mask 0) may also remove unknown legacy slots.
        final String filter = switch (mask) {
            case 1 -> " AND slot_number=0";
            case 2 -> " AND slot_number=1";
            case 3 -> " AND slot_number IN (0,1)";
            default -> "";
        };
        try (var find = con.prepareStatement("SELECT id FROM character_slot_items WHERE char_id=?" + filter);
             var delete = con.prepareStatement("DELETE FROM character_slot_items WHERE id=? AND char_id=?")) {
            find.setInt(1, charId);
            delete.setInt(2, charId);
            boolean found;
            try (var rows = find.executeQuery()) {
                found = rows.next();
                if (found) {
                    do {
                        delete.setInt(1, rows.getInt(1));
                        delete.addBatch();
                    } while (rows.next());
                }
            }
            if (found) delete.executeBatch();
        }
    }

    /** Store a logout/restart position without relocating the live player. */
    private static void GetSavingPos(L1PcInstance pc, int[] values, int slot) {
        final var zone = CInstantZoneManager.destination(pc.getMapId());
        if (zone != null) {
            final CSetting settings = CSetting.getInstance();
            final long point = zone.GetSavingPos(pc, settings);
            if (point != CSetting.NO_RESTART_POINT) {
                values[slot] = settings.GetRestartX(point);
                values[slot + 1] = settings.GetRestartY(point);
                values[slot + 2] = settings.GetRestartMap(point);
                return;
            }
        }
        values[slot] = pc.getX();
        values[slot + 1] = pc.getY();
        values[slot + 2] = pc.getMapId();
    }

    public static final class CharacterSnapshot {
        public final String name;
        public final String accountName;
        public final int objectId;
        public final long sessionEpoch;
        public final int characterReceiptRevision;
        public final CTownMembership.Snapshot homeTown;
        private final int onlineStatus;
        private final int[] values = new int[57];
        private final String[] strings = new String[5];
        private final Timestamp[] times = new Timestamp[4];

        public CharacterSnapshot(L1PcInstance pc) {
            pc.lockUserState();
            try {
            // A direct CacheD caller must not persist staged stats together
            // with the previous committed HP/MP ledger. Normal autosave skips
            // this state in CDB under the same lock.
            if (pc.rst != null && pc.getReturnStat() != 0)
                throw new IllegalStateException("Character stat reset is not committed: " + pc.getId());
            this.name = pc.getName();
            this.accountName = pc.getAccountName();
            this.objectId = pc.getId();
            this.sessionEpoch = pc.getCacheDSessionEpoch();
            this.onlineStatus = pc.getOnlineStatus();
            int ni = 0, si = 0, ti = 0;
            values[ni++] = pc.getLevel();
            values[ni++] = pc.getHighLevel();
            values[ni++] = pc.getExp();
            values[ni++] = pc.getBaseMaxHp();
            values[ni++] = Math.max(1, pc.getCurrentHp());
            values[ni++] = pc.getBaseMaxMp();
            values[ni++] = pc.getCurrentMp();
            values[ni++] = pc.getAc();
            values[ni++] = pc.GetStatStr();
            values[ni++] = pc.GetOriginalStatStr();
            values[ni++] = pc.GetStatCon();
            values[ni++] = pc.GetOriginalStatCon();
            values[ni++] = pc.GetStatDex();
            values[ni++] = pc.GetOriginalStatDex();
            values[ni++] = pc.GetStatCha();
            values[ni++] = pc.GetOriginalStatCha();
            values[ni++] = pc.GetStatInt();
            values[ni++] = pc.GetOriginalStatInt();
            values[ni++] = pc.GetStatWis();
            values[ni++] = pc.GetOriginalStatWis();
            values[ni++] = pc.getCurrentWeapon();
            values[ni++] = pc.getClassId();
            values[ni++] = pc.get_sex();
            values[ni++] = pc.getType();
            values[ni++] = pc.getHeading();
            GetSavingPos(pc, values, ni);
            ni += 3;
            values[ni++] = pc.get_food();
            values[ni++] = pc.getLawful();
            strings[si++] = pc.getTitle();
            values[ni++] = pc.getClanid();
            strings[si++] = pc.getClanname();
            values[ni++] = pc.getClanRank();
            strings[si++] = pc.getClanMemberNotes();
            values[ni++] = pc.getBonusStats();
            values[ni++] = pc.getElixirStats();
            values[ni++] = pc.getElfAttr();
            values[ni++] = pc.get_PKcount();
            values[ni++] = pc.getExpRes();
            values[ni++] = pc.getPartnerId();
            values[ni++] = pc.getAccessLevel();
            values[ni++] = onlineStatus;
            homeTown = pc.captureHomeTown();
            values[ni++] = (pc.isBanned()) ? 1 : 0;
            long karma = pc.captureKarmaForSave();
            characterReceiptRevision = (int) (karma >>> 32);
            values[ni++] = (int) karma;
            times[ti++] = copyStamp(pc.getLastPk());
            times[ti++] = copyStamp(pc.getDeleteTime());
            values[ni++] = pc.getReturnStat();
            values[ni++] = pc.getSealScrollTime();
            values[ni++] = pc.getSealScrollCount();
            values[ni++] = pc.getAinState();
            values[ni++] = pc.getSurvivalGauge();
            values[ni++] = pc.getMark_count();
            values[ni++] = pc.getAge();
            values[ni++] = pc.getBcol_y();
            values[ni++] = pc.getBcol_m();
            values[ni++] = pc.getBcol_l();
            values[ni++] = pc.getBcol_h();
            values[ni++] = pc.getLevel_q();
            times[ti++] = copyStamp(pc.getTamTime());
            values[ni++] = pc.get_SpecialSize();
            strings[si++] = pc.getFishingShopBuyTime_1() == 0 ? null : new Timestamp(pc.getFishingShopBuyTime_1()).toString();
            values[ni++] = pc.getSlotNumber();
            values[ni++] = pc.getElfAttrInitCount();
            times[ti++] = copyStamp(pc.getLastTopBless());
            strings[si++] = pc.encodeHpMpGrowth();
            } finally { pc.unlockUserState(); }
        }

        /** Compare the exact SQL-bound values, including session ownership. */
        public boolean sameData(CharacterSnapshot other) {
            return other != null
                    && objectId == other.objectId
                    && Objects.equals(accountName, other.accountName)
                    && sessionEpoch == other.sessionEpoch
                    && characterReceiptRevision == other.characterReceiptRevision
                    && onlineStatus == other.onlineStatus
                    && homeTown.equals(other.homeTown)
                    && java.util.Arrays.equals(values, other.values)
                    && java.util.Arrays.equals(strings, other.strings)
                    && java.util.Arrays.equals(times, other.times);
        }

        private static Timestamp copyStamp(Timestamp timestamp) {
            return timestamp == null ? null : (Timestamp) timestamp.clone();
        }

        private void write() throws SQLException {
            CResidenceSettlement.lockPersistence();
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement(CHARACTER_STORE_SQL)) {
                int index = 0, ni = 0, si = 0, ti = 0;
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setString(++index, strings[si++]);
                ps.setInt(++index, values[ni++]);
                ps.setString(++index, strings[si++]);
                ps.setInt(++index, values[ni++]);
                ps.setString(++index, strings[si++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setShort(++index, (short) values[ni++]);
                ps.setInt(++index, values[ni++]);
                long period = CResidenceSettlement.period();
                boolean unsettled = CResidenceSettlement.isMembershipSettlementUncertain();
                ps.setBoolean(++index, unsettled);
                ps.setInt(++index, homeTown.townIdFor(period));
                ps.setBoolean(++index, unsettled);
                ps.setInt(++index, homeTown.contributionFor(period));
                ps.setBoolean(++index, values[ni++] != 0);
                ps.setInt(++index, values[ni++]);
                ps.setTimestamp(++index, times[ti++]);
                ps.setTimestamp(++index, times[ti++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, onlineStatus);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setTimestamp(++index, times[ti++]);
                ps.setInt(++index, values[ni++]);
                ps.setString(++index, strings[si++]);
                ps.setInt(++index, values[ni++]);
                ps.setInt(++index, values[ni++]);
                ps.setTimestamp(++index, times[ti++]);
                ps.setString(++index, strings[si++]);
                ps.setInt(++index, objectId);
                if (ps.executeUpdate() == 0) {
                    try (PreparedStatement exists = con.prepareStatement(
                            "SELECT 1 FROM characters WHERE objid=? LIMIT 1")) {
                        exists.setInt(1, objectId);
                        try (ResultSet rs = exists.executeQuery()) {
                            if (!rs.next()) {
                                throw new SQLException("Character save target missing: " + name + " (" + objectId + ")");
                            }
                        }
                    }
                }
            } finally {
                CResidenceSettlement.unlockPersistence();
            }
        }
    }

    private static final String CHARACTER_STORE_SQL = "UPDATE characters SET level=?, HighLevel=?, Exp=?, MaxHp=?"
				+ ", CurHp=?, MaxMp=?, CurMp=?, Ac=?, Str=?, BaseStr=?, Con=?, BaseCon=?, Dex=?, BaseDex=?"
				+ ", Cha=?, BaseCha=?, Intel=?, BaseIntel=?, Wis=?, BaseWis=?, Status=?, Class=?, Sex=?, Type=?"
				+ ", Heading=?, LocX=?, LocY=?, MapID=?, Food=?, Lawful=?, Title=?, ClanID=?, Clanname=?, ClanRank=?"
				+ ", notes=?, BonusStatus=?, ElixirStatus=?, ElfAttr=?, PKcount=?, ExpRes=?, PartnerID=?, AccessLevel=?"
				+ ", OnlineStatus=?, HomeTownID=IF(?,HomeTownID,?), Contribution=IF(?,Contribution,?), Banned=?, Karma=?, LastPk=?"
				+ ", DeleteTime=?, ReturnStat=?, sealScrollTime=?, sealScrollCount=?, lastLogoutTime = IF(? = 0, NOW(), lastLogoutTime)"
				+ ", AinState=?, SurvivalGauge=?"
				+ ", Mark_Count=?, Age=?, col_y=?, col_m=?, col_l=?, col_h=?, level_q=?,"
				+ " TamEndTime=?, SpecialSize=?, FishingShopBuyTime_1=?, slot_number=?, elf_attrinit_count=?, last_topBless=?, hp_mp_growth=? WHERE objid=?";
}
