// 몽환의 섬 던전의 몬스터 배치 정보를 불러온다.
package l1j.server.server.model.world.instance.dungeon.fanstasyisland;

import java.sql.SQLException;
import java.util.ArrayList;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.CSpawnUtil;

public class FantasyIslandSpawn {
	private static FantasyIslandSpawn _instance;

	public static FantasyIslandSpawn getInstance() {
		if (_instance == null) {
			_instance = new FantasyIslandSpawn();
		}
		return _instance;
	}

	private FantasyIslandSpawn() {}

	public void fillSpawnTable(int mapid, int type) {
		fillSpawnTable(mapid, type, false);
	}

	public ArrayList<CNPC> fillSpawnTable(int mapid, int type, boolean RT) {
		CNPCClassConst npcTemplate = null;
		CNPC field = null;
		ArrayList<CNPC> list = null;
		if(RT)
			list = new ArrayList<CNPC>();

		try (var rs = CDefinitionScript.open("spawnlist_fantasyisland")) {
			int count = 0;
			while(rs.next()){
				if (type != rs.getInt("type")) continue;
				if(type >= 2 && type <= 5)
					count = 1;
				else
					count = 0;
				for(int i = 0 ; i <= count; i++){

				npcTemplate = CObjectDB.GetNPC(rs.getInt("npc_id"));
				if (npcTemplate != null) {
					try {
						field = CObjectDB.CreateNPC(rs.getInt("npc_id"));
						CSpawnUtil.initializeDungeonSpawn(field, npcTemplate, rs, mapid, true, 0, 0);
						CWorld.getInstance().storeAndEnterWorld(field);
						if(RT)
							list.add(field);
					} catch (Exception e) {
						e.printStackTrace();
					}
				}
				npcTemplate = null;
				}
			}
		} catch (SQLException e) {
			e.printStackTrace();
		} catch (SecurityException e) {
			e.printStackTrace();
		} catch (IllegalArgumentException e) {
			e.printStackTrace();
		}

		return list;
	}
}
