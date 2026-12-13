package l1j.server.server.utils;

import l1j.server.server.model.item.CDefinitionScript;

import l1j.server.server.datatables.CObjectDB;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.world.instance.dungeon.orim.OrimController;
import l1j.server.server.ActionCodes;
import l1j.server.server.IdFactory;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.world.instance.dungeon.tower.bosscontroller.CDominanceSpawn;
import l1j.server.server.model.Instance.CFieldObject;
import l1j.server.server.model.Instance.CShopKeeper;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.shared.GameRandom;

public class CSpawnUtil {
	private static Logger _log = Logger.getLogger(CSpawnUtil.class.getName());

    /** Initialize an already-created dungeon NPC. Publication and door policy remain with the caller. */
    public static void initializeDungeonSpawn(CNPC field, CNPCClassConst npcTemplate, ResultSet rs,
            int mapid, boolean positionFromRow, int x, int y) throws SQLException {
        initializeFromRow(field, npcTemplate, CDefinitionScript.Row.jdbc(rs), mapid, positionFromRow, x, y);
    }

    public static void initializeDungeonSpawn(CNPC field, CNPCClassConst npcTemplate, CDefinitionScript.Rows rs,
            int mapid, boolean positionFromRow, int x, int y) throws SQLException {
        initializeFromRow(field, npcTemplate, rs, mapid, positionFromRow, x, y);
    }

    private static void initializeFromRow(CNPC field, CNPCClassConst npcTemplate, CDefinitionScript.Row rs,
            int mapid, boolean positionFromRow, int x, int y) throws SQLException {
        field.setId(IdFactory.getInstance().nextId());
        field.setX(positionFromRow ? rs.getInt("locx") : x);
        field.setY(positionFromRow ? rs.getInt("locy") : y);
        field.setMap((short) mapid);
        field.setHomeX(field.getX());
        field.setHomeY(field.getY());
        field.setHeading(rs.getInt("heading"));
        field.setLightSize(npcTemplate.getLightSize());
        field.refreshLight();
        field.setSpawnLocation(rs.getString("location"));
    }

	/** Legacy event spawns preserve direction, retry/sleep and the original last-candidate fallback. */
	public static void prepareLegacyEventSpawn(CNPC npc, int x, int y, short MapId, int Heading, int randomRange) throws InterruptedException {
		npc.setId(IdFactory.getInstance().nextId());
		npc.setMap(MapId);
		if (randomRange == 0) {
			npc.setLocation(x, y, MapId);
			npc.forwardPosition(Heading);
		} else {
			int tryCount = 0;
			do {
				tryCount++;
				npc.setX(x + GameRandom.spawnOffset(randomRange));
				npc.setY(y + GameRandom.spawnOffset(randomRange));
				if (npc.getMap().isInMap(npc.getX(), npc.getY()) && npc.getMap().isPassable(npc.getX(), npc.getY())) {
					break;
				}
				Thread.sleep(1);
			} while (tryCount < 50);
			if (tryCount >= 50) {
				npc.forwardPosition(Heading);
			}
		}
	}

	/** Publish only after any caller-specific door setup has completed. */
	public static void publishLegacyEventSpawn(CNPC npc, int Heading) {
		npc.setHomeX(npc.getX());
		npc.setHomeY(npc.getY());
		npc.setHeading(Heading);

		CWorld.getInstance().storeAndEnterWorld(npc);


		npc.refreshLight();
		npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
	}

	private static boolean isPassableSpawnTile(CNPC npc) {
		final CMap map = npc.getMap();
		final int x = npc.getX();
		final int y = npc.getY();
		return map.isInMap(x, y) && map.isPassable(x, y);
	}

	/** Same near-player placement for the three legacy spawn entrypoints. */
	private static void preparePlayerSpawn(CNPC npc, User pc, int randomRange) {
		npc.setId(IdFactory.getInstance().nextId());
		npc.setMap(pc.getMapId());
		if (randomRange == 0) {
			npc.CopyPositionFrom(pc);
			npc.forwardPosition(pc.getHeading());
		} else {
			int tryCount = 0;
			do {
				tryCount++;
				npc.setX(pc.getX() + GameRandom.spawnOffset(randomRange));
				npc.setY(pc.getY() + GameRandom.spawnOffset(randomRange));
				if (isPassableSpawnTile(npc)) {
					break;
				}
			} while (tryCount < 50);

			if (tryCount >= 50) {
				npc.CopyPositionFrom(pc);
				npc.forwardPosition(pc.getHeading());
			}
		}

		npc.setHomeX(npc.getX());
		npc.setHomeY(npc.getY());
		npc.setHeading(pc.getHeading());
	}

	/** Coordinate spawns retain their original sleep, direction and fallback. */
	private static void prepareCoordinateSpawn(CNPC npc, int x, int y, short map, int randomRange) throws InterruptedException {
		npc.setId(IdFactory.getInstance().nextId());
		npc.setMap(map);
		if (randomRange == 0) {
			npc.setLocation(x, y, map);
			npc.forwardPosition(5);
		} else {
			int tryCount = 0;
			do {
				tryCount++;
				npc.setX(x + GameRandom.spawnOffset(randomRange));
				npc.setY(y + GameRandom.spawnOffset(randomRange));
				if (isPassableSpawnTile(npc)) {
					break;
				}
				Thread.sleep(1);
			} while (tryCount < 50);

			if (tryCount >= 50) {
				npc.setLocation(x, y, map);
				npc.forwardPosition(5);
			}
		}
	}

	public static CNPC spawnAndGet(User pc, int npcId, int randomRange, int timeMillisToDelete) {
		CNPC npc = null;
		try {
			npc = CObjectDB.CreateNPC(npcId);
			preparePlayerSpawn(npc, pc, randomRange);

			if (!CDominanceSpawn.EnterConfiguredOrRegular(npc)) {
                npc.dispose();
                return null;
            }
			
			if (npcId == 181164) { //기르타스 큰화염
			    SC_WorldPutObject.broadcastNpc(npc);
			    SC_DoActionGFX.broadcast(npc, 4);
			    npc.setStatus(4); 
			    SC_WorldPutObject.broadcastNpc(npc);
			    SC_DoActionGFX.broadcast(npc, 0);
			    npc.setStatus(0);
			    SC_WorldPutObject.broadcastNpc(npc);
			    SC_DoActionGFX.broadcast(npc, 8);
			    npc.setStatus(8);
			}
			npc.getNpcTemplate().doBornNpc(npc);
			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		return npc;
	}
	
	public static CNPC spawn(User pc, int npcId, int randomRange, int timeMillisToDelete, int d) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			preparePlayerSpawn(npc, pc, randomRange);

			CWorld.getInstance().storeAndEnterWorld(npc);

			if (npcId == 181164) { // 기르타스 큰화염
				SC_WorldPutObject.broadcastNpc(npc);
				SC_DoActionGFX.broadcast(npc, 4);
				npc.setStatus(4); 
				SC_WorldPutObject.broadcastNpc(npc);
				SC_DoActionGFX.broadcast(npc, 0);
				npc.setStatus(0);
				SC_WorldPutObject.broadcastNpc(npc);
				SC_DoActionGFX.broadcast(npc, 8);
				npc.setStatus(8);
			}
			npc.getNpcTemplate().doBornNpc(npc);
			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
			return npc; 
		} catch (Exception e) {
			e.printStackTrace();
		}
		return null;
	}

	public static void spawn(User pc, int npcId, int randomRange, int timeMillisToDelete) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			preparePlayerSpawn(npc, pc, randomRange);

			if (!CDominanceSpawn.EnterConfiguredOrRegular(npc)) {
                npc.dispose();
                return;
            }
			
			if (npcId == 181164) { //기르타스 큰화염
			    SC_WorldPutObject.broadcastNpc(npc);
			    SC_DoActionGFX.broadcast(npc, 4);
			    npc.setStatus(4); 
			    SC_WorldPutObject.broadcastNpc(npc);
			    SC_DoActionGFX.broadcast(npc, 0);
			    npc.setStatus(0);
			    SC_WorldPutObject.broadcastNpc(npc);
			    SC_DoActionGFX.broadcast(npc, 8);
			    npc.setStatus(8);
			}
			npc.getNpcTemplate().doBornNpc(npc);
			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
	
	public static void spawngmcmd(User pc, int npcId) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());
			npc.setMap(pc.getMapId());
			npc.CopyPositionFrom(pc);
			
			npc.setHomeX(pc.getX());
			npc.setHomeY(pc.getY());
			npc.setHeading(pc.getHeading());

			if (!CDominanceSpawn.EnterConfiguredOrRegular(npc)) {
                npc.dispose();
                return;
            }
			
			

			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	/** 엔피씨를 스폰한다
	 * @param x @param y @param map @param npcId @param randomRange
	 * @param timeMillisToDelete @param movemap (이동시킬 맵을 설정한다 - 안타레이드) */
	public static void spawn2(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int movemap) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			prepareCoordinateSpawn(npc, x, y, map, randomRange);

			showSpawnAction(npc, false);
				npc.setHomeX(npc.getX());
				npc.setHomeY(npc.getY());
				npc.setHeading(5);
			
			
			if(npcId == 900007 || npcId == 900008 || npcId == 900036 || npcId == 900037 || npcId == 900219 || npcId == 5101 || npcId == 5102){ // 이동할 맵 셋팅
				CFieldObject fobj = (CFieldObject)npc;
				fobj.setMoveMapId(movemap);
			}

			CWorld.getInstance().storeAndEnterWorld(npc);
			if (npc.getNpcId() == 460000365) {
			npc.getNpcTemplate().doBornNpc(npc);
			}
			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
	
	public static void spawn3(int x, int y, short MapId, int Heading, int npcId, int randomRange, boolean isUsePainwand,
			int timeMillisToDelete) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());
			npc.setMap(MapId);
			if (randomRange == 0) {
				npc.forwardPosition(Heading);
			} else {
				int tryCount = 0;
				do {
					tryCount++;
					npc.setX(x + GameRandom.spawnOffset(randomRange));
					npc.setY(y + GameRandom.spawnOffset(randomRange));
					if (isPassableSpawnTile(npc)) {
						break;
					}
					Thread.sleep(1L);
				} while (tryCount < 50);

				if (tryCount >= 50) {
					npc.forwardPosition(Heading);
				}
			}

			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(Heading);
			CWorld.getInstance().storeAndEnterWorld(npc);

			npc.refreshLight();
			npc.startChat(0);
			if (timeMillisToDelete > 0) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			_log.log(Level.SEVERE, "CSpawnUtil[]Error6", e);
		}
	}
	
    private static void showSpawnAction(CNPC npc, boolean fieldBoss) {
        final int action;
        switch (npc.getNpcId()) {
            case 900007, 900015, 900036, 900219 -> action = ActionCodes.ACTION_AxeWalk;
            case 460000365 -> {
                if (!fieldBoss) return;
                action = 95;
            }
            default -> { return; }
        }
        try (var shared = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                SC_DoActionGFX.nativeWriter(npc.getId(), action), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            try (var neighbors = CWorld.getInstance().GetNeighborUsers(npc, -1)) {
                for (int index = 0; index < neighbors.size(); index++) {
                    final User player = neighbors.get(index);
                    npc.onPerceive(player);
                    l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(shared, player);
                }
            }
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "NPC spawn/action visual send failed", failure);
        }
    }

	public static CMonster spawnfieldboss(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int movemap) {
		CNPC npc = null;
		try {
			npc = CObjectDB.CreateNPC(npcId);
			prepareCoordinateSpawn(npc, x, y, map, randomRange);

			showSpawnAction(npc, true);
			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(5);
			
			if(npcId == 900007 || npcId == 900008 || npcId == 900036 || npcId == 900037 || npcId == 900219 || npcId == 5101 || npcId == 5102){ // 이동할 맵 셋팅
				CFieldObject fobj = (CFieldObject)npc;
				fobj.setMoveMapId(movemap);
			}

			CWorld.getInstance().storeAndEnterWorld(npc);
			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
			
		} catch (Exception e) {
			e.printStackTrace();
		}
		return npc instanceof CMonster ? (CMonster)npc : null;
	}
	
	/** 이 벤 트 커 멘 드 **/
	public static CNPC Gmspawn(int npcId, int x, int y, short mapid,
			int heading, int timeMinToDelete) {
		CNPC npc = null;
		try {
			npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());
			npc.setMap(mapid);
			npc.setX(x);
			npc.setY(y);
			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(heading);

			if (!CDominanceSpawn.EnterConfiguredOrRegular(npc)) {
                npc.dispose();
                return null;
            }

			if (0 < timeMinToDelete) {
				npc.startTimedDelete(timeMinToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		return npc;
	}
	
	public static void spawn10(int x, int y, short map, int heading,
			int npcId, int timeMillisToDelete, CPledge clan) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());					
			npc.setMap(map);
			npc.setLocation(x, y, map);
			npc.forwardPosition(heading);
			
			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(heading);
			if (npc instanceof CShopKeeper) {
				CShopKeeper mer = (CShopKeeper) npc;
				mer.setNameId(clan.getClanName());
				mer.setClanid(clan.getClanId());
				mer.setClanname(clan.getClanName());
			}

			CWorld.getInstance().storeAndEnterWorld(npc);

			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	
	public static void spawn5(int x, int y, short MapId, int Heading, int npcId, int randomRange, boolean isUsePainwand) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());
			npc.setMap(MapId);
			if (randomRange == 0) {
				npc.forwardPosition(Heading);
			} else {
				int tryCount = 0;
				do {
					tryCount++;
					npc.setX(x + GameRandom.spawnOffset(randomRange));
					npc.setY(y + GameRandom.spawnOffset(randomRange));
					if (isPassableSpawnTile(npc)) {
						break;
					}
					Thread.sleep(1);
				} while (tryCount < 50);

				if (tryCount >= 50) {
					npc.forwardPosition(Heading);
				}
			}

			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(npc.getHeading());
			CWorld.getInstance().storeAndEnterWorld(npc);

			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시

			if (npc.getMapId() == 9101) {
				if (npcId == 91240) {
					if (Heading == 4)
						OrimController.getInstance().setShell1(npc);
					else
						OrimController.getInstance().setShell2(npc);
				} else if ((npcId != 91222) && (npcId != 91233) && (npcId != 91235) && (npcId != 91243)) {
					OrimController.getInstance().addMonList(npc);
				}
			}

		} catch (Exception e) {
			_log.log(Level.SEVERE, "CSpawnUtil[]Error3", e);
		}
	}
	
	public static void spawn(CNPC pc, int npcId, int randomRange) {
		spawn(pc, npcId, randomRange, 0);
	}
	
	//타임밀리
	public static void spawn6(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int movemap) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());
			npc.setMap(map);
			if (randomRange == 0) {
				npc.setLocation(x, y, map);
				npc.forwardPosition(5);
			} else {
				int tryCount = 0;
				do {
					tryCount++;
					npc.setX(x + GameRandom.spawnOffset(randomRange));
					npc.setY(y + GameRandom.spawnOffset(randomRange));
					if (isPassableSpawnTile(npc)) {
						break;
					}
					Thread.sleep(1);
				} while (tryCount < 50);

				if (tryCount >= 50) {
					npc.setLocation(x, y, map);
					npc.forwardPosition(5);
				}
			}

			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(4);

			CWorld.getInstance().storeAndEnterWorld(npc);

			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	
	public static CNPC spawnCount(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int count) {
		CNPC npc = null;
		try {
			for (int i = 0; i < count; i++) {
				npc = CObjectDB.CreateNPC(npcId);
				npc.setId(IdFactory.getInstance().nextId());
				npc.setMap(map);
				if (randomRange == 0) {
					npc.setLocation(x, y, map);
					npc.forwardPosition(5);
				} else {
					int tryCount = 0;
					do {
						tryCount++;
						npc.setX(x + GameRandom.spawnOffset(randomRange));
						npc.setY(y + GameRandom.spawnOffset(randomRange));
						if (isPassableSpawnTile(npc)) {
							break;
						}
						Thread.sleep(1);
					} while (tryCount < 50);

					if (tryCount >= 50) {
						npc.setLocation(x, y, map);
						npc.forwardPosition(5);
					}
				}

				npc.setHomeX(npc.getX());
				npc.setHomeY(npc.getY());
				npc.setHeading(6);

				if (npcId == 45545 || npcId == 45516 || npcId == 45529 ) {
					CMonster mon = (CMonster) npc;
					mon.setMovementDistance(15);
				}

				CWorld.getInstance().storeAndEnterWorld(npc);

				npc.refreshLight();
				npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
				if (0 < timeMillisToDelete) {
					npc.startTimedDelete(timeMillisToDelete);  
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		return npc;
	}

	
	public static void spawn(CNPC pc, int npcId, int randomRange, int timeMillisToDelete) {
		try {
			CNPC npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());
			npc.setMap(pc.getMapId());

			if (randomRange == 0) {
				npc.CopyPositionFrom(pc);
				npc.forwardPosition(pc.getHeading());
			} else {
				int tryCount = 0;
				do {
					tryCount++;
					npc.setX(pc.getX() + GameRandom.spawnOffset(randomRange));
					npc.setY(pc.getY() + GameRandom.spawnOffset(randomRange));
					if (isPassableSpawnTile(npc)) {
						break;
					}
					Thread.sleep(1);
				} while (tryCount < 50);

				if (tryCount >= 50) {
					npc.CopyPositionFrom(pc);
					npc.forwardPosition(pc.getHeading());
				}
			}
			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(pc.getHeading());
			
			CWorld.getInstance().storeAndEnterWorld(npc);
			
			npc.refreshLight();
			npc.startChat(CNPC.CHAT_TIMING_APPEARANCE); // 채팅 개시
			
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	

	public static void spawn(User pc, int i, int j, int k, boolean b) {
		// TODO Auto-generated method stub
		
	}
}