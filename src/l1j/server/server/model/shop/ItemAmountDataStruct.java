// 구매 주문을 검증하고 총 무게와 세금을 포함한 결제 금액을 계산한다.
package l1j.server.server.model.shop;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.CTaxCalculator;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.templates.CShopItem;

public final class ItemAmountDataStruct {
    private static final int MAX_BUY_COUNT = 9999;
    private static final long MAX_WEIGHT = (long) Integer.MAX_VALUE * 3000;

    private final CBuySell shop;
    private final CTaxCalculator taxes;
    private List<ItemAmountData> orders = List.of();
    private boolean invalid;
    private int nonStackables;
    private long totalWeight;
    private int totalPrice;
    private int totalTaxedPrice;

    ItemAmountDataStruct(CBuySell shop) {
        this.shop = shop;
        taxes = new CTaxCalculator(shop.getNpcId());
    }

    public void add(int row, int packages, User pc) {
        if (invalid) return;
        List<CShopItem> catalog = shop.getSellingItems();
        if (row < 0 || row >= catalog.size() || packages <= 0 || packages > MAX_BUY_COUNT) {
            invalid = true;
            return;
        }
        CShopItem offer = catalog.get(row);
        if (!shop.canOffer(offer, pc)) {
            invalid = true;
            return;
        }

        int unitPrice = shop.baseSalePrice(offer);
        int taxedUnit = shop.checkoutPrice(unitPrice, taxes);
        long quantity = (long) packages * Math.max(1, offer.getPackCount());
        int weight = offer.getItem().getWeight();
        long base = totalPrice + (long) unitPrice * packages;
        long taxed = totalTaxedPrice + (long) taxedUnit * packages;
        boolean stackable = offer.getItem().isStackable();
        if (unitPrice <= 0 || taxedUnit <= 0 || quantity > CInventory.MAX_AMOUNT || weight < 0
                || base > CInventory.MAX_AMOUNT || taxed > CInventory.MAX_AMOUNT
                || (!stackable && nonStackables + quantity > CUserInventory.MAX_SIZE)) {
            invalid = true;
            return;
        }
        long nextWeight = totalWeight + quantity * weight;
        if (nextWeight > MAX_WEIGHT) {
            invalid = true;
            return;
        }
        totalWeight = nextWeight;
        totalPrice = (int) base;
        totalTaxedPrice = (int) taxed;
        if (!stackable) nonStackables += (int) quantity;

        final var order = new ItemAmountData(offer, (int) quantity, row, stackable);
        if (orders.isEmpty()) {
            orders = List.of(order);
            return;
        }
        if (!(orders instanceof ArrayList)) {
            var list = new ArrayList<ItemAmountData>(8);
            list.addAll(orders);
            orders = list;
        }
        orders.add(order);
    }

    boolean readyFor(CBuySell owner) { return shop == owner && !invalid && !orders.isEmpty(); }
    public int BugOk() { return invalid ? 1 : 0; }
    public CShopItem lastOffer() { return orders.getLast().getItem(); }
    List<ItemAmountData> orders() { return orders; }
    public int getTotalWeight() { return (int) Math.min(totalWeight, Integer.MAX_VALUE); }
    public long getTotalWeightLong() { return totalWeight; }
    public int getTotalPrice() { return totalPrice; }
    public int getTotalPriceTaxIncluded() { return totalTaxedPrice; }
    CTaxCalculator getTaxCalculator() { return taxes; }
}
