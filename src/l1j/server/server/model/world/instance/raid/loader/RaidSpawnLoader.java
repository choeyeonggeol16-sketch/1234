// 레이드에 등장하는 몬스터의 배치 정보를 불러온다.
package l1j.server.server.model.world.instance.raid.loader;

import java.util.ArrayList;
import java.util.HashMap;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.raid.spawn.RaidNpcSpawn;

public class RaidSpawnLoader {
    private static volatile RaidSpawnLoader _instance;

    public static RaidSpawnLoader getInstance() {
        RaidSpawnLoader current = _instance;
        if (current != null) return current;
        synchronized (RaidSpawnLoader.class) {
            if (_instance == null) _instance = new RaidSpawnLoader();
            return _instance;
        }
    }

    public static synchronized void release() {
        _instance = null;
    }

    public static synchronized void reload() {
        _instance = new RaidSpawnLoader();
    }

	private HashMap<Integer, ArrayList<RaidNpcSpawn>> _spawns;
	private RaidSpawnLoader(){
		load();
	}

	private void load(){
		RaidNpcSpawn		spawn		= null;
		ArrayList<RaidNpcSpawn> list	= null;
		_spawns							= new HashMap<Integer, ArrayList<RaidNpcSpawn>>(4);

		try (var rs = CDefinitionScript.open("mjraid_spawns")) {
			while(rs.next()){
				spawn = new RaidNpcSpawn();
				if(spawn.setInformation(rs)){
					list = _spawns.get(spawn.getId());
					if(list == null){
						list = new ArrayList<RaidNpcSpawn>();
						_spawns.put(spawn.getId(), list);
					}

					list.add(spawn);
				}
			}
		} catch (Exception e) { throw new IllegalStateException("Cannot load raid definitions", e); }
	}

	public ArrayList<RaidNpcSpawn> get(int i){
		return _spawns.get(i);
	}

}
