// 경기장 함정 목록을 불러오고 무작위 함정을 고른다.
package l1j.server.server.model.character.combat.arena.loader;

import java.util.ArrayList;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.trap.AbstractTrap;
import l1j.server.server.shared.GameRandom;

public class CombatTrapsLoader{
	private static CombatTrapsLoader _instance;
	public static CombatTrapsLoader getInstance(){
		if(_instance == null)
			_instance = new CombatTrapsLoader();
		return _instance;
	}

	public static void release(){
		if(_instance != null){
			_instance.dispose();
			_instance = null;
		}
	}

	public static synchronized void reload() { _instance = new CombatTrapsLoader(); }

	private ArrayList<AbstractTrap> _traps;
	private CombatTrapsLoader(){
		_traps = load();
	}

	private ArrayList<AbstractTrap> load(){
		ArrayList<AbstractTrap> traps = new ArrayList<AbstractTrap>(4);
		try (var rs = CDefinitionScript.open("combat_traps")) {
			while(rs.next())
				traps.add(AbstractTrap.newInstance(rs));
		} catch (Exception failure) {
			throw new IllegalStateException("Cannot load CombatTrapsLoader definitions", failure);
		}
		return traps;
	}

	public AbstractTrap get(int index){
		return _traps.get(index);
	}

	public AbstractTrap to_rand_trap(){
		return get(GameRandom.next(_traps.size()));
	}

	public void dispose(){
		if(_traps != null){
			_traps.clear();
			_traps = null;
		}
	}
}
