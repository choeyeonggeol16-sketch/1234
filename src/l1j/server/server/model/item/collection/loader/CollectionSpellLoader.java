// 봉인 캐릭터의 스킬 목록 표시에 필요한 정보를 불러온다.
package l1j.server.server.model.item.collection.loader;

import java.util.HashMap;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.item.collection.CollectionSpell;

public class CollectionSpellLoader {
	private static CollectionSpellLoader _instance;
	public static CollectionSpellLoader getInstance(){
		if(_instance == null)
			_instance = new CollectionSpellLoader();
		return _instance;
	}

	public static void release(){

	}

	private HashMap<Integer, CollectionSpell> _spells;
	private CollectionSpellLoader(){
		CollectionSpell			sp		= null;
		_spells						= new HashMap<Integer, CollectionSpell>(256);
		try (var rs = CDefinitionScript.open("mjct_spellicon")) {
			while(rs.next()){
				sp 			= new CollectionSpell();
				sp.id		= rs.getInt("spellId") + 1;
				sp.name		= rs.getString("name");
				sp.icon		= rs.getInt("icon");
				sp.xicon	= rs.getInt("xicon");
				_spells.put(sp.id, sp);
			}

		} catch (Exception e) {
            throw new IllegalStateException("Cannot load collection spell definition", e);
        }
	}

	public CollectionSpell get(int i){
		return _spells.get(i);
	}

	public void clear(){
		if(_spells != null){
			_spells.clear();
			_spells = null;
		}
	}
}
