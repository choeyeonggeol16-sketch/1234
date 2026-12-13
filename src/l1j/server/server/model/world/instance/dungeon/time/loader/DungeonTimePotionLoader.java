// 던전 시간 충전 물약의 설정을 읽고 사용 요청을 처리한다.
package l1j.server.server.model.world.instance.dungeon.time.loader;

import java.util.HashMap;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.dungeon.time.DungeonTimePotion;

public class DungeonTimePotionLoader{
	private static volatile DungeonTimePotionLoader _instance;
	public static DungeonTimePotionLoader getInstance(){
		if(_instance == null)
			_instance = new DungeonTimePotionLoader();
		return _instance;
	}

	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}

	public static synchronized void reload(){
		_instance = new DungeonTimePotionLoader();
	}

	private HashMap<Integer, DungeonTimePotion> _potions;
	private DungeonTimePotionLoader(){
		_potions = load();
	}

	private HashMap<Integer, DungeonTimePotion> load(){
		HashMap<Integer, DungeonTimePotion> potions = new HashMap<Integer, DungeonTimePotion>(16);
		try (var rs = CDefinitionScript.open("dungeon_time_potion")) {
			while(rs.next()){
				DungeonTimePotion potion = DungeonTimePotion.newInstance()
                        .set_item_id(rs.getInt("item_id"))
                        .set_timer_id(rs.getInt("timer_id"));
				potions.put(potion.get_item_id(), potion);
			}
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load DungeonTimePotionLoader definition", failure);
		}

		return potions;
	}

	public boolean use_potion(User pc, CItem item){
		DungeonTimePotion potion = _potions.get(item.getItemId());
		if(potion != null){
			potion.use_potion(pc, item);
			return true;
		}
		return false;
	}

	public void dispose(){
		if(_potions != null){
			_potions.clear();
			_potions = null;
		}
	}
}
