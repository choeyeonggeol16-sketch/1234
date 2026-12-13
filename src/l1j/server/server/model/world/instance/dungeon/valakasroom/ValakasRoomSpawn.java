// 발라카스 전투 구역에 몬스터를 배치하고 사용이 끝난 방을 정리한다.
package l1j.server.server.model.world.instance.dungeon.valakasroom;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.cleanup.MapCleaner;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.templates.CNPCClassConst;

public class ValakasRoomSpawn {
    private static final Logger LOG = Logger.getLogger(ValakasRoomSpawn.class.getName());
	private static final ValakasRoomSpawn INSTANCE = new ValakasRoomSpawn();

	public static ValakasRoomSpawn getInstance() {
		return INSTANCE;
	}

	private ValakasRoomSpawn() {}

    static boolean hasPlayers(CInstantZone<?> zone) {
        for (CWorldObject obj : CWorld.getInstance().getMapObjects(zone.mapId())) {
            if (obj instanceof User && obj.getMap() == zone.map()) return true;
        }
        return false;
    }

    static void clearRoom(CInstantZone<?> zone) {
        CWorld world = CWorld.getInstance();
        for (CWorldObject obj : world.snapshotZoneOccupants(zone.map())) {
            if (obj.getMap() != zone.map() || CInstantZoneManager.isPlayerCompanion(obj)) continue;
            try {
                if (obj instanceof CNPC npc) {
                    npc.deleteMe();
                } else if (obj instanceof User pc) {
                    CIOThreadCallback.getInstance().completeSession(pc.getNetConnection(), () -> {
                        if (zone.ownsMap() && pc.getMap() == zone.map() && !pc.get_teleport())
                            pc.TeleportToLocation(33705, 32504, 4, 5, 169, true, false);
                    });
                }
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Valakas room cleanup failed for object " + obj.getId(), failure);
                if (obj instanceof CNPC npc && npc.isDestroyed() && world.findObject(npc.getId()) == npc)
                    world.leaveAndRemoveObject(npc);
            }
        }
        MapCleaner.removeGroundItems(zone.map());
    }

	public void fillSpawnTable(int mapid, int type) {
		fillSpawnTable(mapid, type, false);
	}

	public ArrayList<CNPC> fillSpawnTable(int mapid, int type, boolean RT) {
		return fillSpawnTable(mapid, type, RT, false);
	}

	ArrayList<CNPC> fillRequiredSpawnTable(int mapid, int type) {
		return fillSpawnTable(mapid, type, true, true);
	}

	private ArrayList<CNPC> fillSpawnTable(int mapid, int type, boolean RT, boolean required) {
		CNPCClassConst npcTemplate = null;
		CNPC field = null;
		ArrayList<CNPC> list = null;
		if(RT)
			list = new ArrayList<CNPC>();

		try (var rs = CDefinitionScript.open("spawnlist_valakas_room")) {
			while(rs.next()){
                if (type != rs.getInt("type")) continue;

				npcTemplate = CObjectDB.GetNPC(rs.getInt("npc_id"));
				if (npcTemplate != null) {
					try {
						field = CObjectDB.CreateNPC(rs.getInt("npc_id"));
						field.setId(IdFactory.getInstance().nextId());
						field.setX(rs.getInt("locx"));
						field.setY(rs.getInt("locy"));
						field.setMap((short) mapid);
						if(field instanceof CDoor){
							CDoor door = (CDoor) field;
							door.setDoorId(rs.getInt("npc_id"));
							if(door.getDoorId() == 7210013){
								door.setDirection(1);
								door.setLeftEdgeLocation(32999);
								door.setRightEdgeLocation(33001);
							}else if(door.getDoorId() == 7210014){
								door.setDirection(1);
								door.setLeftEdgeLocation(33051);
								door.setRightEdgeLocation(33053);
							}else if(door.getDoorId() == 7210015){
								door.setDirection(0);
								door.setLeftEdgeLocation(32734);
								door.setRightEdgeLocation(32738);
							}
						}
						field.setHomeX(field.getX());
						field.setHomeY(field.getY());
						field.setHeading(rs.getInt("heading"));
						field.setLightSize(npcTemplate.getLightSize());
						field.refreshLight();
						CWorld.getInstance().storeAndEnterWorld(field);
						if(RT)
							list.add(field);
					} catch (Exception e) {
						if (required) throw new IllegalStateException("Valakas spawn failed for type " + type, e);
						e.printStackTrace();
					}
				} else if (required) {
					throw new IllegalStateException("Missing Valakas NPC template " + rs.getInt("npc_id"));
				}
				npcTemplate = null;
			}
		} catch (SQLException e) {
			if (required) throw new IllegalStateException("Valakas spawn table unavailable", e);
			e.printStackTrace();
		} catch (SecurityException e) {
			if (required) throw new IllegalStateException("Valakas spawn table unavailable", e);
			e.printStackTrace();
		} catch (IllegalArgumentException e) {
			if (required) throw new IllegalStateException("Valakas spawn table unavailable", e);
			e.printStackTrace();
		}

		if (required && list.isEmpty()) throw new IllegalStateException("Missing Valakas spawn type " + type);
		return list;
	}
}
