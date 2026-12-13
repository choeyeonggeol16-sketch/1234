// 부가 서비스 보관함의 아이템을 불러오고 변경 내용을 저장한다.
package l1j.server.server.model.inventory.warehouse;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.utils.SQLUtil;

public class SupplementaryService extends Warehouse {
	private static final long serialVersionUID = 1L;
	protected static Logger _log = Logger.getLogger(SupplementaryService.class
			.getName());

	public SupplementaryService(String an) {
		super(an);
	}

	@Override
	protected int getMax() {
		return Config.MAX_PERSONAL_WAREHOUSE_ITEM;
	}

	@Override
	public synchronized void loadItems() {
        assertWarehouseActive();
		Connection con = null;
		PreparedStatement pstm = null;
		ResultSet rs = null;
		try {
            assertWarehouseReadsCurrent(SUPPLEMENT_ROWS);
			con = DatabaseFactory.getInstance().getConnection();
			pstm = con
					.prepareStatement(CPetDB.itemCardSelect("character_supplementary_service", "account_name"));
			pstm.setString(1, getName());
			rs = pstm.executeQuery();
			loadItemsFromSnapshot(rs);
		} catch (SQLException e) {
            throw new IllegalStateException("Warehouse load failed: " + getName(), e);
		} finally {
			SQLUtil.close(rs);
			SQLUtil.close(pstm);
			SQLUtil.close(con);
		}
	}

    public synchronized void loadItemsFromSnapshot(ResultSet rs) throws SQLException {
        if (rs == null) return;
        installLoadedSnapshot(readDetachedSnapshot(rs));
    }

    public static List<CItem> readDetachedSnapshot(ResultSet rs) throws SQLException {
        return readWarehouseRows(rs, SUPPLEMENT_ROWS);
    }

	@Override
	public synchronized void insertItem(CItem item) {
        assertWarehouseActive();
        submitWarehouseInsert(SUPPLEMENT_ROWS, item);
	}

	@Override
	public synchronized void updateItem(CItem item) {
        assertWarehouseActive();
        submitWarehouseUpdate(SUPPLEMENT_ROWS, item);
	}

	@Override
	public synchronized void deleteItem(CItem item) {
        assertWarehouseActive();
        if (item == null || GetByServerID(item.getId()) != item) {
            throw new IllegalArgumentException("Warehouse item is not owned: " + getName());
        }
        submitWarehouseDelete(SUPPLEMENT_ROWS, item);
        _items.remove(item);
	}

}
