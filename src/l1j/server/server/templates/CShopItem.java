// 상점에서 거래하는 아이템과 가격을 나타낸다.
package l1j.server.server.templates;

import l1j.server.server.datatables.CObjectDB;

public class CShopItem {
	private final int _itemId;

	private final CItemConstInfo _item;

	private final int _price;

	private final int _packCount;

	private final int _enchant;

	private volatile int _count;

	private boolean timeLimit;

	private int npcid;

	public CShopItem(int itemId, int price, int packCount) {
		this(itemId, price, packCount, 0, false);
	}

	public CShopItem(int itemId, int price, int packCount, int enchant, boolean timeLimit) {
		_itemId = itemId;
		_item = CObjectDB.GetItem(itemId);
		_price = price;
		_packCount = packCount;
		_enchant = enchant;
		_count = 1;
		this.timeLimit = timeLimit;
	}

	public int get_count() {
		return _count;
	}

	public void set_count(int _count) {
		this._count = _count;
	}

	public int getItemId() {
		return _itemId;
	}

	public CItemConstInfo getItem() {
		return _item;
	}

	public int getPrice() {
		return _price;
	}

	public int getPackCount() {
		return _packCount;
	}
	public int getEnchant() {
		return _enchant;
	}

	public int getCount() {
		return _count;
	}

	public void setCount(int i) {
		_count = i;
	}

	public boolean isTimeLimit() {
		return timeLimit;
	}

	public void setTimeLimit(boolean timeLimit) {
		this.timeLimit = timeLimit;
	}

	public void setNpcId(int i){
		npcid = i;
	}

	public int getNpcId(){
		return npcid;
	}
}
