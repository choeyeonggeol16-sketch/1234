// 상점 목록을 불러오고 상인별 상점의 조회와 갱신을 처리한다.
package l1j.server.server.model.shop;

import gnu.trove.map.hash.TIntIntHashMap;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.templates.CShopItem;

public final class ShopTable {
    private static final Logger LOG = Logger.getLogger(ShopTable.class.getName());
    private static volatile ShopTable instance;
    private final BuySellListCache shops;

    private ShopTable(BuySellListCache shops) { this.shops = shops; }

    public static ShopTable getInstance() {
        ShopTable current = instance;
        if (current != null) return current;
        synchronized (ShopTable.class) {
            if (instance == null) {
                try {
                    instance = load();
                } catch (SQLException failure) {
                    LOG.log(Level.SEVERE, "Initial NPC shop catalog could not load", failure);
                    instance = new ShopTable(new BuySellListCache());
                }
            }
            return instance;
        }
    }

    public static synchronized boolean reload() {
        try {
            instance = load();
            return true;
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "NPC shop catalog reload failed", failure);
            return false;
        }
    }

    private static ShopTable load() throws SQLException {
        ShopTable result;
        try (var rows = CDefinitionScript.open("shop")) {
            result = new ShopTable(BuySellListCache.load(rows));
        }
        if (Config.IS_VALIDSHOP) result.reportBuybackPrices();
        return result;
    }

    public void Reload(int npcId) {
        synchronized (ShopTable.class) {
            try (var rows = CDefinitionScript.open("shop")) {
                getInstance().shops.reload(npcId, rows);
            } catch (SQLException failure) {
                LOG.log(Level.WARNING, "NPC shop reload failed for " + npcId, failure);
            }
        }
    }

    private void reportBuybackPrices() {
        var catalogs = shops.catalogs();
        TIntIntHashMap sales = new TIntIntHashMap();
        for (CBuySell shop : catalogs) {
            if (!shop.policy().capsBuyback(shop.getNpcId())
                    || shop.policy().buybackCurrency(shop.getNpcId()) != CItemId.ADENA) continue;
            for (CShopItem offer : shop.getSellingItems()) {
                if (offer.getPrice() <= 0) continue;
                int existing = sales.putIfAbsent(offer.getItemId(), offer.getPrice());
                if (existing > offer.getPrice()) sales.put(offer.getItemId(), offer.getPrice());
            }
        }
        for (CBuySell shop : catalogs) {
            if (!shop.policy().capsBuyback(shop.getNpcId())
                    || shop.policy().buybackCurrency(shop.getNpcId()) != CItemId.ADENA) continue;
            for (CShopItem offer : shop.getBuyingItems()) {
                int selling = sales.get(offer.getItemId());
                if (selling > 0 && selling < offer.getPrice())
                    LOG.warning("NPC " + shop.getNpcId() + " item " + offer.getItemId()
                            + " buyback " + offer.getPrice() + " exceeds catalog sale " + selling);
            }
        }
    }

    public CBuySell get(int npcId) { return shops.getList(npcId); }
    public void addShop(int npcId, CBuySell shop) { shops.register(npcId, shop); }
    public void delShop(int npcId) { shops.remove(npcId); }
}
