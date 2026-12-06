package l1j.server.server.model.shop;

import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.logging.Logger;

import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectMaps;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import l1j.server.Config;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcCashShopInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1TaxCalculator;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.NpcReissuedItemPolicy;
import l1j.server.server.templates.L1ShopItem;

/** Ordered NPC catalog. Client row numbers are scoped to this catalog revision. */
public final class CBuySell {
    private static final Logger LOG = Logger.getLogger(CBuySell.class.getName());
    private static final AtomicLong REVISIONS = new AtomicLong();

    private final long revision = REVISIONS.incrementAndGet();
    private final int npcId;
    private final ShopPolicy policy;
    private final List<L1ShopItem> selling;
    private final List<L1ShopItem> purchasing;
    private final Int2ObjectMap<L1ShopItem> firstSaleById;
    private final Int2ObjectMap<L1ShopItem> firstPurchaseById;
    private final Long2ObjectMap<L1ShopItem> purchaseOffers;
    private final Long2ObjectMap<List<L1ShopItem>> buybackCeilings;
    private final ShopStock stock;

    public CBuySell(int npcId, List<L1ShopItem> selling, List<L1ShopItem> purchasing) {
        this.npcId = npcId;
        policy = ShopPolicy.forNpc(npcId);
        this.selling = List.copyOf(selling);
        if (purchasing.isEmpty()) {
            purchaseOffers = Long2ObjectMaps.emptyMap();
            this.purchasing = List.of();
        } else {
            var offers = new Long2ObjectOpenHashMap<L1ShopItem>(purchasing.size());
            var ordered = new ArrayList<L1ShopItem>(purchasing.size());
            for (L1ShopItem item : purchasing) {
                if (offers.putIfAbsent(key(item.getItemId(), item.getEnchant()), item) == null) ordered.add(item);
            }
            this.purchasing = List.copyOf(ordered);
            purchaseOffers = offers;
        }
        firstSaleById = firstOffersById(this.selling);
        firstPurchaseById = firstOffersById(this.purchasing);
        buybackCeilings = policy.capsBuyback(npcId) && !purchaseOffers.isEmpty()
                ? indexBuybackCeilings() : Long2ObjectMaps.emptyMap();
        stock = policy == ShopPolicy.STOCK ? new ShopStock(this.selling) : null;
    }

    private static Int2ObjectMap<L1ShopItem> firstOffersById(List<L1ShopItem> items) {
        if (items.isEmpty()) return Int2ObjectMaps.emptyMap();
        if (items.size() == 1) return Int2ObjectMaps.singleton(items.getFirst().getItemId(), items.getFirst());
        var offers = new Int2ObjectOpenHashMap<L1ShopItem>(items.size());
        for (L1ShopItem item : items) offers.putIfAbsent(item.getItemId(), item);
        return offers;
    }

    private Long2ObjectMap<List<L1ShopItem>> indexBuybackCeilings() {
        Long2ObjectOpenHashMap<List<L1ShopItem>> byOffer = null;
        for (L1ShopItem item : selling) {
            long offerKey = key(item.getItemId(), item.getEnchant());
            if (!purchaseOffers.containsKey(offerKey)) continue;
            if (byOffer == null) byOffer = new Long2ObjectOpenHashMap<>(4);
            byOffer.computeIfAbsent(offerKey, ignored -> new ArrayList<>(1)).add(item);
        }
        return byOffer == null ? Long2ObjectMaps.emptyMap() : byOffer;
    }

    public static boolean is_normal_shop(L1NpcInstance npc) {
        return !(npc instanceof CMerchant) && ShopTable.getInstance().get(npc.getNpcId()) != null;
    }

    public static CBuySell find_shop(L1NpcInstance npc) {
        if (npc instanceof L1NpcCashShopInstance) return null;
        int npcId = npc.getNpcId();
        CBuySell shop = npc instanceof CMerchant
                ? NpcShopManager.getInstance().getShop(npcId) : ShopTable.getInstance().get(npcId);
        if (shop == null) LOG.warning("NPC shop catalog missing for template " + npcId);
        return shop;
    }

    public int getNpcId() { return npcId; }
    long revision() { return revision; }
    ShopPolicy policy() { return policy; }
    ShopStock stock() { return stock; }

    public List<L1ShopItem> getSellingItems() { return selling; }
    public List<L1ShopItem> getBuyingItems() { return purchasing; }

    public L1ShopItem getSellItem(int itemId) { return firstSaleById.get(itemId); }
    public L1ShopItem getSellingItem(int itemId) { return getSellItem(itemId); }
    public L1ShopItem getBuyItem(int itemId) { return firstPurchaseById.get(itemId); }
    public boolean isSellingItem(int itemId) { return getSellItem(itemId) != null; }

    private static long key(int itemId, int enchant) {
        return ((long) itemId << 32) | Integer.toUnsignedLong(enchant);
    }

    public boolean canOffer(L1ShopItem offer, L1PcInstance pc) {
        if (offer == null || offer.getItem() == null || (stock != null && offer.getCount() <= 0)) return false;
        if (!offer.isTimeLimit() || pc == null || pc.getFishingShopBuyTime_1() <= 0) return true;
        ZoneId zone = ZoneId.systemDefault();
        return !Instant.ofEpochMilli(pc.getFishingShopBuyTime_1()).atZone(zone).toLocalDate()
                .equals(Instant.now().atZone(zone).toLocalDate());
    }

    int baseSalePrice(L1ShopItem offer) {
        double price = offer.getPrice() * Config.RATE_SHOP_SELLING_PRICE;
        return Double.isFinite(price) && price >= 1 && price <= CInventory.MAX_AMOUNT ? (int) price : -1;
    }

    public int checkoutPrice(L1ShopItem offer, L1TaxCalculator taxes) {
        int base = baseSalePrice(offer);
        return checkoutPrice(base, taxes);
    }

    int checkoutPrice(int base, L1TaxCalculator taxes) {
        if (base <= 0) return -1;
        long price = policy == ShopPolicy.ADENA ? taxes.layTaxLong(base) : base;
        return price > 0 && price <= CInventory.MAX_AMOUNT ? (int) price : -1;
    }

    public boolean canBuyBack(L1ItemInstance item) {
        return item != null && item.getItem() != null && item.getCount() > 0
                && !item.isEquipped() && !item.isDollOn() && item.getBless() < 128
                && item.getItem().getBless() < 128 && !NpcReissuedItemPolicy.isProtected(item.getItemId())
                && (policy != ShopPolicy.PACKAGE || item.isPackage());
    }

    int assessOwnedUnitPrice(L1ItemInstance item) {
        if (!canBuyBack(item)) return -1;
        return assessBuybackOffer(purchaseOffers.get(key(item.getItemId(), item.getEnchantLevel())));
    }

    public L1AssessedItem assessItem(L1ItemInstance item) {
        int price = assessOwnedUnitPrice(item);
        return price < 0 ? null : new L1AssessedItem(item.getId(), price);
    }

    public int getAssessedPrice(L1ShopItem offer) {
        return offer == null ? -1 : assessBuybackOffer(purchaseOffers.get(key(offer.getItemId(), offer.getEnchant())));
    }

    private int assessBuybackOffer(L1ShopItem item) {
        if (item == null || item.getPrice() <= 0 || item.getPackCount() <= 0) return -1;
        double price = item.getPrice() * Config.RATE_SHOP_PURCHASING_PRICE / item.getPackCount();
        if (!Double.isFinite(price) || price <= 0) return -1;
        // Exhausted stock still sets the price ceiling for the same item and enchantment.
        List<L1ShopItem> ceilings = buybackCeilings.get(key(item.getItemId(), item.getEnchant()));
        for (int i = 0; ceilings != null && i < ceilings.size(); i++) {
            L1ShopItem offer = ceilings.get(i);
            int salePrice = baseSalePrice(offer);
            if (salePrice > 0) price = Math.min(price, salePrice / Math.max(1, offer.getPackCount()));
        }
        long rounded = (long) price;
        return rounded > 0 && rounded <= CInventory.MAX_AMOUNT ? (int) rounded : -1;
    }

    public List<L1AssessedItem> assessItems(CUserInventory inventory) {
        List<L1AssessedItem> result = null;
        for (L1ShopItem offer : purchasing) {
            if (NpcReissuedItemPolicy.isProtected(offer.getItemId())) continue;
            int price = assessBuybackOffer(offer);
            if (price < 0) continue;
            for (L1ItemInstance item : inventory.GetUnequippedItemListByClassID(offer.getItemId())) {
                if (item.getEnchantLevel() != offer.getEnchant() || !canBuyBack(item)) continue;
                if (result == null) result = new ArrayList<>();
                result.add(new L1AssessedItem(item.getId(), price));
            }
        }
        return result == null ? List.of() : result;
    }

    public ItemAmountDataStruct newBuyOrderList() { return new ItemAmountDataStruct(this); }
    public L1ShopSellOrderList newSellOrderList(L1PcInstance pc) { return new L1ShopSellOrderList(this, pc); }

    public void sellItems(L1PcInstance pc, ItemAmountDataStruct orderList) { sellItems(pc, orderList, null); }

    public void sellItems(L1PcInstance pc, ItemAmountDataStruct orderList, Runnable afterCommitted) {
        if (npcId != 7320055 && pc != null && orderList != null && orderList.readyFor(this))
            NpcShopSettlement.purchase(this, pc, orderList, afterCommitted);
    }

    public void buyItems(L1ShopSellOrderList orderList) {
        if (npcId != 7320055 && orderList != null && orderList.readyFor(this))
            NpcShopSettlement.buyback(this, orderList);
    }
}
