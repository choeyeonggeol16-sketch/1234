package l1j.server.server.model.inventory.warehouse;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItemList;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.logd.CLogD.WarehouseType;
import l1j.server.server.logd.CLogD;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CTransaction;
import l1j.server.server.templates.L1Item;
import l1j.server.server.utils.SQLUtil;

public abstract class Warehouse extends CWorldObject {
	private static final long serialVersionUID = 1L;
	
	protected final CItemList _items = new CItemList();
    private final List<L1ItemInstance> readOnlyItems = Collections.unmodifiableList(_items);
	private final String name;
    // An evicted warehouse must never accept writes from a caller retaining
    // an old reference. No extra registry, worker, or per-operation allocation.
    private volatile boolean retired;
    // Protected by this warehouse's mutation monitor. Negative means release requested.
    volatile long cacheSessionLease;
    private volatile boolean itemsLoaded;
    // Nonzero until the original request has completed on its CIO owner.
    private volatile long pendingLoad;

    protected final void assertWarehouseActive() {
        if (retired) throw new IllegalStateException("Warehouse reference retired: " + name);
    }

    final boolean isRetired() { return retired; }

    // Caller already owns this warehouse's mutation monitor.
    final void retireWarehouse() {
        assert Thread.holdsLock(this);
        assertWarehouseActive();
        itemsLoaded = false;
        pendingLoad = 0L;
        clearItemsLocked();
        retired = true;
    }

	public Warehouse(String n) {
		super();
		name = n;
        // All warehouse inventories start cold, including shared pledge vaults.
	}
	
	public String getName() {
		return name;
	}

    /** An empty, successfully loaded warehouse is distinct from an unloaded one. */
    public final boolean ItemsLoaded() {
        return !retired && itemsLoaded && pendingLoad == 0L;
    }

    public final boolean ItemsLoaded(long lease) {
        return lease > 0L && cacheSessionLease == lease && ItemsLoaded();
    }

    protected final void assertWarehouseLoaded() {
        assertWarehouseActive();
        if (!ItemsLoaded()) throw new IllegalStateException("Warehouse items not loaded: " + getName());
    }

    /** Preserve the existing session lease and reconnect refresh policy, without SELECT. */
    public final synchronized void prepareLazySession(long lease) {
        assertWarehouseActive();
        if (lease <= 0L || (cacheSessionLease != 0L && cacheSessionLease != lease))
            throw new IllegalStateException("Stale warehouse login lease");
        if (CacheD.getInstance().hasPendingOwnerApply(transferOrderKey()))
            throw new IllegalStateException("Warehouse login has pending writes: " + getName());
        cacheSessionLease = lease;
        itemsLoaded = false;
        pendingLoad = 0L;
        clearItemsLocked();
    }

    // Shared pledge loads use lease 0; personal loads remain session-bound.
    private boolean lazyOwnerMatches(long lease) {
        return this instanceof ClanWarehouse ? lease == 0L
                : lease > 0L && cacheSessionLease == lease;
    }

    final boolean hasPendingLazyLoad() { return pendingLoad != 0L; }

    public final synchronized void cancelClanLazyLoadAfterRemoval(l1j.server.server.model.L1Clan clan) {
        if (!(this instanceof ClanWarehouse) || clan == null || !getName().equals(clan.getClanName())
                || CWorld.getInstance().getClan(clan.getClanId()) == clan)
            throw new IllegalStateException("Cannot cancel a live pledge warehouse: " + getName());
        pendingLoad = 0L;
    }

    // Caller holds the pledge warehouse monitor and the CacheD idle fence.
    final void unloadClanSnapshot() {
        assert Thread.holdsLock(this);
        if (!(this instanceof ClanWarehouse) || retired || pendingLoad != 0L)
            throw new IllegalStateException("Unsafe pledge warehouse eviction: " + name);
        itemsLoaded = false;
        clearItemsLocked();
    }

    // Existing warehouse monitor protects the cold admission, never JDBC.
    // -1 = ready, 0 = stale, positive = the actual in-flight ticket.
    // Equality with the candidate means this caller admitted the single SELECT.
    final long beginLazyLoad(long lease, long ticket) {
        final long pending = pendingLoad;
        if (pending != 0L && isLazyLoadCurrent(lease, pending)) return pending;
        synchronized (this) {
            if (retired || !lazyOwnerMatches(lease) || ticket <= 0L) return 0L;
            if (pendingLoad != 0L) return pendingLoad;
            if (itemsLoaded) return -1L;
            pendingLoad = ticket;
            return ticket;
        }
    }

    final boolean isLazyLoadCurrent(long lease, long ticket) {
        return !retired && lazyOwnerMatches(lease)
                && ticket > 0L && pendingLoad == ticket;
    }

    final synchronized boolean finishLazyLoad(long ticket) {
        if (ticket <= 0L || pendingLoad != ticket) return false;
        pendingLoad = 0L;
        return true;
    }

    /** Runs inside the existing ordered CacheD job before releasing its lane. */
    final synchronized boolean installLazySnapshot(long lease, long ticket,
            L1PcInstance pc, CUserSocket session, int stamp, List<L1ItemInstance> loaded) throws SQLException {
        if (!isLazyLoadCurrent(lease, ticket)
                || !WarehouseManager.currentSession(pc, session, stamp, lease)) return false;
        installLoadedSnapshot(loaded);
        return true;
    }

    /** Detached SQL; no warehouse/session monitor is held across the SELECT. */
    final List<L1ItemInstance> readLazySnapshot() throws SQLException {
        final int type;
        if (this instanceof PrivateWarehouse) type = PRIVATE_ROWS;
        else if (this instanceof ClanWarehouse) type = CLAN_ROWS;
        else if (this instanceof ElfWarehouse) type = ELF_ROWS;
        else if (this instanceof SpecialWarehouse) type = SPECIAL_ROWS;
        else if (this instanceof SupplementaryService) type = SUPPLEMENT_ROWS;
        else if (this instanceof CPackageWareHouse) type = PACKAGE_ROWS;
        else throw new IllegalStateException("Unsupported lazy warehouse: " + getClass().getName());
        final String sql = l1j.server.server.model.character.companion.instance.CPetDB.itemCardSelect(ROW_TABLE[type], OWNER_COLUMN[type]);
        try (Connection con = DatabaseFactory.getInstance().getConnection();
                PreparedStatement query = con.prepareStatement(sql)) {
            query.setString(1, getName());
            try (ResultSet rows = query.executeQuery()) {
                return switch (type) {
                    case PRIVATE_ROWS -> PrivateWarehouse.readDetachedSnapshot(rows);
                    case CLAN_ROWS -> ClanWarehouse.readDetachedSnapshot(rows);
                    case ELF_ROWS -> ElfWarehouse.readDetachedSnapshot(rows);
                    case SPECIAL_ROWS -> SpecialWarehouse.readDetachedSnapshot(rows);
                    case SUPPLEMENT_ROWS -> SupplementaryService.readDetachedSnapshot(rows);
                    case PACKAGE_ROWS -> CPackageWareHouse.readDetachedSnapshot(rows);
                    default -> throw new AssertionError("Invalid lazy warehouse type");
                };
            }
        }
    }

    // Keep the four existing CacheD SQL workers; no warehouse JDBC work runs
    // on the game/IO completion thread. All table names below are constants.
    protected static final int PRIVATE_ROWS = 0;
    protected static final int CLAN_ROWS = 1;
    protected static final int ELF_ROWS = 2;
    protected static final int SPECIAL_ROWS = 3;
    protected static final int SUPPLEMENT_ROWS = 4;
    protected static final int PACKAGE_ROWS = 5;

    private static final String[] ROW_TABLE = {
        "character_warehouse", "clan_warehouse", "character_elf_warehouse",
        "character_special_warehouse", "character_supplementary_service", "character_package_warehouse"
    };
    private static final String[] OWNER_COLUMN = {
        "account_name", "clan_name", "account_name", "char_name", "account_name", "account_name"
    };
    private static final String[] INSERT_SQL = {
        "",
        "INSERT INTO clan_warehouse SET id=?,clan_name=?,item_id=?,item_name=?,count=?,is_equipped=0,enchantlvl=?,is_id=?,durability=?,charge_count=?,remaining_time=?,last_used=?,attr_enchantlvl=?,special_enchant=?,package=?,bless_level=?,bless_level2=?,item_level=?,Hotel_Town=?,end_time=?",
        "INSERT INTO character_elf_warehouse SET id=?,account_name=?,item_id=?,item_name=?,count=?,is_equipped=0,enchantlvl=?,is_id=?,durability=?,charge_count=?,remaining_time=?,last_used=?,attr_enchantlvl=?,bless=?,special_enchant=?,bless_level=?,bless_level2=?,item_level=?,Hotel_Town=?,end_time=?",
        "INSERT INTO character_special_warehouse SET id=?,char_name=?,item_id=?,item_name=?,count=?,is_equipped=0,enchantlvl=?,is_id=?,durability=?,charge_count=?,remaining_time=?,last_used=?,attr_enchantlvl=?,bless=?,special_enchant=?,package=?,bless_level=?,bless_level2=?,item_level=?,Hotel_Town=?,end_time=?",
        "INSERT INTO character_supplementary_service SET id=?,account_name=?,item_id=?,item_name=?,count=?,is_equipped=0,enchantlvl=?,is_id=?,durability=?,charge_count=?,remaining_time=?,last_used=?,attr_enchantlvl=?,bless=?,special_enchant=?,package=?,bless_level2=?",
        "INSERT INTO character_package_warehouse SET id=?,account_name=?,item_id=?,item_name=?,count=?,is_equipped=0,enchantlvl=?,is_id=?,durability=?,charge_count=?,remaining_time=?,last_used=?,attr_enchantlvl=?,special_enchant=?,bless_level=?,bless_level2=?,item_level=?,Hotel_Town=?,end_time=?"
    };

    private static final class WarehouseRow {
        final String owner, itemName, hotel;
        final int id, itemId, count, enchant, identified, durability, charge, remaining;
        final int attr, bless, special, pack, blessLevel, blessQuality, itemLevel;
        final ItemTime lastUsed, endTime;

        WarehouseRow(String owner, L1ItemInstance item) {
            this.owner = Objects.requireNonNull(owner, "warehouse owner");
            id = item.getId();
            itemId = item.getItemId();
            itemName = item.getName();
            count = item.getCount();
            enchant = item.getEnchantLevel();
            identified = item.isIdentified() ? 1 : 0;
            durability = item.get_durability();
            charge = item.getChargeCount();
            remaining = item.getRemainingTime();
            attr = item.getAttrEnchantLevel();
            bless = item.getBless();
            special = item.getSpecialEnchant();
            pack = item.isPackage() ? 1 : 0;
            blessLevel = item.get_bless_level();
            blessQuality = item.get_bless_level2();
            itemLevel = item.get_item_level();
            hotel = item.getHotel_Town();
            lastUsed = item.GetLastUsedValue();
            endTime = item.GetEndTimeValue();
        }
    }

    private int persistenceKey(int type) {
        // Account warehouses share the account FIFO with private warehouse.
        // Clan and special-owner namespaces are independent of account names.
        return CacheD.accountOrderKey(type == CLAN_ROWS ? "clan:" + getName()
                : type == SPECIAL_ROWS ? "special:" + getName() : getName());
    }

    public final int transferOrderKey() {
        if (this instanceof PrivateWarehouse) return CacheD.accountOrderKey(getName());
        if (this instanceof ClanWarehouse) return persistenceKey(CLAN_ROWS);
        if (this instanceof ElfWarehouse) return persistenceKey(ELF_ROWS);
        if (this instanceof SpecialWarehouse) return persistenceKey(SPECIAL_ROWS);
        if (this instanceof SupplementaryService) return persistenceKey(SUPPLEMENT_ROWS);
        if (this instanceof CPackageWareHouse) return persistenceKey(PACKAGE_ROWS);
        throw new IllegalStateException("Unsupported warehouse type: " + getClass().getName());
    }

    /** Read detached rows only. The kind selects the existing schema and construction policy. */
    static List<L1ItemInstance> readWarehouseRows(ResultSet rows, int type) throws SQLException {
        final WarehouseOptionColumns optionColumns = WarehouseOptionColumns.read(rows);
        final boolean clan = type == CLAN_ROWS;
        final boolean packaged = type == PACKAGE_ROWS;
        final boolean elf = type == ELF_ROWS;
        final boolean supplementary = type == SUPPLEMENT_ROWS;
        final boolean shortCountCheck = clan || supplementary;
        final boolean legacyRowError = elf || type == SPECIAL_ROWS;
        final List<L1ItemInstance> loaded = new ArrayList<>();
        while (rows.next()) {
            final L1ItemInstance item;
            final int objectId;
            final L1Item template;
            if (packaged) {
                objectId = rows.getInt("id");
                final int count = rows.getInt("count");
                template = CObjectDB.GetItem(rows.getInt("item_id"));
                if (template == null || count <= 0) throw new SQLException("Invalid package item: " + objectId);
                item = new L1ItemInstance(template, count);
                item.setId(objectId);
            } else {
                item = new L1ItemInstance();
                objectId = rows.getInt("id");
                item.setId(objectId);
                template = CObjectDB.GetItem(rows.getInt("item_id"));
                if (template == null) throw new SQLException(legacyRowError
                        ? "Missing item template id=" + objectId : "Warehouse item template missing: " + objectId);
                item.setItem(template);
                item.setCount(rows.getInt("count"));
                if (shortCountCheck && item.getCount() <= 0)
                    throw new SQLException("Invalid warehouse count: " + objectId);
                item.setEquipped(false);
            }
            item.setEnchantLevel(rows.getInt("enchantlvl"));
            item.setIdentified(rows.getInt("is_id") != 0);
            item.set_durability(rows.getInt("durability"));
            item.setChargeCount(rows.getInt("charge_count"));
            item.setRemainingTime(rows.getInt("remaining_time"));
            item.setLastUsed(rows.getTimestamp("last_used"));
            if (clan) item.setBless(item.getItem().getBless());
            else if (packaged) item.setBless(template.getBless());
            item.setAttrEnchantLevel(rows.getInt("attr_enchantlvl"));
            item.setSpecialEnchant(rows.getInt("special_enchant"));
            if (!elf && !packaged) item.setPackage(rows.getInt("package") != 0);
            if (!clan && !packaged) item.setBless(rows.getInt("bless"));
            if (!supplementary) item.set_bless_level(packaged
                    ? optionColumns.readBlessingLevel(rows) : rows.getInt("bless_level"));
            item.set_bless_level2(optionColumns.readBlessingQuality(rows));
            if (!supplementary) {
                item.set_item_level(packaged ? optionColumns.readItemLevel(rows) : rows.getInt("item_level"));
                item.setHotel_Town(rows.getString("Hotel_Town"));
                item.setEndTime(rows.getTimestamp("end_time"));
            }
            if (!packaged && !shortCountCheck && item.getCount() <= 0)
                throw new SQLException(legacyRowError
                        ? "Invalid warehouse row id=" + objectId : "Invalid warehouse amount: " + objectId);
            // Keep every persisted row, including duplicate ADENA stacks, until normal withdrawal.
            l1j.server.server.model.character.companion.instance.CPetDB.readItemCard(rows, item);
            loaded.add(item);
        }
        return loaded;
    }

    protected record WarehouseOptionColumns(int blessingLevel, int blessingQuality, int itemLevel) {
        public static WarehouseOptionColumns read(ResultSet rows) throws SQLException {
            final ResultSetMetaData metadata = rows.getMetaData();
            int blessingLevel = 0;
            int blessingQuality = 0;
            int itemLevel = 0;
            for (int index = 1, count = metadata.getColumnCount(); index <= count; index++) {
                final String label = metadata.getColumnLabel(index);
                if ("bless_level".equalsIgnoreCase(label)) blessingLevel = index;
                else if ("bless_level2".equalsIgnoreCase(label)) blessingQuality = index;
                else if ("item_level".equalsIgnoreCase(label)) itemLevel = index;
            }
            return new WarehouseOptionColumns(blessingLevel, blessingQuality, itemLevel);
        }

        public int readBlessingLevel(ResultSet rows) throws SQLException { return readInt(rows, blessingLevel); }
        public int readBlessingQuality(ResultSet rows) throws SQLException { return readInt(rows, blessingQuality); }
        public int readItemLevel(ResultSet rows) throws SQLException { return readInt(rows, itemLevel); }

        private static int readInt(ResultSet rows, int column) throws SQLException {
            return column == 0 ? 0 : rows.getInt(column);
        }
    }

    protected final void assertWarehouseReadsCurrent(int type) {
        assertWarehouseActive();
        // Never reload an older DB snapshot while asynchronous writes are pending.
        // This is a non-waiting boundary: callers must retry after persistence.
        if (!CacheD.getInstance().flushDbOwner(persistenceKey(type), 0L)) {
            throw new IllegalStateException("Warehouse writes pending: " + getName());
        }
    }

    protected final void submitWarehouseInsert(int type, L1ItemInstance item) {
        assertWarehouseLoaded();
        if (item == null || item.getId() <= 0 || item.getCount() <= 0) {
            throw new IllegalArgumentException("Invalid warehouse item");
        }
        final WarehouseRow row = new WarehouseRow(getName(), item);
        if (CacheD.stageWarehouseMoveSql(con -> insertWarehouseRow(con, type, row))) return;
        CacheD.getInstance().submitDbJobRetryOrdered(persistenceKey(type), () -> insertWarehouseRow(type, row));
    }

    protected final void submitWarehouseUpdate(int type, L1ItemInstance item) {
        assertWarehouseLoaded();
        if (item == null || item.getId() <= 0 || item.getCount() <= 0) {
            throw new IllegalArgumentException("Invalid warehouse quantity");
        }
        final String owner = getName();
        final int id = item.getId(), count = item.getCount();
        final int itemId = item.getItemId();
        final int previousCount = CacheD.warehouseMoveOriginalCount(id);
        if (CacheD.stageWarehouseMoveSql(con -> updateWarehouseMove(con, type, owner, id, itemId, previousCount, count))) return;
        CacheD.getInstance().submitDbJobRetryOrdered(persistenceKey(type), () -> {
            String sql = "UPDATE " + ROW_TABLE[type] + " SET count=? WHERE id=? AND " + OWNER_COLUMN[type] + "=?";
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement(sql)) {
                ps.setInt(1, count);
                ps.setInt(2, id);
                ps.setString(3, owner);
                if (ps.executeUpdate() == 0) {
                    try (PreparedStatement check = con.prepareStatement("SELECT count FROM " + ROW_TABLE[type]
                            + " WHERE id=? AND " + OWNER_COLUMN[type] + "=?")) {
                        check.setInt(1, id);
                        check.setString(2, owner);
                        try (ResultSet rs = check.executeQuery()) {
                            if (!rs.next() || rs.getInt(1) != count) {
                                throw new SQLException("Warehouse UPDATE row missing or stale id=" + id);
                            }
                        }
                    }
                }
            } catch (SQLException ex) {
                throw new IllegalStateException("Warehouse UPDATE: " + ROW_TABLE[type] + " id=" + id, ex);
            }
        });
    }

    protected final void submitWarehouseDelete(int type, L1ItemInstance item) {
        assertWarehouseLoaded();
        if (item == null || item.getId() <= 0) throw new IllegalArgumentException("Invalid warehouse item");
        final String owner = getName();
        final int id = item.getId();
        final int itemId = item.getItemId();
        final int previousCount = CacheD.warehouseMoveOriginalCount(id);
        if (CacheD.stageWarehouseMoveSql(con -> deleteWarehouseMove(con, type, owner, id, itemId, previousCount))) return;
        CacheD.getInstance().submitDbJobRetryOrdered(persistenceKey(type), () -> {
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement("DELETE FROM " + ROW_TABLE[type]
                         + " WHERE id=? AND " + OWNER_COLUMN[type] + "=?")) {
                ps.setInt(1, id);
                ps.setString(2, owner);
                if (ps.executeUpdate() == 0) {
                    try (PreparedStatement check = con.prepareStatement(
                            "SELECT " + OWNER_COLUMN[type] + " FROM " + ROW_TABLE[type] + " WHERE id=?")) {
                        check.setInt(1, id);
                        try (ResultSet rs = check.executeQuery()) {
                            if (rs.next()) throw new SQLException("Warehouse DELETE owner mismatch id=" + id);
                        }
                    }
                }
            } catch (SQLException ex) {
                throw new IllegalStateException("Warehouse DELETE: " + ROW_TABLE[type] + " id=" + id, ex);
            }
        });
    }

    protected final void submitWarehouseDeleteAll(int type) {
        assertWarehouseActive();
        final String owner = getName();
        CacheD.getInstance().submitDbJobRetryOrdered(persistenceKey(type), () -> {
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement("DELETE FROM " + ROW_TABLE[type]
                         + " WHERE " + OWNER_COLUMN[type] + "=?")) {
                ps.setString(1, owner);
                ps.executeUpdate();
            } catch (SQLException ex) {
                throw new IllegalStateException("Warehouse DELETE ALL: " + ROW_TABLE[type]
                        + " owner=" + owner, ex);
            }
        });
    }

    // Transfer-only operations never obtain their own connection. Source and
    // destination run under CTransaction.persistWarehouseMove() on ONE MySQL tx.
    private static void insertWarehouseRow(Connection con, int type, WarehouseRow row)
            throws SQLException {
        try (PreparedStatement ps = con.prepareStatement(INSERT_SQL[type])) {
            int p = 0;
            ps.setInt(++p, row.id);
            ps.setString(++p, row.owner);
            ps.setInt(++p, row.itemId);
            ps.setString(++p, row.itemName);
            ps.setInt(++p, row.count);
            ps.setInt(++p, row.enchant);
            ps.setInt(++p, row.identified);
            ps.setInt(++p, row.durability);
            ps.setInt(++p, row.charge);
            ps.setInt(++p, row.remaining);
            ps.setTimestamp(++p, ItemTime.toTimestamp(row.lastUsed));
            ps.setInt(++p, row.attr);
            if (type != CLAN_ROWS && type != PACKAGE_ROWS) ps.setInt(++p, row.bless);
            ps.setInt(++p, row.special);
            if (type != ELF_ROWS && type != PACKAGE_ROWS) ps.setInt(++p, row.pack);
            if (type != SUPPLEMENT_ROWS) ps.setInt(++p, row.blessLevel);
            ps.setInt(++p, row.blessQuality);
            if (type != SUPPLEMENT_ROWS) {
                ps.setInt(++p, row.itemLevel);
                ps.setString(++p, row.hotel);
                ps.setTimestamp(++p, ItemTime.toTimestamp(row.endTime));
            }
            if (ps.executeUpdate() != 1)
                throw new SQLException("Warehouse transfer INSERT failed id=" + row.id);
        }
    }

    static void updateWarehouseMove(Connection con, int type, String owner,
                                    int id, int itemId, int before, int count) throws SQLException {
        if (before <= 0) throw new SQLException("Missing warehouse original count: " + id);
        try (PreparedStatement ps = con.prepareStatement(
                "UPDATE " + ROW_TABLE[type] + " SET count=? WHERE id=? AND " + OWNER_COLUMN[type]
                + "=? AND item_id=? AND count=?")) {
            ps.setInt(1, count);
            ps.setInt(2, id);
            ps.setString(3, owner);
            ps.setInt(4, itemId);
            ps.setInt(5, before);
            if (ps.executeUpdate() != 1)
                throw new SQLException("Warehouse move count/owner changed: " + id);
        }
    }

    static void deleteWarehouseMove(Connection con, int type, String owner,
                                    int id, int itemId, int before) throws SQLException {
        if (before <= 0) throw new SQLException("Missing warehouse original count: " + id);
        try (PreparedStatement ps = con.prepareStatement(
                "DELETE FROM " + ROW_TABLE[type] + " WHERE id=? AND " + OWNER_COLUMN[type]
                + "=? AND item_id=? AND count=?")) {
            ps.setInt(1, id);
            ps.setString(2, owner);
            ps.setInt(3, itemId);
            ps.setInt(4, before);
            if (ps.executeUpdate() != 1)
                throw new SQLException("Warehouse move delete not applied: " + id);
        }
    }

    private static void insertWarehouseRow(int type, WarehouseRow row) {
        try (Connection con = DatabaseFactory.getInstance().getConnection()) {
            insertWarehouseRow(con, type, row);
        } catch (SQLException ex) {
            // An uncertain INSERT completion can leave the row committed.
            // Only acknowledge a retry when all stored columns match exactly.
            try (Connection con = DatabaseFactory.getInstance().getConnection();
                 PreparedStatement ps = con.prepareStatement("SELECT * FROM " + ROW_TABLE[type] + " WHERE id=?")) {
                ps.setInt(1, row.id);
                try (ResultSet rs = ps.executeQuery()) {
                    if (rs.next() && row.owner.equals(rs.getString(OWNER_COLUMN[type]))
                            && row.itemId == rs.getInt("item_id")
                            && Objects.equals(row.itemName, rs.getString("item_name"))
                            && row.count == rs.getInt("count")
                            && row.enchant == rs.getInt("enchantlvl")
                            && row.identified == rs.getInt("is_id")
                            && row.durability == rs.getInt("durability")
                            && row.charge == rs.getInt("charge_count")
                            && row.remaining == rs.getInt("remaining_time")
                            && row.attr == rs.getInt("attr_enchantlvl")
                            && (type == CLAN_ROWS || type == PACKAGE_ROWS || row.bless == rs.getInt("bless"))
                            && row.special == rs.getInt("special_enchant")
                            && (type == ELF_ROWS || type == PACKAGE_ROWS || row.pack == rs.getInt("package"))
                            && (type == SUPPLEMENT_ROWS || row.blessLevel == rs.getInt("bless_level"))
                            && row.blessQuality == rs.getInt("bless_level2")
                            && (type == SUPPLEMENT_ROWS || (row.itemLevel == rs.getInt("item_level")
                                && Objects.equals(row.hotel, rs.getString("Hotel_Town"))))) {
                        int endIndex = type == SUPPLEMENT_ROWS ? 0 : rs.findColumn("end_time");
                        CTransaction.verifyItemTimeValues(ps, rs, row.id, rs.findColumn("last_used"),
                                row.lastUsed, endIndex, row.endTime);
                        return;
                    }
                }
            } catch (SQLException checkFailed) {
                ex.addSuppressed(checkFailed);
            }
            throw new IllegalStateException("Warehouse INSERT unresolved: " + ROW_TABLE[type] + " id=" + row.id, ex);
        }
    }

    public static L1ItemInstance transferCopy(L1ItemInstance source, int id, int count, int charge) {
        if (source == null || id <= 0 || count <= 0) throw new IllegalArgumentException("Transfer snapshot");
        return source.CopyDetachedImage(id, count, charge);
    }

    // A split transfer needs a reserved ID, not a visible world object. The
    // world registration happens only after durable SQL and successful replay.
    public static L1ItemInstance allocateDetachedTransfer(L1ItemInstance source, int count) {
        return transferCopy(source, IdFactory.getInstance().nextId(), count, source.getChargeCount());
    }

    /** Keep the original actor until the owner has applied and acknowledged
     * this receipt. A failed replay retains its gate for reconciliation. */
    public static void replayCommittedMove(L1PcInstance pc, int stamp, int token,
            CacheD.WarehouseMove move, Runnable replay) {
        CIOThreadCallback.getInstance().completeWarehouseMove(pc, stamp, replay, failure -> {
            move.finishOwnerApply(failure);
            if (failure == null) pc.endItemTransfer(token);
        });
    }

    public static void recordCommittedMove(l1j.server.server.model.Instance.L1PcInstance pc,
                                           Warehouse target, boolean deposit,
                                           L1ItemInstance source, int count) {
        final WarehouseType type = target instanceof PrivateWarehouse ? WarehouseType.Private
                : target instanceof ClanWarehouse ? WarehouseType.Clan
                : target instanceof ElfWarehouse ? WarehouseType.Elf
                : target instanceof SupplementaryService ? WarehouseType.Private : null;
        if (type != null) {
            try { CLogD.getInstance().addWarehouse(type, deposit, pc, source, count); }
            catch (RuntimeException loggingFailure) {
                java.util.logging.Logger.getLogger(Warehouse.class.getName())
                        .log(java.util.logging.Level.WARNING, "Warehouse committed audit log failed", loggingFailure);
            }
        }
    }

    public static L1ItemInstance characterTransferCopy(L1ItemInstance source,
            int id, int count, int charge) {
        L1ItemInstance row = transferCopy(source, id, count, charge);
        if (row.get_bless_level() > 0) row.setBless(0);
        return row;
    }

    public final void prepareTransferDelete(L1ItemInstance source) {
        assertWarehouseActive();
        if (source == null || GetByServerID(source.getId()) != source)
            throw new IllegalStateException("Warehouse move stale source");
        if (this instanceof PrivateWarehouse) {
            ((PrivateWarehouse) this).preparePrivateTransferDelete(source);
        } else if (this instanceof ClanWarehouse) {
            submitWarehouseDelete(CLAN_ROWS, source);
        } else if (this instanceof ElfWarehouse) {
            submitWarehouseDelete(ELF_ROWS, source);
        } else if (this instanceof SpecialWarehouse) {
            submitWarehouseDelete(SPECIAL_ROWS, source);
        } else if (this instanceof SupplementaryService) {
            submitWarehouseDelete(SUPPLEMENT_ROWS, source);
        } else if (this instanceof CPackageWareHouse) {
            submitWarehouseDelete(PACKAGE_ROWS, source);
        } else throw new IllegalStateException("Unsupported warehouse");
    }

    public final void requireWithdrawalTable(CacheD.WarehouseMove move) {
        if (this instanceof CPackageWareHouse)
            move.stageWarehouseSql(con -> CTransaction.requireTransactionalTables(con, ROW_TABLE[PACKAGE_ROWS]));
    }

    /** Publish a validated snapshot once; reconnect must not append duplicate IDs. */
    public final synchronized void installLoadedSnapshot(List<L1ItemInstance> loaded) throws SQLException {
        assertWarehouseActive();
        java.util.HashSet<Integer> ids = new java.util.HashSet<>();
        for (L1ItemInstance item : loaded) {
            if (item == null || item.getId() <= 0 || item.getCount() <= 0
                    || !ids.add(item.getId()))
                throw new SQLException("Invalid or duplicate warehouse snapshot: " + getName());
        }
        // A login SELECT itself owns a DB lane. Reject only atomic transfers
        // awaiting game replay, without treating the current read as a write.
        if (CacheD.getInstance().hasPendingOwnerApply(transferOrderKey()))
            throw new SQLException("Warehouse snapshot has pending writes: " + getName());
        final List<L1ItemInstance> previousItems;
        try {
            previousItems = _items.replaceDetached(loaded);
        } catch (IllegalStateException e) {
            throw new SQLException("Warehouse snapshot contains an owned item: " + getName(), e);
        }
        for (L1ItemInstance previous : previousItems)
            CWorld.getInstance().removeObject(previous);
        for (L1ItemInstance item : loaded)
            CWorld.getInstance().storeObject(item);
        itemsLoaded = true;
    }

	public abstract void loadItems(); 
	public abstract void deleteItem(L1ItemInstance item);
	public abstract void insertItem(L1ItemInstance item);
	public abstract void updateItem(L1ItemInstance findItem);
	protected abstract int getMax();
	
	public L1ItemInstance GetFirstItemByClassID(int id) {
        assertWarehouseLoaded();
		return _items.GetFirstItemByClassID(id);
	}

    public final L1ItemInstance findCompatibleStack(L1ItemInstance incoming) {
        assertWarehouseLoaded();
        return _items.GetMergeableStack(incoming, false);
    }

    public static L1ItemInstance withdrawalStack(CInventory inventory, L1ItemInstance item) {
        if (item.isStackable()) return inventory.findCompatibleStack(item);
        return chargeMergeItem(item.getItemId()) ? inventory.GetFirstItemByClassID(item.getItemId()) : null;
    }

	public synchronized L1ItemInstance storeTradeItem(L1ItemInstance item) {
        assertWarehouseLoaded();
		if (item == null || item.getCount() <= 0 || CheckAddableToWarehouse(item, item.getCount()) != 0) {
			return null;
		}
        CItemList.requireDetached(item);
		if (item.isStackable()) {
			L1ItemInstance findItem = findCompatibleStack(item);
			if (findItem != null) {
				final int before = findItem.getCount();
				if (!findItem.AddAmount(item.getCount())) return null;
				try {
					updateItem(findItem);
				} catch (RuntimeException e) {
					findItem.setCount(before);
					throw e;
				}
				return findItem;
			}
		}
        final int oldX = item.getX(), oldY = item.getY();
        final var oldMap = item.getMap();
        _items.Push(item);
        try {
            item.setLocation(getX(), getY(), getMapId());
            insertItem(item);
        } catch (RuntimeException e) {
            _items.Pop(item);
            item.setItemLocation(oldX, oldY, oldMap);
            throw e;
        }
        // The object now belongs to the warehouse, not its former PC.
        item._cha = null;
		return item;
	}

    public static boolean chargeMergeItem(int itemId) {
        switch (itemId) {
        case 40006: case 40007: case 40008: case 140006: case 140008:
        case 41401: case 810006: case 810007: return true;
        default: return false;
        }
    }

    private L1ItemInstance prepareWarehouseWithdrawal(L1ItemInstance item, int count,
            CInventory inventory, int feeItemId, int feeAmount, ItemTime withdrawalEndTime,
            Runnable onCommitted) {
        final l1j.server.server.model.inventory.CUserInventory pcInventory =
                (l1j.server.server.model.inventory.CUserInventory) inventory;
        final l1j.server.server.model.Instance.L1PcInstance pc = pcInventory.getOwner();
        final CUserSocket session = pc.getNetConnection();
        final int stamp = pc.getSessionStamp();
        final int token = pc.tryReserveItemTransfer(session, stamp);
        if (token == 0) return null;
        boolean submitted = false;
        try {
        final int sourceCount = item.getCount();
        final L1ItemInstance destStack = withdrawalStack(inventory, item);
        final boolean countMerge = item.isStackable() && destStack != null;
        final boolean chargeMerge = !item.isStackable() && chargeMergeItem(item.getItemId())
                && destStack != null;
        final int destCount = destStack == null ? 0 : destStack.getCount();
        final int destCharge = destStack == null ? 0 : destStack.getChargeCount();
        if (countMerge && !destStack.IsAddableAmount(count)) return null;
        if (chargeMerge && (destCharge < 0 || item.getChargeCount() < 0
                || (long) destCharge + item.getChargeCount() > Integer.MAX_VALUE)) return null;
        final int addedCount = chargeMerge ? 0 : count;
        if ((long) pcInventory.GetItemAmount(item.getItemId()) + addedCount > CInventory.MAX_AMOUNT)
            return null;
        final L1ItemInstance fee = feeAmount == 0 ? null : inventory.GetFirstItemByClassID(feeItemId);
        if (feeAmount != 0 && (fee == null || !fee.isStackable()
                || fee.getCount() < feeAmount)) return null;
        final int feeCount = fee == null ? 0 : fee.getCount();

        final CacheD.WarehouseMove reserved;
        try { reserved = CacheD.beginWarehouseMove(pc.getId(), transferOrderKey()); }
        catch (java.util.concurrent.RejectedExecutionException busy) { return null; }
        try (CacheD.WarehouseMove move = reserved) {
            requireWithdrawalTable(move);
            move.onFailure(() -> pc.quarantineItemTransferSession(session, stamp));
            move.expectOriginal(item);
            if (destStack != null && (countMerge || chargeMerge)) move.expectOriginal(destStack);
            if (fee != null) move.expectOriginal(fee);
            final L1ItemInstance carry;
            if (sourceCount == count) {
                carry = item;
                prepareTransferDelete(item);
            } else {
                carry = allocateDetachedTransfer(item, count);
                move.prepareCarry(carry);
                updateItem(transferCopy(item, item.getId(), sourceCount - count, item.getChargeCount()));
            }
            if (countMerge) {
                move.prepareCharacterWrite(transferCopy(destStack, destStack.getId(),
                        destCount + count, destCharge), false);
            } else if (chargeMerge) {
                move.prepareCharacterWrite(transferCopy(destStack, destStack.getId(),
                        destCount, destCharge + item.getChargeCount()), false);
            } else {
                L1ItemInstance row = characterTransferCopy(carry, carry.getId(),
                        carry.getCount(), carry.getChargeCount());
                if (withdrawalEndTime != null) row.SetEndTimeValue(withdrawalEndTime);
                move.prepareCharacterWrite(row, true);
            }
            if (fee != null) {
                if (fee == destStack && countMerge) {
                    int resulting = destCount + count - feeAmount;
                    if (resulting <= 0) move.prepareCharacterDelete(fee);
                    else move.prepareCharacterWrite(transferCopy(fee, fee.getId(), resulting,
                            fee.getChargeCount()), false);
                } else if (feeCount == feeAmount) {
                    move.prepareCharacterDelete(fee);
                } else {
                    move.prepareCharacterWrite(transferCopy(fee, fee.getId(),
                            feeCount - feeAmount, fee.getChargeCount()), false);
                }
            }
            move.commit(() -> Warehouse.replayCommittedMove(pc,
                    stamp, token, move, () -> {
                synchronized (session) {
                    synchronized (inventory) {
                        synchronized (Warehouse.this) {
                            if (!pc.isItemTransferReplaySession(session, stamp, token)
                                    || GetByServerID(item.getId()) != item
                                    || item.getCount() != sourceCount
                                    || (destStack != null && (inventory.GetByServerID(destStack.getId()) != destStack
                                           || destStack.getCount() != destCount
                                           || destStack.getChargeCount() != destCharge))
                                    || (fee != null && (inventory.GetByServerID(fee.getId()) != fee
                                           || fee.getCount() != feeCount)))
                                throw new IllegalStateException("Warehouse withdrawal preimage changed after DB COMMIT");
                            CacheD.applyCommittedWarehouseMove(move, () -> {
                                L1ItemInstance applied = tradePreparedItemLocked(item, count, inventory,
                                        feeItemId, feeAmount, withdrawalEndTime, null);
                                if (applied == null)
                                    throw new IllegalStateException("Warehouse withdrawal replay failed");
                                if (move.replayCarry() == applied)
                                    CWorld.getInstance().storeObject(applied);
                            });
                        }
                    }
                    recordCommittedMove(pc, Warehouse.this, false, item, count);
                    // Defer the next selected item until CacheD releases this
                    // item's durable owner lanes; never recursively submit it here.
                    if (onCommitted != null) onCommitted.run();
                }
            }));
            submitted = true;
            return item;
        }
        } finally {
            if (!submitted) pc.endItemTransfer(token);
        }
    }

    public L1ItemInstance tradeItem(L1ItemInstance item, int count, CInventory inventory) {
        return tradeItem(item, count, inventory, 0, 0, null);
    }

    public L1ItemInstance tradeItem(L1ItemInstance item, int count, CInventory inventory,
            int feeItemId, int feeAmount) {
        return tradeItem(item, count, inventory, feeItemId, feeAmount, null);
    }

    public L1ItemInstance tradeItem(L1ItemInstance item, int count, CInventory inventory,
            int feeItemId, int feeAmount, Runnable onCommitted) {
        if (inventory == null) return null;
        synchronized (inventory) {
            synchronized (this) {
                return tradePreparedItemLocked(item, count, inventory, feeItemId, feeAmount, null, onCommitted);
            }
        }
    }

    /** Supplementary timed items acquire their deadline in the committed character row. */
    public L1ItemInstance tradeSupplementaryItem(L1ItemInstance item, int count,
            CInventory inventory, Timestamp endTime) {
        return tradeSupplementaryItem(item, count, inventory, endTime, null);
    }

    public L1ItemInstance tradeSupplementaryItem(L1ItemInstance item, int count,
            CInventory inventory, Timestamp endTime, Runnable onCommitted) {
        return tradeSupplementaryItemWithDeadline(item, count, inventory, ItemTime.fromTimestamp(endTime), onCommitted);
    }

    public L1ItemInstance tradeSupplementaryItemWithDeadline(L1ItemInstance item, int count,
            CInventory inventory, ItemTime endTime, Runnable onCommitted) {
        if (!(this instanceof SupplementaryService) || inventory == null) return null;
        synchronized (inventory) {
            synchronized (this) {
                // Per-instance deadlines cannot be represented by a merged stack.
                if (endTime != null && item != null
                        && (item.isStackable() || chargeMergeItem(item.getItemId()))
                        && inventory.GetFirstItemByClassID(item.getItemId()) != null) return null;
                return tradePreparedItemLocked(item, count, inventory, 0, 0, endTime, onCommitted);
            }
        }
    }

    // All transfers use inventory -> warehouse. Callers must hold both monitors.
    private L1ItemInstance tradePreparedItemLocked(L1ItemInstance item, int count,
            CInventory inventory, int feeItemId, int feeAmount, ItemTime withdrawalEndTime,
            Runnable onCommitted) {
        assert Thread.holdsLock(inventory) && Thread.holdsLock(this);
        assertWarehouseActive();
        if ((feeItemId == 0) != (feeAmount == 0) || feeAmount < 0) return null;
        if (feeAmount != 0 && feeItemId != 40308 && feeItemId != 40494) return null;
		if (item == null || inventory == null || GetByServerID(item.getId()) != item) return null;
        if (!item.IsTransferableAmount(count)) return null;
        if (!(inventory instanceof l1j.server.server.model.inventory.CUserInventory ownerInventory)
                || ownerInventory.CheckAddableTransfer(item, count) != CInventory.OK) return null;
        final int characterId = ownerInventory.getOwner().getId();
        if (!CacheD.isWarehouseApplying())
            return prepareWarehouseWithdrawal(item, count, inventory, feeItemId, feeAmount,
                    withdrawalEndTime, onCommitted);
        final CacheD.WarehouseMove reservation;
        try { reservation = CacheD.beginWarehouseMove(characterId, transferOrderKey()); }
        catch (java.util.concurrent.RejectedExecutionException busy) { return null; }
        try (CacheD.WarehouseMove move = reservation) {
        final CUserSocket session = ((l1j.server.server.model.inventory.CUserInventory) inventory)
                .getOwner().getNetConnection();
        if (session != null) move.onFailure(() ->
                CIOThreadCallback.getInstance().completeSession(session, session::kick));
        move.expectOriginal(item);
        L1ItemInstance destStack = withdrawalStack(inventory, item);
        if (destStack != null) move.expectOriginal(destStack);
        final int originalCount = item.getCount();
        final int destinationCount = destStack == null ? 0 : destStack.getCount();
        final int destinationCharge = destStack == null ? 0 : destStack.getChargeCount();
        final L1ItemInstance fee = feeAmount == 0 ? null : inventory.GetFirstItemByClassID(feeItemId);
        if (feeAmount != 0 && (fee == null || fee.getCount() < feeAmount || !fee.isStackable()))
            return null;
        if (fee != null) move.expectOriginal(fee);
        int feeCountBeforeDebit = fee == null ? 0 : fee.getCount();
        boolean feeDebited = false;
        L1ItemInstance carryItem = null;
        try {
		
		if (item.getCount() == count) {
			deleteItem(item);
			carryItem = item;
		} 
		else {
			carryItem = move.replayCarry(item.getId());
            if (carryItem == null)
                throw new IllegalStateException("Warehouse withdrawal missing committed item ID");
            // Withdrawal replay copies package and expiry without cloning timestamps.
            carryItem.CopyItemAttributesFrom(item, count, item.getChargeCount(), true, true);
			item.setCount(item.getCount() - count);
			updateItem(item);
		}
        L1ItemInstance stored = null;
        RuntimeException transferFailure = null;
        try {
            if (withdrawalEndTime != null) carryItem.SetEndTimeValue(withdrawalEndTime);
            stored = inventory.storeTradeItem(carryItem);
        } catch (RuntimeException e) {
            transferFailure = e;
        }
        if (stored != null) {
            // Defer billing until the destination accepted the item, then
            // capture its SQL mutation alongside both item mutations.
            if (fee != null) {
                // Debit may throw after changing memory but before staging SQL.
                // Treat the fee as needing restoration until move.commit succeeds.
                feeCountBeforeDebit = fee.getCount();
                feeDebited = true;
                if (!inventory.debitWarehouseFee(fee, feeAmount))
                    throw new IllegalStateException("Warehouse fee unavailable during move");
            }
            move.commit();
            if (carryItem == item && stored != item) CWorld.getInstance().removeObject(item);
            return stored;
        }

		// Destination refused the item. Restore the source's in-memory
		// ownership/count rather than silently consuming it.
		if (carryItem == item) {
			_items.Push(item);
			insertItem(item);
		} else {
			item.setCount(item.getCount() + count);
			updateItem(item);
		}
        if (transferFailure != null) throw transferFailure;
		return null;
        } catch (RuntimeException failure) {
            // Each recovery step is independent: failure to restore billing
            // must not skip restoration of the destination and source items.
            if (feeDebited) {
                try { inventory.restoreWarehouseFee(fee, feeCountBeforeDebit); }
                catch (RuntimeException recovery) { failure.addSuppressed(recovery); }
            }
            try {
                if (carryItem != null && inventory.GetByServerID(carryItem.getId()) == carryItem) {
                    inventory.Pop(carryItem);
                } else if (destStack != null) {
                    final int excess = destStack.getCount() - destinationCount;
                    if (excess > 0) {
                        inventory.DeleteItemAmount(destStack, excess);
                    } else if (destStack.getChargeCount() != destinationCharge) {
                        destStack.setChargeCount(destinationCharge);
                        inventory.updateItem(destStack);
                    }
                }
            } catch (RuntimeException recovery) { failure.addSuppressed(recovery); }
            try {
                if (GetByServerID(item.getId()) != item) {
                    item.setCount(originalCount);
                    item._cha = null;
                    insertItem(item);
                    _items.Push(item);
                } else if (item.getCount() != originalCount) {
                    item.setCount(originalCount);
                    updateItem(item);
                }
            } catch (RuntimeException recovery) { failure.addSuppressed(recovery); }
            throw failure;
        }
        } // warehouse move scope

	}
	
	public static void present(String account, int itemid, int enchant,
			int count) throws Exception {
		L1Item temp = CObjectDB.GetItem(itemid);
		if (temp == null)
			return;

		Connection con = null;
		PreparedStatement pstm = null;
		ResultSet rs = null;
		try {
			con = DatabaseFactory.getInstance().getConnection();

			if (account.compareToIgnoreCase("*") == 0) {
				pstm = con.prepareStatement("SELECT * FROM accounts");
			} else {
				pstm = con
						.prepareStatement("SELECT * FROM accounts WHERE login=?");
				pstm.setString(1, account);
			}
			rs = pstm.executeQuery();

			ArrayList<String> accountList = new ArrayList<String>();
			while (rs.next()) {
				accountList.add(rs.getString("login"));
			}

			present(accountList, itemid, enchant, count);

		} catch (SQLException e) {
			e.printStackTrace();
			throw e;
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}

	}
	
	public static void present(int minlvl, int maxlvl, int itemid, int enchant,
			int count) throws Exception {
		L1Item temp = CObjectDB.GetItem(itemid);
		if (temp == null)
			return;

		Connection con = null;
		PreparedStatement pstm = null;
		ResultSet rs = null;
		try {
			con = DatabaseFactory.getInstance().getConnection();

			pstm = con
					.prepareStatement("SELECT distinct(account_name) as account_name FROM characters WHERE level between ? and ?");
			pstm.setInt(1, minlvl);
			pstm.setInt(2, maxlvl);
			rs = pstm.executeQuery();

			ArrayList<String> accountList = new ArrayList<String>();
			while (rs.next()) {
				accountList.add(rs.getString("account_name"));
			}

			present(accountList, itemid, enchant, count);

		} catch (SQLException e) {
			e.printStackTrace();
			throw e;
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}

	}
	
	private static void present(ArrayList<String> accountList, int itemid,
			int enchant, int count) throws Exception {

		L1Item temp = CObjectDB.GetItem(itemid);
		if (temp == null) {
			throw new Exception("존재하지 않는 아이템 ID");
		}
		Connection con = null;
		PreparedStatement pstm = null;
		try {
			con = DatabaseFactory.getInstance().getConnection();
			con.setAutoCommit(false);
			L1ItemInstance item = null;
			for (String account : accountList) {
				if (temp.isStackable()) {
					item = CObjectDB.CreateItem(itemid);
					item.setEnchantLevel(enchant);
					item.setCount(count);

					pstm = con
							.prepareStatement("INSERT INTO character_supplementary_service SET id = ?, account_name = ?, item_id = ?, item_name = ?, count = ?, is_equipped=0, enchantlvl = ?, is_id = ?, durability = ?, charge_count = ?, remaining_time = ?");
					pstm.setInt(1, item.getId());
					pstm.setString(2, account);
					pstm.setInt(3, item.getItemId());
					pstm.setString(4, item.getName());
					pstm.setInt(5, item.getCount());
					pstm.setInt(6, item.getEnchantLevel());
					pstm.setInt(7, item.isIdentified() ? 1 : 0);
					pstm.setInt(8, item.get_durability());
					pstm.setInt(9, item.getChargeCount());
					pstm.setInt(10, item.getRemainingTime());
					pstm.executeUpdate();
				} else {
					item = null;
					int createCount;
					for (createCount = 0; createCount < count; createCount++) {
						item = CObjectDB.CreateItem(itemid);
						item.setEnchantLevel(enchant);

						pstm = con
								.prepareStatement("INSERT INTO character_supplementary_service SET id = ?, account_name = ?, item_id = ?, item_name = ?, count = ?, is_equipped=0, enchantlvl = ?, is_id = ?, durability = ?, charge_count = ?, remaining_time = ?");
						pstm.setInt(1, item.getId());
						pstm.setString(2, account);
						pstm.setInt(3, item.getItemId());
						pstm.setString(4, item.getName());
						pstm.setInt(5, item.getCount());
						pstm.setInt(6, item.getEnchantLevel());
						pstm.setInt(7, item.isIdentified() ? 1 : 0);
						pstm.setInt(8, item.get_durability());
						pstm.setInt(9, item.getChargeCount());
						pstm.setInt(10, item.getRemainingTime());
						pstm.executeUpdate();
					}
				}
			}

			con.commit();
			con.setAutoCommit(true);
		} catch (SQLException e) {
			try {
				con.rollback();
			} catch (SQLException ignore) {
				// ignore
			}
			e.printStackTrace();
			throw new Exception(".present 처리중에 에러가 발생했습니다.");
		} finally {
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}
	}

	public L1ItemInstance GetByServerID(int objectId) {
        assertWarehouseLoaded();
		return _items.GetByServerID(objectId);
	}
	
	public synchronized void removeItem(L1ItemInstance item) {
        assertWarehouseLoaded();
        if (item == null || !_items.Have(item)) return;
        // Preserve in-memory ownership if admission to CacheD is rejected.
        deleteItem(item);
        _items.Pop(item);
	}

	public List<L1ItemInstance> getItems() {
        assertWarehouseLoaded();
		return readOnlyItems;
	}

    /** Reuse CItemList's immutable membership snapshot for warehouse list packets. */
    public final List<L1ItemInstance> GetItemsSnapshot() {
        assertWarehouseLoaded();
        return _items.snapshot();
    }

    public synchronized void clearItems() {
        assertWarehouseActive();
        clearItemsLocked();
    }

    private void clearItemsLocked() {
        final CWorld world = CWorld.getInstance();
        for (L1ItemInstance item : _items) world.removeObject(item);
        _items.clear();
    }

    public L1ItemInstance[] GetItemListByClassID(int id) {
        assertWarehouseLoaded();
        return _items.GetItemListByClassID(id);
    }

	public boolean HaveItemByClassId(int id, int count) {
        assertWarehouseLoaded();
		if (count < 0) return false;
		if (count == 0) return true;
		final L1Item template = CObjectDB.GetItem(id);
		if (template == null) return false;
		if (template.isStackable()) {
			final L1ItemInstance item = GetFirstItemByClassID(id);
			return item != null && item.getCount() >= count;
		}
		return _items.HasInstancesByClassID(id, count);
	}

	public int getSize() {
        assertWarehouseLoaded();
		return _items.size();
	}

	public int CheckAddableToWarehouse(L1ItemInstance item, int count) {
        assertWarehouseLoaded();
		if (item == null) 						return -1;
		if (item.getCount() <= 0 || count <= 0) return -1;

		final int OK = 0, SIZE_OVER = 1;
		final int maxSize = getMax(), SIZE = getSize();
		if (SIZE > maxSize || (SIZE == maxSize && (!item.isStackable() || findCompatibleStack(item) == null)))
			return SIZE_OVER;
	
		return OK;
	}
}
