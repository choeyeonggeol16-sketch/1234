package l1j.server.server.model.shop;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.L1ShopItem;

/** One index per ShopTable generation. A catalog owns both its revision and its live stock. */
final class BuySellListCache {
    private final ConcurrentMap<Integer, CBuySell> byNpc = new ConcurrentHashMap<>();

    static BuySellListCache load(CDefinitionScript.Rows rows) throws SQLException {
        BuySellListCache cache = new BuySellListCache();
        rows.orderByInt(false, "npc_id", "order_id");
        int npcId = -1;
        List<L1ShopItem> sales = new ArrayList<>();
        List<L1ShopItem> purchases = new ArrayList<>();
        while (rows.next()) {
            int next = rows.getInt("npc_id");
            if (npcId != next) {
                if (npcId != -1) {
                    cache.register(npcId, new CBuySell(npcId, sales, purchases));
                    // CBuySell snapshots the row order, so only the staging lists are reused.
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
        List<L1ShopItem> sales = new ArrayList<>();
        List<L1ShopItem> purchases = new ArrayList<>();
        while (rows.next()) if (rows.getInt("npc_id") == npcId) readOffer(rows, sales, purchases);
        if (sales.isEmpty() && purchases.isEmpty()) remove(npcId);
        else register(npcId, new CBuySell(npcId, sales, purchases));
    }

    private static void readOffer(CDefinitionScript.Rows rows, List<L1ShopItem> sales, List<L1ShopItem> purchases)
            throws SQLException {
        int itemId = rows.getInt("item_id");
        int selling = rows.getInt("selling_price");
        int purchasing = rows.getInt("purchasing_price");
        int packCount = Math.max(1, rows.getInt("pack_count"));
        int enchant = rows.getInt("enchant");
        boolean limited = rows.getBoolean("time_limit");
        if (selling >= 0) sales.add(new L1ShopItem(itemId, selling, packCount, enchant, limited));
        if (purchasing >= 0) purchases.add(new L1ShopItem(itemId, purchasing, packCount, enchant, limited));
    }

    CBuySell getList(int npcId) { return byNpc.get(npcId); }
    void register(int npcId, CBuySell shop) { byNpc.put(npcId, shop); }
    void remove(int npcId) { byNpc.remove(npcId); }
    Iterable<CBuySell> catalogs() { return Collections.unmodifiableCollection(byNpc.values()); }
}
