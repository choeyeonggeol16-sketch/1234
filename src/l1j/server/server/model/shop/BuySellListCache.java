// 상인이 사고파는 상품 목록을 읽어 상인별로 정리한다.
package l1j.server.server.model.shop;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.storage.RetiredItems;
import l1j.server.server.templates.CShopItem;

final class BuySellListCache {
    private final ConcurrentMap<Integer, CBuySell> byNpc = new ConcurrentHashMap<>();

    static BuySellListCache load(CDefinitionScript.Rows rows) throws SQLException {
        BuySellListCache cache = new BuySellListCache();
        rows.orderByInt(false, "npc_id", "order_id");
        int npcId = -1;
        List<CShopItem> sales = new ArrayList<>();
        List<CShopItem> purchases = new ArrayList<>();
        while (rows.next()) {
            int next = rows.getInt("npc_id");
            if (npcId != next) {
                if (npcId != -1) {
                    cache.register(npcId, new CBuySell(npcId, sales, purchases));
                    sales.clear();
                    purchases.clear();
                }
                npcId = next;
            }
            readOffer(rows, sales, purchases);
        }
        if (npcId != -1) cache.register(npcId, new CBuySell(npcId, sales, purchases));
        return cache;
    }

    void reload(int npcId, CDefinitionScript.Rows rows) throws SQLException {
        rows.orderByInt(false, "order_id");
        List<CShopItem> sales = new ArrayList<>();
        List<CShopItem> purchases = new ArrayList<>();
        while (rows.next()) if (rows.getInt("npc_id") == npcId) readOffer(rows, sales, purchases);
        if (sales.isEmpty() && purchases.isEmpty()) remove(npcId);
        else register(npcId, new CBuySell(npcId, sales, purchases));
    }

    private static void readOffer(CDefinitionScript.Rows rows, List<CShopItem> sales, List<CShopItem> purchases)
            throws SQLException {
        int itemId = rows.getInt("item_id");
        if (RetiredItems.contains(itemId)) return;
        int selling = rows.getInt("selling_price");
        int purchasing = rows.getInt("purchasing_price");
        int packCount = Math.max(1, rows.getInt("pack_count"));
        int enchant = rows.getInt("enchant");
        boolean limited = rows.getBoolean("time_limit");
        if (selling >= 0) sales.add(new CShopItem(itemId, selling, packCount, enchant, limited));
        if (purchasing >= 0) purchases.add(new CShopItem(itemId, purchasing, packCount, enchant, limited));
    }

    CBuySell getList(int npcId) { return byNpc.get(npcId); }
    void register(int npcId, CBuySell shop) { byNpc.put(npcId, shop); }
    void remove(int npcId) { byNpc.remove(npcId); }
    Iterable<CBuySell> catalogs() { return Collections.unmodifiableCollection(byNpc.values()); }
}
