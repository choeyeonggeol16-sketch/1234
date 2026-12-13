// 상품 한 종류의 주문 수량과 목록 위치, 중첩 가능 여부를 기록한다.
package l1j.server.server.model.shop;

import l1j.server.server.templates.CShopItem;

final class ItemAmountData {
    private final CShopItem item;
    private final int count;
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
