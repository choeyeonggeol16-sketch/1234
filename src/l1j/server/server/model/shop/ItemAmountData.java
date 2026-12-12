package l1j.server.server.model.shop;

import l1j.server.server.templates.CShopItem;

/** One validated catalog row and its requested item count. */
final class ItemAmountData {
    private final CShopItem item;
    private final int count;
    // Catalog rows are nonnegative. The sign bit preserves the offer's original
    // stackability without adding a field or consulting a converted template.
    private final int rowAndStackability;

    ItemAmountData(CShopItem item, int count, int row, boolean stackable) {
        this.item = item;
        this.count = count;
        this.rowAndStackability = row | (stackable ? Integer.MIN_VALUE : 0);
    }

    CShopItem getItem() { return item; }
    int getCount() { return count; }
    int getOrderNumber() { return rowAndStackability & Integer.MAX_VALUE; }
    boolean isStackable() { return rowAndStackability < 0; }
}
