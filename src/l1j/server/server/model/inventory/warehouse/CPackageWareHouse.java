package l1j.server.server.model.inventory.warehouse;

import l1j.server.server.datatables.CObjectDB;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.templates.L1Item;
import l1j.server.server.model.inventory.CInventory;

public final class CPackageWareHouse extends Warehouse {
    private static final long serialVersionUID = 1L;

    CPackageWareHouse(String account) {
        super(account);
    }

    synchronized boolean bindSession(long lease) {
        if (isRetired() || (cacheSessionLease != 0L && cacheSessionLease != lease)) return false;
        // A new entry is already cold. It is never rebound while a previous lease
        // is active or awaiting retirement, so its loaded snapshot is safe to reuse.
        cacheSessionLease = lease;
        return true;
    }

    @Override
    protected int getMax() {
        return Config.MAX_PERSONAL_WAREHOUSE_ITEM;
    }

    @Override
    public void loadItems() {
        assertWarehouseActive();
        assertWarehouseReadsCurrent(PACKAGE_ROWS);
        try {
            installLoadedSnapshot(readLazySnapshot());
        } catch (SQLException failure) {
            throw new IllegalStateException("Package warehouse load failed: " + getName(), failure);
        }
    }

    /** Read detached items only; no warehouse/world mutation or JDBC writes. */
    public static java.util.List<L1ItemInstance> readDetachedSnapshot(ResultSet rows) throws SQLException {
        return readWarehouseRows(rows, PACKAGE_ROWS);
    }

    @Override
    public synchronized void insertItem(L1ItemInstance item) {
        submitWarehouseInsert(PACKAGE_ROWS, item);
    }

    @Override
    public synchronized void updateItem(L1ItemInstance item) {
        submitWarehouseUpdate(PACKAGE_ROWS, item);
    }

    @Override
    public synchronized void deleteItem(L1ItemInstance item) {
        if (item == null || GetByServerID(item.getId()) != item)
            throw new IllegalArgumentException("Package item no longer owned");
        submitWarehouseDelete(PACKAGE_ROWS, item);
        _items.remove(item);
    }

    public static void present(String account, int itemId, int enchant, int count) throws Exception {
        if (CObjectDB.GetItem(itemId) == null) return;
        present(giftRecipients(account), itemId, enchant, count);
    }

    public static void present(int minLevel, int maxLevel, int itemId, int enchant, int count) throws Exception {
        if (CObjectDB.GetItem(itemId) == null) return;
        present(giftRecipients(minLevel, maxLevel), itemId, enchant, count);
    }

    private static void present(List<String> accounts, int itemId, int enchant, int count) throws SQLException {
        L1Item template = CObjectDB.GetItem(itemId);
        if (template == null || count <= 0 || count > CInventory.MAX_AMOUNT)
            throw new IllegalArgumentException("Invalid package item or count");
        final String sql = "INSERT INTO character_package_warehouse "
                + "(id,account_name,item_id,item_name,count,is_equipped,enchantlvl,is_id,durability,charge_count,remaining_time) "
                + "VALUES (?,?,?,?,?,0,?,0,0,0,0)";
        try (Connection con = DatabaseFactory.getInstance().getConnection();
             PreparedStatement insert = con.prepareStatement(sql)) {
            con.setAutoCommit(false);
            try {
                for (String account : accounts) {
                    int rows = template.isStackable() ? 1 : count;
                    for (int i = 0; i < rows; i++) {
                        insert.setInt(1, IdFactory.getInstance().nextId());
                        insert.setString(2, account);
                        insert.setInt(3, itemId);
                        insert.setString(4, template.getName());
                        insert.setInt(5, template.isStackable() ? count : 1);
                        insert.setInt(6, enchant);
                        if (insert.executeUpdate() != 1) throw new SQLException("Package gift insert failed");
                    }
                }
                con.commit();
            } catch (SQLException | RuntimeException failure) {
                try { con.rollback(); }
                catch (SQLException rollback) { failure.addSuppressed(rollback); }
                throw failure;
            }
        }
    }
}
