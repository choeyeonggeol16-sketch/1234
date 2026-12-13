// 아덴 상점의 판매 상품 정보를 관리한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.datatables;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CAdenShopItem;
import l1j.server.server.templates.CItemConstInfo;

public class AdenShopTable {

	private static volatile AdenShopTable _instance;

	private final HashMap<Integer, CAdenShopItem> _allShops = new HashMap<Integer, CAdenShopItem>();

	public static int data_length = 0;

	public static AdenShopTable getInstance() {
		if (_instance == null) {
			_instance = new AdenShopTable();
		}
		return _instance;
	}

	public static synchronized void reload() {
		_instance = new AdenShopTable();
	}

	private AdenShopTable() {
		loadShops();
	}

	private void loadShops() {
		data_length = 0;
		try (var rs = CDefinitionScript.open("shop_aden")) {
			while (rs.next()) {
				int id = rs.getInt("id");
				int itemid = rs.getInt("itemid");
				int price = rs.getInt("price");
				int type = rs.getInt("type");
				int status = rs.getInt("status");
				String html = rs.getString("html");
				int pack = rs.getInt("pack");
				if (type < 2 || type > 5)
					type = 5;
				_allShops.put(itemid, new CAdenShopItem(id, itemid, price, pack,
						html, status, type));

				CItemConstInfo item = CObjectDB.GetItem(itemid);
				String itemname = item.getName();
				if (pack > 1)
					itemname = itemname + "(" + pack + ")";
				if (item.getMaxUseTime() > 0)
					itemname = itemname + " [" + item.getMaxUseTime() + "]";
				data_length += 30;
				data_length += itemname.getBytes("UTF-16LE").length + 2;
				if (!html.equalsIgnoreCase("")) {
					byte[] test = html.getBytes("MS949");
					for (int i = 0; i < test.length;) {
						if ((test[i] & 0xff) >= 0x7F)
							i += 2;
						else
							i += 1;
						data_length += 2;
					}
				}
			}
		} catch (Exception e) {
			throw new IllegalStateException("Cannot load shop_aden definition", e);
		}
	}

	public CAdenShopItem get(int itemid) {
		return _allShops.get(itemid);
	}

	public int Size() {
		return _allShops.size();
	}

	public Collection<CAdenShopItem> toArray() {
		ArrayList<CAdenShopItem> list = new ArrayList<CAdenShopItem>(_allShops.values());
		Collections.sort(list);
		return list;
	}

}
