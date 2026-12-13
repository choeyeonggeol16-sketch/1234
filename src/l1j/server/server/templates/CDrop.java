// 아이템 드롭 수량과 확률을 정의한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.templates;

public class CDrop {
	int _mobId;
	int _itemId;
	int _min;
	int _max;
	int _chance;

	public CDrop(int mobId, int itemId, int min, int max, int chance) {
		_mobId = mobId;
		_itemId = itemId;
		_min = min;
		_max = max;
		_chance = chance;
	}

	public int getChance() {
		return _chance;
	}

	public int getItemid() {
		return _itemId;
	}

	public int getMax() {
		return _max;
	}

	public int getMin() {
		return _min;
	}

	public int getMobid() {
		return _mobId;
	}

}
