// 아덴 상점에서 판매하는 상품 정보를 담는다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

import l1j.server.server.datatables.CObjectDB;

public class CAdenShopItem implements Comparable<CAdenShopItem>{
	private int _id;
	private final int _itemId;

	private final CItemConstInfo _item;

	private int _price;

	private final int _packCount;

	private int _count;

	private String _html;

	private int _status;

	private int _type;

	public CAdenShopItem(int id, int itemId, int price, int packCount, String html,
			int status, int type) {
		_id = id;
		_itemId = itemId;
		_item = CObjectDB.GetItem(itemId);
		_price = price;
		_packCount = packCount;
		_html = html;
		_count = 1;
		_status = status;
		_type = type;
	}

	public int getItemId() {
		return _itemId;
	}

	public CItemConstInfo getItem() {
		return _item;
	}

	public void setPrice(int i) {
		_price = i;
	}

	public int getPrice() {
		return _price;
	}

	public int getPackCount() {
		return _packCount;
	}

	public int getCount() {
		return _count;
	}

	public void setCount(int i) {
		_count = i;
	}

	public String getHtml() {
		return _html;
	}

	public int getStatus() {
		return _status;
	}

	public int getType() {
		return _type;
	}

	@Override
	public int compareTo(CAdenShopItem o) {
		if(_id > o._id) return 1;
		else if(_id < o._id) return -1;
		return 0;
	}
}
