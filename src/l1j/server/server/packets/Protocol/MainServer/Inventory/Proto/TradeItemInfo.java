// 거래할 아이템의 속성과 수량을 패킷 필드로 구성한다.
package l1j.server.server.packets.Protocol.MainServer.Inventory.Proto;

import l1j.server.server.packets.Protocol.MainServer.Proto.ProtoWriter;

public final class TradeItemInfo {

    private Integer index;
    private Integer count;
    private Integer price;
    private ItemInfo itemInfo;
    private Integer tradeInfo;
    private Integer buyCount;

    private TradeItemInfo() {}
    public static TradeItemInfo newInstance() { return new TradeItemInfo(); }

    public TradeItemInfo set_index(int v)          { index = v; return this; }
    public TradeItemInfo set_count(int v)          { count = v; return this; }
    public TradeItemInfo set_price(int v)          { price = v; return this; }
    public TradeItemInfo set_item_info(ItemInfo v) { itemInfo = v; return this; }
    public TradeItemInfo set_trade_info(int v)     { tradeInfo = v; return this; }
    public TradeItemInfo set_buy_count(int v)      { buyCount = v; return this; }

    public void body(ProtoWriter w) {
        if (index != null)     w.int32(1, index);
        if (count != null)     w.int32(2, count);
        if (price != null)     w.int32(3, price);
        if (itemInfo != null) {
            w.msg(4);
            itemInfo.body(w);
            w.end();
        }
        if (tradeInfo != null) w.int32(5, tradeInfo);
        if (buyCount != null)  w.int32(6, buyCount);
    }
}
