package l1j.server.server.datatables;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.set.TIntSet;
import gnu.trove.set.hash.TIntHashSet;

/** The persisted item-ID list for one inventory policy. */
final class ItemRestrictionTable {
    private final TIntSet itemIds = new TIntHashSet();
    private final Logger logger;
    private final String label;
    private final String table;

    ItemRestrictionTable(String table, String label, Logger logger) {
        this.logger = logger;
        this.label = label;
        this.table = table;
        reload();
    }

    synchronized void reload() {
        final TIntSet replacement = new TIntHashSet();
        try (var rows = CDefinitionScript.open(table)) {
            while (rows.next()) replacement.add(rows.getInt("item_id"));
        } catch (SQLException failure) {
            logger.log(Level.SEVERE, "loadIdList error", failure);
            throw new IllegalStateException("아이템 제한 정의 로드 실패: " + table, failure);
        }
        synchronized (itemIds) {
            itemIds.clear();
            itemIds.addAll(replacement);
        }
        logger.config(label + " 아이템 목록 " + replacement.size() + "건 로드 완료");
    }

    void storeId(int itemId) {
        update(itemId, true);
    }

    void deleteId(int itemId) {
        update(itemId, false);
    }

    private synchronized void update(int itemId, boolean add) {
        synchronized (itemIds) {
            if (itemIds.contains(itemId) == add) return;
        }

        try {
            CDefinitionScript.updateItemId(table, itemId, add);
            synchronized (itemIds) {
                if (add) itemIds.add(itemId);
                else itemIds.remove(itemId);
            }
        } catch (SQLException failure) {
            String action = add ? "storeId" : "deleteId";
            logger.log(Level.SEVERE, action + " error [ItemID: " + itemId + "]", failure);
            throw new IllegalStateException("Item restriction write failed", failure);
        }
    }

    int[] getIdList() {
        synchronized (itemIds) {
            return itemIds.toArray();
        }
    }

    ArrayList<Integer> copyIdList() {
        final int[] ids = getIdList();
        final ArrayList<Integer> result = new ArrayList<>(ids.length);
        for (int id : ids) result.add(id);
        return result;
    }

    boolean contains(int itemId) {
        synchronized (itemIds) {
            return itemIds.contains(itemId);
        }
    }
}
