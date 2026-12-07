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
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.world.instance.dungeon.tower.bosscontroller.CDominanceSpawn;
import l1j.server.server.model.Instance.L1FieldObjectInstance;
import l1j.server.server.model.Instance.L1MerchantInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.templates.L1Npc;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.shared.GameRandom;

public class L1SpawnUtil {
	private static Logger _log = Logger.getLogger(L1SpawnUtil.class.getName());

    /** Initialize an already-created dungeon NPC. Publication and door policy remain with the caller. */
    public static void initializeDungeonSpawn(L1NpcInstance field, L1Npc l1npc, ResultSet rs,
            int mapid, boolean positionFromRow, int x, int y) throws SQLException {
        field.setId(IdFactory.getInstance().nextId());
        field.setX(positionFromRow ? rs.getInt("locx") : x);
        field.setY(positionFromRow ? rs.getInt("locy") : y);
        field.setMap((short) mapid);
        field.setHomeX(field.getX());
        field.setHomeY(field.getY());
        field.setHeading(rs.getInt("heading"));
        field.setLightSize(l1npc.getLightSize());
        field.refreshLight();
        field.setSpawnLocation(rs.getString("location"));
    }

    public static void initializeDungeonSpawn(L1NpcInstance field, L1Npc l1npc, CDefinitionScript.Rows rs,
            int mapid, boolean positionFromRow, int x, int y) throws SQLException {
        field.setId(IdFactory.getInstance().nextId());
        field.setX(positionFromRow ? rs.getInt("locx") : x);
        field.setY(positionFromRow ? rs.getInt("locy") : y);
        field.setMap((short) mapid);
        field.setHomeX(field.getX());
        field.setHomeY(field.getY());
        field.setHeading(rs.getInt("heading"));
        field.setLightSize(l1npc.getLightSize());
        field.refreshLight();
        field.setSpawnLocation(rs.getString("location"));
    }

	/** Legacy event spawns preserve direction, retry/sleep and the original last-candidate fallback. */
	public static void prepareLegacyEventSpawn(L1NpcInstance npc, int x, int y, short MapId, int Heading, int randomRange) throws InterruptedException {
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
	public static void publishLegacyEventSpawn(L1NpcInstance npc, int Heading) {
		npc.setHomeX(npc.getX());
		npc.setHomeY(npc.getY());
		npc.setHeading(Heading);

		CWorld.getInstance().storeAndEnterWorld(npc);


		npc.refreshLight();
		npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
	}

	private static boolean isPassableSpawnTile(L1NpcInstance npc) {
		final L1Map map = npc.getMap();
		final int x = npc.getX();
		final int y = npc.getY();
		return map.isInMap(x, y) && map.isPassable(x, y);
	}

	/** Same near-player placement for the three legacy spawn entrypoints. */
	private static void preparePlayerSpawn(L1NpcInstance npc, L1PcInstance pc, int randomRange) {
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
	private static void prepareCoordinateSpawn(L1NpcInstance npc, int x, int y, short map, int randomRange) throws InterruptedException {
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

	public static L1NpcInstance spawnAndGet(L1PcInstance pc, int npcId, int randomRange, int timeMillisToDelete) {
		L1NpcInstance npc = null;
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		return npc;
	}
	
	public static L1NpcInstance spawn(L1PcInstance pc, int npcId, int randomRange, int timeMillisToDelete, int d) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
			return npc; 
		} catch (Exception e) {
			e.printStackTrace();
		}
		return null;
	}

	public static void spawn(L1PcInstance pc, int npcId, int randomRange, int timeMillisToDelete) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
	
	public static void spawngmcmd(L1PcInstance pc, int npcId) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	/** 엔피씨를 스폰한다
	 * @param x @param y @param map @param npcId @param randomRange
	 * @param timeMillisToDelete @param movemap (이동시킬 맵을 설정한다 - 안타레이드) */
	public static void spawn2(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int movemap) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
			prepareCoordinateSpawn(npc, x, y, map, randomRange);

			if (npc.getNpcId() == 900007 || npc.getNpcId() == 900015 || npc.getNpcId() == 900036 || npc.getNpcId() == 900219) {
				try (var sharedAction = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
				        SC_DoActionGFX.nativeWriter(npc.getId(), ActionCodes.ACTION_AxeWalk), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
				    for (L1PcInstance _pc : CWorld.getInstance().getVisiblePlayer(npc)) {
				        npc.onPerceive(_pc);
				        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedAction, _pc);
				    }
				} catch (RuntimeException visualFailure) {
                java.util.logging.Logger.getLogger(L1SpawnUtil.class.getName()).log(
                        java.util.logging.Level.WARNING, "NPC spawn/action visual send failed", visualFailure);
            }
			}
			/*
			if (npc.getNpcId() == 460000365) {
				for (L1PcInstance _pc : CWorld.getInstance().getVisiblePlayer(npc)) {
					npc.onPerceive(_pc);
					SC_DoActionGFX.send(_pc.getNetConnection(), npc.getId(), 95);
				}
			}
			*/
				npc.setHomeX(npc.getX());
				npc.setHomeY(npc.getY());
				npc.setHeading(5);
			
			
			if(npcId == 900007 || npcId == 900008 || npcId == 900036 || npcId == 900037 || npcId == 900219 || npcId == 5101 || npcId == 5102){ // 이동할 맵 셋팅
				L1FieldObjectInstance fobj = (L1FieldObjectInstance)npc;
				fobj.setMoveMapId(movemap);
			}

			CWorld.getInstance().storeAndEnterWorld(npc);
			if (npc.getNpcId() == 460000365) {
			npc.getNpcTemplate().doBornNpc(npc);
			}
			npc.refreshLight();
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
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
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			_log.log(Level.SEVERE, "L1SpawnUtil[]Error6", e);
		}
	}
	
	public static L1MonsterInstance spawnfieldboss(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int movemap) {
		L1NpcInstance npc = null;
		try {
			npc = CObjectDB.CreateNPC(npcId);
			prepareCoordinateSpawn(npc, x, y, map, randomRange);

			if (npc.getNpcId() == 900007 || npc.getNpcId() == 900015 || npc.getNpcId() == 900036 || npc.getNpcId() == 900219) {
				try (var sharedAction = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
				        SC_DoActionGFX.nativeWriter(npc.getId(), ActionCodes.ACTION_AxeWalk), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
				    for (L1PcInstance _pc : CWorld.getInstance().getVisiblePlayer(npc)) {
				        npc.onPerceive(_pc);
				        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedAction, _pc);
				    }
				} catch (RuntimeException visualFailure) {
                java.util.logging.Logger.getLogger(L1SpawnUtil.class.getName()).log(
                        java.util.logging.Level.WARNING, "NPC spawn/action visual send failed", visualFailure);
            }
			}
			if (npc.getNpcId() == 460000365) {
				try (var sharedAction = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
				        SC_DoActionGFX.nativeWriter(npc.getId(), 95), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
				    for (L1PcInstance _pc : CWorld.getInstance().getVisiblePlayer(npc)) {
				        npc.onPerceive(_pc);
				        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(sharedAction, _pc);
				    }
				} catch (RuntimeException visualFailure) {
                java.util.logging.Logger.getLogger(L1SpawnUtil.class.getName()).log(
                        java.util.logging.Level.WARNING, "NPC spawn/action visual send failed", visualFailure);
            }
			}
			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(5);
			
			if(npcId == 900007 || npcId == 900008 || npcId == 900036 || npcId == 900037 || npcId == 900219 || npcId == 5101 || npcId == 5102){ // 이동할 맵 셋팅
				L1FieldObjectInstance fobj = (L1FieldObjectInstance)npc;
				fobj.setMoveMapId(movemap);
			}

			CWorld.getInstance().storeAndEnterWorld(npc);
			npc.refreshLight();
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
			
		} catch (Exception e) {
			e.printStackTrace();
		}
		return npc instanceof L1MonsterInstance ? (L1MonsterInstance)npc : null;
	}
	
	/** 이 벤 트 커 멘 드 **/
	public static L1NpcInstance Gmspawn(int npcId, int x, int y, short mapid,
			int heading, int timeMinToDelete) {
		L1NpcInstance npc = null;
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
			int npcId, int timeMillisToDelete, L1Clan clan) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
			npc.setId(IdFactory.getInstance().nextId());					
			npc.setMap(map);
			npc.setLocation(x, y, map);
			npc.forwardPosition(heading);
			
			npc.setHomeX(npc.getX());
			npc.setHomeY(npc.getY());
			npc.setHeading(heading);
			if (npc instanceof L1MerchantInstance) {
				L1MerchantInstance mer = (L1MerchantInstance) npc;
				mer.setNameId(clan.getClanName());
				mer.setClanid(clan.getClanId());
				mer.setClanname(clan.getClanName());
			}

			CWorld.getInstance().storeAndEnterWorld(npc);

			npc.refreshLight();
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	
	public static void spawn5(int x, int y, short MapId, int Heading, int npcId, int randomRange, boolean isUsePainwand) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시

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
			_log.log(Level.SEVERE, "L1SpawnUtil[]Error3", e);
		}
	}
	
	public static void spawn(L1NpcInstance pc, int npcId, int randomRange) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
	
	//타임밀리
	public static void spawn6(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int movemap) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	
	public static L1NpcInstance spawnCount(int x, int y, short map, int npcId, int randomRange, int timeMillisToDelete, int count) {
		L1NpcInstance npc = null;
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
					L1MonsterInstance mon = (L1MonsterInstance) npc;
					mon.setMovementDistance(15);
				}

				CWorld.getInstance().storeAndEnterWorld(npc);

				npc.refreshLight();
				npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
				if (0 < timeMillisToDelete) {
					npc.startTimedDelete(timeMillisToDelete);  
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		return npc;
	}

	
	public static void spawn(L1NpcInstance pc, int npcId, int randomRange, int timeMillisToDelete) {
		try {
			L1NpcInstance npc = CObjectDB.CreateNPC(npcId);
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
			npc.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE); // 채팅 개시
			
			if (0 < timeMillisToDelete) {
				npc.startTimedDelete(timeMillisToDelete);  
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

	

	public static void spawn(L1PcInstance pc, int i, int j, int k, boolean b) {
		// TODO Auto-generated method stub
		
	}
}