// 보물 상자의 외형과 개방 조건을 구성한다.
package l1j.server.server.shared.builder;

import l1j.server.server.IdFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.item.treasure.CTreasureChest;
import l1j.server.server.model.item.treasure.TreasureChestAttackFilter;
import l1j.server.server.model.item.treasure.TreasureChestCompensator;
import l1j.server.server.model.item.treasure.TreasureChestOpenFilter;

public class TreasureChestBuilder {
	private String 						_name;
	private int							_gfx;
	private int							_key;
	private TreasureChestOpenFilter 	_ofilter;
	private TreasureChestAttackFilter	_afilter;
	private TreasureChestCompensator	_compensator;
	public TreasureChestBuilder setName(String s){
		_name = s;
		return this;
	}

	public TreasureChestBuilder setGfx(int i){
		_gfx = i;
		return this;
	}

	public TreasureChestBuilder setKey(int i){
		_key = i;
		return this;
	}

	public int getKey(){
		return _key;
	}

	public TreasureChestBuilder setOpenFilter(TreasureChestOpenFilter filter){
		_ofilter = filter;
		return this;
	}

	public TreasureChestBuilder setAttackFilter(TreasureChestAttackFilter afilter){
		_afilter = afilter;
		return this;
	}

	public TreasureChestBuilder setCompensator(TreasureChestCompensator compensator){
		_compensator = compensator;
		return this;
	}

	public CTreasureChest build(int x, int y, int h, short mapId){
		CTreasureChest chest = new CTreasureChest(
				IdFactory.getInstance().nextId(), _name, _gfx, x, y, h, mapId, _ofilter, _afilter, _compensator);
		CWorld.getInstance().storeAndEnterWorld(chest);
		_ofilter 		= null;
		_afilter 		= null;
		_compensator 	= null;
		return chest;
	}
}
