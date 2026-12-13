// 드롭할 아이템의 생성 조건을 구성한다.
package l1j.server.server.shared.builder;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.shared.GameRandom;

public class DropItemBuilder {
	private int _itemId;
	private int	_min_enchant;
	private int _max_enchant;
	private int	_min;
	private int	_max;
	private int	_dice;

	public DropItemBuilder setItemId(int itemId){
		_itemId = itemId;
		return this;
	}

	public DropItemBuilder setMinCount(int minCount){
		_min = minCount;
		return this;
	}

	public DropItemBuilder setMaxCount(int maxCount){
		_max = maxCount;
		return this;
	}

	public DropItemBuilder setMinimumEnchant(int enchant){
		_min_enchant = enchant;
		return this;
	}

	public DropItemBuilder setMaximumEnchant(int enchant){
		_max_enchant = enchant;
		return this;
	}

	public DropItemBuilder setDice(int dice){
		_dice = dice;
		return this;
	}

	public boolean isWinning(int division){
		if(_dice <= 0)
			return true;

		if(division <= 0)
			division = 1;
		return GameRandom.nextInt(100000 / division) <= (_dice);
	}

    public CItem build(int x, int y, CMap map) {
        if (map == null || _min <= 0 || _max < _min || _max_enchant < _min_enchant) return null;
        try {
            var template = CObjectDB.GetItem(_itemId);
            if (template == null) return null;
            int enchant = _min_enchant == _max_enchant ? 0 : GameRandom.next(_min_enchant, _max_enchant);
            int count = GameRandom.next(_min, _max);
            return CGroundInventory.dropNewItem(new CLocation(x, y, map), template, count, enchant);
        } catch (RuntimeException failure) {
            failure.printStackTrace();
            return null;
        }
    }

	public CItem build(int x, int y, CMap m, int range){
		int cx 	= 0;
		int cy 	= 0;
		int idx	= 0;
		if(range <= 0)
			return build(x, y, m);

		do{
			if(idx++ > 10){
				cx = x;
				cy = y;
				break;
			}
			cx = x + (GameRandom.nextBoolean() ? -GameRandom.nextInt(range) : GameRandom.nextInt(range));
			cy = y + (GameRandom.nextBoolean() ? -GameRandom.nextInt(range) : GameRandom.nextInt(range));
		}while(!m.isPassable(cx, cy));
		return build(cx, cy, m);
	}

	public CItem build(int x, int y, short mapId, int range){
		return build(x, y, CWorldMap.getInstance().getMap(mapId), range);
	}

	public CItem build(CWorldObject obj, int range){
		return build(obj.getX(), obj.getY(), obj.getMapId(), range);
	}

	public CItem build(int left, int top, int right, int bottom, short mapId){
		int xw = (right - left) / 2;
		int yh = (bottom - top) / 2;
		return build(xw + left, yh + top, mapId, (xw + yh) / 2);
	}
}
