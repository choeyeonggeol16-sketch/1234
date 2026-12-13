// 계정별 패키지 보관함의 상품을 불러오고 지급 내역을 관리한다.
package l1j.server.server.model.inventory.warehouse;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.templates.CItemConstInfo;

public final class CPackageWareHouse extends Warehouse {
    private static final long serialVersionUID = 1L;

    CPackageWareHouse(String account) {
        super(account);
    }

    synchronized boolean bindSession(long lease) {
        if (isRetired() || (cacheSessionLease != 0L && cacheSessionLease != lease)) return false;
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

    public static List<CItem> readDetachedSnapshot(ResultSet rows) throws SQLException {
        return readWarehouseRows(rows, PACKAGE_ROWS);
    }

    @Override
    public synchronized void insertItem(CItem item) {
        submitWarehouseInsert(PACKAGE_ROWS, item);
    }

    @Override
    public synchronized void updateItem(CItem item) {
        submitWarehouseUpdate(PACKAGE_ROWS, item);
    }

    @Override
    public synchronized void deleteItem(CItem item) {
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
        CItemConstInfo template = CObjectDB.GetItem(itemId);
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
