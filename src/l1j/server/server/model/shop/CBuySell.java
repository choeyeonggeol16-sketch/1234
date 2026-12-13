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
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPCCashShop;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CTaxCalculator;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.NpcReissuedItemPolicy;
import l1j.server.server.templates.CShopItem;

/** Ordered NPC catalog. Client row numbers are scoped to this catalog revision. */
public final class CBuySell {
    private static final Logger LOG = Logger.getLogger(CBuySell.class.getName());
    private static final AtomicLong REVISIONS = new AtomicLong();

    private final long revision = REVISIONS.incrementAndGet();
    private final int npcId;
    private final ShopPolicy policy;
    private final List<CShopItem> selling;
    private final List<CShopItem> purchasing;
    private final Int2ObjectMap<CShopItem> firstSaleById;
    private final Int2ObjectMap<CShopItem> firstPurchaseById;
    private final Long2ObjectMap<CShopItem> otherPurchaseEnchants;
    private final Long2ObjectMap<List<CShopItem>> buybackCeilings;
    private final ShopStock stock;

    public CBuySell(int npcId, List<CShopItem> selling, List<CShopItem> purchasing) {
        this.npcId = npcId;
        policy = ShopPolicy.forNpc(npcId);
        this.selling = List.copyOf(selling);
        if (purchasing.size() <= 1) {
            this.purchasing = List.copyOf(purchasing);
            firstPurchaseById = firstOffersById(this.purchasing);
            otherPurchaseEnchants = Long2ObjectMaps.emptyMap();
        } else {
            // The first offer for an ID already identifies its enchant. Index only additional variants.
            var first = new Int2ObjectOpenHashMap<CShopItem>(purchasing.size());
            Long2ObjectOpenHashMap<CShopItem> variants = null;
            var ordered = new ArrayList<CShopItem>(purchasing.size());
            for (CShopItem item : purchasing) {
                CShopItem existing = first.putIfAbsent(item.getItemId(), item);
                if (existing != null) {
                    if (existing.getEnchant() == item.getEnchant()) continue;
                    if (variants == null) variants = new Long2ObjectOpenHashMap<>(4);
                    if (variants.putIfAbsent(key(item.getItemId(), item.getEnchant()), item) != null) continue;
                }
                ordered.add(item);
            }
            this.purchasing = List.copyOf(ordered);
            firstPurchaseById = first;
            otherPurchaseEnchants = variants == null ? Long2ObjectMaps.emptyMap() : variants;
        }
        firstSaleById = firstOffersById(this.selling);
        buybackCeilings = policy.capsBuyback(npcId) && !this.purchasing.isEmpty()
                ? indexBuybackCeilings() : Long2ObjectMaps.emptyMap();
        stock = policy == ShopPolicy.STOCK ? new ShopStock(this.selling) : null;
    }

    private static Int2ObjectMap<CShopItem> firstOffersById(List<CShopItem> items) {
        if (items.isEmpty()) return Int2ObjectMaps.emptyMap();
        if (items.size() == 1) return Int2ObjectMaps.singleton(items.getFirst().getItemId(), items.getFirst());
        var offers = new Int2ObjectOpenHashMap<CShopItem>(items.size());
        for (CShopItem item : items) offers.putIfAbsent(item.getItemId(), item);
        return offers;
    }

    private CShopItem purchaseOffer(int itemId, int enchant) {
        CShopItem first = firstPurchaseById.get(itemId);
        if (first == null || first.getEnchant() == enchant) return first;
        return otherPurchaseEnchants.get(key(itemId, enchant));
    }

    private Long2ObjectMap<List<CShopItem>> indexBuybackCeilings() {
        Long2ObjectOpenHashMap<List<CShopItem>> byOffer = null;
        for (CShopItem item : selling) {
            if (purchaseOffer(item.getItemId(), item.getEnchant()) == null) continue;
            long offerKey = key(item.getItemId(), item.getEnchant());
            if (byOffer == null) byOffer = new Long2ObjectOpenHashMap<>(4);
            byOffer.computeIfAbsent(offerKey, ignored -> new ArrayList<>(1)).add(item);
        }
        return byOffer == null ? Long2ObjectMaps.emptyMap() : byOffer;
    }

    public static boolean is_normal_shop(CNPC npc) {
        return !(npc instanceof CMerchant) && ShopTable.getInstance().get(npc.getNpcId()) != null;
    }

    public static CBuySell find_shop(CNPC npc) {
        if (npc instanceof CNPCCashShop) return null;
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

    public List<CShopItem> getSellingItems() { return selling; }
    public List<CShopItem> getBuyingItems() { return purchasing; }

    public CShopItem getSellItem(int itemId) { return firstSaleById.get(itemId); }
    public CShopItem getSellingItem(int itemId) { return getSellItem(itemId); }
    public CShopItem getBuyItem(int itemId) { return firstPurchaseById.get(itemId); }
    public boolean isSellingItem(int itemId) { return getSellItem(itemId) != null; }

    private static long key(int itemId, int enchant) {
        return ((long) itemId << 32) | Integer.toUnsignedLong(enchant);
    }

    public boolean canOffer(CShopItem offer, User pc) {
        if (offer == null || offer.getItem() == null || (stock != null && offer.getCount() <= 0)) return false;
        if (!offer.isTimeLimit() || pc == null || pc.getFishingShopBuyTime_1() <= 0) return true;
        ZoneId zone = ZoneId.systemDefault();
        return !Instant.ofEpochMilli(pc.getFishingShopBuyTime_1()).atZone(zone).toLocalDate()
                .equals(Instant.now().atZone(zone).toLocalDate());
    }

    int baseSalePrice(CShopItem offer) {
        double price = offer.getPrice() * Config.RATE_SHOP_SELLING_PRICE;
        return Double.isFinite(price) && price >= 1 && price <= CInventory.MAX_AMOUNT ? (int) price : -1;
    }

    public int checkoutPrice(CShopItem offer, CTaxCalculator taxes) {
        int base = baseSalePrice(offer);
        return checkoutPrice(base, taxes);
    }

    int checkoutPrice(int base, CTaxCalculator taxes) {
        if (base <= 0) return -1;
        long price = policy == ShopPolicy.ADENA ? taxes.layTaxLong(base) : base;
        return price > 0 && price <= CInventory.MAX_AMOUNT ? (int) price : -1;
    }

    public boolean canBuyBack(CItem item) {
        return item != null && item.getItem() != null && item.getCount() > 0
                && !item.isEquipped() && !item.isDollOn() && item.getBless() < 128
                && item.getItem().getBless() < 128 && !NpcReissuedItemPolicy.isProtected(item.getItemId())
                && (policy != ShopPolicy.PACKAGE || item.isPackage());
    }

    int assessOwnedUnitPrice(CItem item) {
        if (!canBuyBack(item)) return -1;
        return assessBuybackOffer(purchaseOffer(item.getItemId(), item.getEnchantLevel()));
    }

    public CAssessedItem assessItem(CItem item) {
        int price = assessOwnedUnitPrice(item);
        return price < 0 ? null : new CAssessedItem(item.getId(), price);
    }

    public int getAssessedPrice(CShopItem offer) {
        return offer == null ? -1 : assessBuybackOffer(purchaseOffer(offer.getItemId(), offer.getEnchant()));
    }

    private int assessBuybackOffer(CShopItem item) {
        if (item == null || item.getPrice() <= 0 || item.getPackCount() <= 0) return -1;
        double price = item.getPrice() * Config.RATE_SHOP_PURCHASING_PRICE / item.getPackCount();
        if (!Double.isFinite(price) || price <= 0) return -1;
        // Exhausted stock still sets the price ceiling for the same item and enchantment.
        List<CShopItem> ceilings = buybackCeilings.get(key(item.getItemId(), item.getEnchant()));
        for (int i = 0; ceilings != null && i < ceilings.size(); i++) {
            CShopItem offer = ceilings.get(i);
            int salePrice = baseSalePrice(offer);
            if (salePrice > 0) price = Math.min(price, salePrice / Math.max(1, offer.getPackCount()));
        }
        long rounded = (long) price;
        return rounded > 0 && rounded <= CInventory.MAX_AMOUNT ? (int) rounded : -1;
    }

    public List<CAssessedItem> assessItems(CUserInventory inventory) {
        List<CAssessedItem> result = null;
        for (CShopItem offer : purchasing) {
            if (NpcReissuedItemPolicy.isProtected(offer.getItemId())) continue;
            int price = assessBuybackOffer(offer);
            if (price < 0) continue;
            for (CItem item : inventory.GetUnequippedItemListByClassID(offer.getItemId())) {
                if (item.getEnchantLevel() != offer.getEnchant() || !canBuyBack(item)) continue;
                if (result == null) result = new ArrayList<>();
                result.add(new CAssessedItem(item.getId(), price));
            }
        }
        return result == null ? List.of() : result;
    }

    public ItemAmountDataStruct newBuyOrderList() { return new ItemAmountDataStruct(this); }
    public CShopSellOrderList newSellOrderList(User pc) { return new CShopSellOrderList(this, pc); }

    public void sellItems(User pc, ItemAmountDataStruct orderList) { sellItems(pc, orderList, null); }

    public void sellItems(User pc, ItemAmountDataStruct orderList, Runnable afterCommitted) {
        if (npcId != 7320055 && pc != null && orderList != null && orderList.readyFor(this))
            NpcShopSettlement.purchase(this, pc, orderList, afterCommitted);
    }

    public void buyItems(CShopSellOrderList orderList) {
        if (npcId != 7320055 && orderList != null && orderList.readyFor(this))
            NpcShopSettlement.buyback(this, orderList);
    }
}
