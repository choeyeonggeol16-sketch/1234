// 상인에게 팔 아이템과 수량을 주문 목록에 담아 검증한다.
package l1j.server.server.model.shop;

import java.util.ArrayList;
import java.util.List;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

record CShopSellOrder(CAssessedItem item, int count) {
}

public final class CShopSellOrderList {
    private static final int MAX_SELL_COUNT = 10_000;
    private static final int MAX_SELL_COUNT_NORMAL = 500;
    private static final int EXCEPTION_ITEM_ID = 41246;

    private final CBuySell shop;
    private final User pc;
    private List<CShopSellOrder> orders = List.of();
    private boolean invalid;

    CShopSellOrderList(CBuySell shop, User pc) {
        this.shop = shop;
        this.pc = pc;
    }

    public void add(int itemObjectId, int count, User owner) {
        if (invalid) return;
        if (pc == null || owner != pc || itemObjectId <= 0 || count <= 0 || count > MAX_SELL_COUNT) {
            invalid = true;
            return;
        }
        CItem item = pc.getInventory().GetByServerID(itemObjectId);
        if (!shop.canBuyBack(item) || count > item.getCount() || (!item.isStackable() && count != 1)
                || (count > MAX_SELL_COUNT_NORMAL && item.getItemId() != EXCEPTION_ITEM_ID)) {
            invalid = true;
            return;
        }
        for (CShopSellOrder order : orders) {
            if (order.item().getTargetId() == itemObjectId) {
                invalid = true;
                return;
            }
        }
        CAssessedItem assessed = shop.assessItem(item);
        if (assessed == null) {
            invalid = true;
            return;
        }
        CShopSellOrder order = new CShopSellOrder(assessed, count);
        if (orders.isEmpty()) {
            orders = List.of(order);
        } else {
            if (!(orders instanceof ArrayList)) orders = new ArrayList<>(orders);
            orders.add(order);
        }
    }

    boolean readyFor(CBuySell owner) { return shop == owner && pc != null && !invalid && !orders.isEmpty(); }
    public int BugOk() { return invalid ? 1 : 0; }
    User getPc() { return pc; }
    List<CShopSellOrder> orders() { return orders; }
}
