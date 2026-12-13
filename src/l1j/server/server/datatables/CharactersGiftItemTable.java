// 캐릭터에게 지급할 선물 아이템을 관리한다.
package l1j.server.server.datatables;

import gnu.trove.map.TIntObjectMap;
import gnu.trove.map.hash.TIntObjectHashMap;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

import l1j.server.server.model.item.CDefinitionScript;

public class CharactersGiftItemTable {

	private static final Logger _log = Logger.getLogger(CharactersGiftItemTable.class.getName());

	private static volatile CharactersGiftItemTable _instance;

	private final TIntObjectMap<List<Item>> _itemList = new TIntObjectHashMap<>();

	public static CharactersGiftItemTable getInstance() {
		if (_instance == null) {
			synchronized (CharactersGiftItemTable.class) {
				if (_instance == null) {
					_instance = new CharactersGiftItemTable();
				}
			}
		}
		return _instance;
	}

	public static synchronized void reload() {
		_instance = new CharactersGiftItemTable();
	}

	private CharactersGiftItemTable() {
		loadItems();
	}

	private void loadItems() {
		try (var rs = CDefinitionScript.open("levelup_quests_item")) {

			synchronized (_itemList) {
				_itemList.clear();
				while (rs.next()) {
					int level = rs.getInt("level");

					Item item = new Item();
					item.setType(rs.getInt("type"));
					item.setItemName(rs.getString("item_name"));
					item.setItemId(rs.getInt("item_id"));
					item.setCount(rs.getInt("count"));
					item.setEnchant(rs.getInt("enchant"));
					item.setAttrLevel(rs.getInt("attrlevel"));
					item.setBless(rs.getInt("bless"));

					List<Item> list = _itemList.get(level);
					if (list == null) {
						list = new ArrayList<>();
						_itemList.put(level, list);
					}
					list.add(item);
				}
			}
			_log.config("캐릭터 레벨별 지급 아이템 설정 " + _itemList.size() + "개 레벨 구간 로드 완료");
		} catch (SQLException e) {
			throw new IllegalStateException("Cannot load levelup_quests_item definition", e);
		}
	}

	public Item[] getItems(int level) {
		synchronized (_itemList) {
			List<Item> result = _itemList.get(level);
			if (result == null || result.isEmpty()) {
				return null;
			}
			return result.toArray(new Item[result.size()]);
		}
	}

	public static class Item {
		private int type;
		private String itemName;
		private int itemId;
		private int count;
		private int enchant;
		private int attrLevel;
		private int bless;

		public int getType() {
			return type;
		}
		public void setType(int type) {
			this.type = type;
		}
		public String getItemName() {
			return itemName;
		}
		public void setItemName(String itemName) {
			this.itemName = itemName;
		}
		public int getItemId() {
			return itemId;
		}
		public void setItemId(int itemId) {
			this.itemId = itemId;
		}
		public int getCount() {
			return count;
		}
		public void setCount(int count) {
			this.count = count;
		}
		public int getEnchant() {
			return enchant;
		}
		public void setEnchant(int enchant) {
			this.enchant = enchant;
		}
		public int getAttrLevel() {
			return attrLevel;
		}
		public void setAttrLevel(int attrLevel) {
			this.attrLevel = attrLevel;
		}
		public int getBless() {
			return bless;
		}
		public void setBless(int bless) {
			this.bless = bless;
		}
	}
}
