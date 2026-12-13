// 하딘 던전에서 사용할 몬스터 배치 목록을 불러온다.
package l1j.server.server.model.world.instance.dungeon.hadin;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.HashMap;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.CSpawnUtil;

public class HadinSpawn {

	private static HadinSpawn _instance;

	public static HadinSpawn getInstance() {
		if (_instance == null) {
			_instance = new HadinSpawn();
		}
		return _instance;
	}

	private HadinSpawn() {}

	public void fillSpawnTable(int mapid, int type) {
		fillSpawnTable(mapid, type, false);
	}

	public ArrayList<CNPC> fillSpawnTable(int mapid, int type, boolean RT) {
		CNPCClassConst npcTemplate = null;
		CNPC field = null;
		ArrayList<CNPC> list = null;
		if(RT)
			list = new ArrayList<CNPC>();

		try (var rs = CDefinitionScript.open("spawnlist_hadin")) {
			int count = 0;
			while(rs.next()){
				if (type != rs.getInt("type")) continue;
				if(type >= 1 && type <= 3)
					count = 1;
				else
					count = 0;
				for(int i = 0 ; i <= count; i++){

				npcTemplate = CObjectDB.GetNPC(rs.getInt("npc_id"));
				if (npcTemplate != null) {
					try {
						field = CObjectDB.CreateNPC(rs.getInt("npc_id"));
						CSpawnUtil.initializeDungeonSpawn(field, npcTemplate, rs, mapid, true, 0, 0);
						if(field instanceof CDoor){
							CDoor fi = (CDoor) field;
							fi.setDoorId(rs.getInt("npc_id"));
							if(fi.getDoorId() == 900151 || fi.getDoorId() == 900153){
								fi.setDirection(0);
								fi.setLeftEdgeLocation(fi.getX());
								fi.setRightEdgeLocation(fi.getX());
							} else if(fi.getDoorId() == 900152 || fi.getDoorId() == 900154){
								fi.setDirection(1);
								fi.setLeftEdgeLocation(fi.getY());
								fi.setRightEdgeLocation(fi.getY());
							}
						}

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

	public ArrayList<CNPC> fillSpawnTable(int x, int y, int mapid, int type) {
		CNPCClassConst npcTemplate = null;
		CNPC field = null;
		ArrayList<CNPC> list = null;
		list = new ArrayList<CNPC>();
		try (var rs = CDefinitionScript.open("spawnlist_hadin")) {
			while(rs.next()){
				if (type != rs.getInt("type")) continue;
				for(int i = 0 ; i <= 1; i++){

				npcTemplate = CObjectDB.GetNPC(rs.getInt("npc_id"));
				if (npcTemplate != null) {
					try {
						field = CObjectDB.CreateNPC(rs.getInt("npc_id"));
						CSpawnUtil.initializeDungeonSpawn(field, npcTemplate, rs, mapid, false, x, y);
						CWorld.getInstance().storeAndEnterWorld(field);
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

	public HashMap<String, CNPC> fillSpawnTable2(int mapid, int type) {
		CNPCClassConst npcTemplate = null;
		CNPC field = null;
		HashMap<String, CNPC> list = null;
		list = new HashMap<String, CNPC>();
		try (var rs = CDefinitionScript.open("spawnlist_hadin")) {
			while(rs.next()){
				if (type != rs.getInt("type")) continue;
				npcTemplate = CObjectDB.GetNPC(rs.getInt("npc_id"));
				if (npcTemplate != null) {
					try {
						field = CObjectDB.CreateNPC(rs.getInt("npc_id"));
						CSpawnUtil.initializeDungeonSpawn(field, npcTemplate, rs, mapid, true, 0, 0);
						if(field instanceof CDoor){
							CDoor fi = (CDoor) field;
							fi.setDoorId(rs.getInt("npc_id"));
							fi.setDirection(0);
							fi.setLeftEdgeLocation(fi.getX());
							fi.setRightEdgeLocation(fi.getX());
						}

						CWorld.getInstance().storeAndEnterWorld(field);
						list.put(field.getSpawnLocation(), field);
					} catch (Exception e) {
						e.printStackTrace();
					}
				}
				npcTemplate = null;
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
