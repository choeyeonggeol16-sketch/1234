// 몽환의 섬에서 봉인 해제 단계를 진행하고 참가자의 상태와 귀환을 관리한다.
package l1j.server.server.model.world.instance.dungeon.fanstasyisland;

import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneEvents;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CSpawnUtil;

public final class FantasyIsland implements Runnable {
    private static final Logger LOG = Logger.getLogger(FantasyIsland.class.getName());
    private final CInstantZone<FantasyIsland> zone;
    private final short _map;
    private final CMap entranceMap;
    private final int sessionStamp;
    private boolean began;
    private boolean started;
    private boolean returnRequested;
	private int stage = 1;
	private static final int WAIT_RAID = 1;
	private static final int FIRST_STEP = 2;
	private static final int SECOND_STEP = 3;
	private static final int THIRD_STEP = 4;
	private static final int FOURTH_STEP = 5;
	private static final int LAST_STEP = 6;
	private static final int END = 7;

	private int[] bossInt = {14905, 14907, 7200020};
	private int _status;
	private CNPC unicorn;
	private CNPC boss;
	private final User pc;

    private ArrayList<CNPC> BasicNpcList;
    private ArrayList<CNPC> NpcList;

    FantasyIsland(CInstantZone<FantasyIsland> zone, User pc) {
        this.zone = zone;
        this._map = (short) zone.mapId();
        this.pc = pc;
        this.entranceMap = pc.getMap();
        this.sessionStamp = pc.getSessionStamp();
    }

    @Override
    public void run() {
        try {
            if (!ownsPlayer() || pc.getMap() != entranceMap || CInstantZoneEvents.isStopping()
                    || Thread.currentThread().isInterrupted()) return;
            began = true;
            BasicNpcList = FantasyIslandSpawn.getInstance().fillSpawnTable(_map, 0, true);
            setting();
            if (unicorn == null) throw new IllegalStateException("Missing Fantasy Island unicorn");
            if (!zone.enter(() -> {
                if (!ownsPlayer() || pc.getMap() != entranceMap || Thread.currentThread().isInterrupted()) return;
                pc.isInFantasy = true;
                started = true;
                zone.EnterZoneWithNoCheck(pc, 32798, 32865, pc.getHeading(), 169, true);
            }) || !started) return;
            LOG.info(() -> "Fantasy Island opened for " + pc.getName() + " on map " + _map);
            Thread.sleep(2000L);
            if (!inside()) return;

            NpcList = FantasyIslandSpawn.getInstance().fillSpawnTable(_map, 1, true);
            while (inside() && !CInstantZoneEvents.isStopping() && !Thread.currentThread().isInterrupted()) {
                if (NpcList != null) NpcList.removeIf(npc -> npc == null || npc.isDead());
                if (stage != END) {
                    if (unicorn.isDead()) {
                        zone.setExit(33968, 32961, 4);
                        finishPlayer(33968, 32961);
                        return;
                    }
                    checkHp();
                }
				switch(stage){
				case WAIT_RAID:
					if(NpcList.size() > 0)
						break;
					Sleep(5000);
					SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17691", 0);
					Sleep(2000);
					SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17692", 0);
					Sleep(2000);
					SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17693", 0);
					Sleep(3000);
					SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17947", 0);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17947");
					pc.getInventory().CreateOrAddItem(810006, 1);
					SC_SystemMessage.send(pc, "$17948");
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "경고! 오토방지 코드는 무시하세요.");

					Sleep(3000);
					SC_SystemMessage.send(pc, "\\aA팁: 오토방지 코드는 무시하시면 됩니다.(\\aG자동인증\\aA)");

					Sleep(5000);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17701");
					SC_PacketBox.send(pc, SC_PacketBox.ROUND, 1, 4);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 5);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 5);
					stage = 2;
					break;
				case FIRST_STEP:
					Sleep(10000);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 5);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 5);
					Sleep(10000);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 5);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 5);
					Sleep(10000);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 5);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 5);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17944");
					stage = 3;
					break;
				case SECOND_STEP:
					Sleep(10000);
					SC_PacketBox.send(pc, SC_PacketBox.ROUND, 2, 4);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17703");
					pc.getInventory().CreateOrAddItem(810006, 1);
					SC_SystemMessage.send(pc, "$17948");
					Sleep(5000);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200018, 0, 0, 1);
					Sleep(10000);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 7);
					Sleep(20000);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 7);
					Sleep(5000);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					Sleep(5000);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17942");
					stage = 4;
					break;
				case THIRD_STEP:
					Sleep(3000);
					SC_PacketBox.send(pc, SC_PacketBox.ROUND, 3, 4);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17703");
					pc.getInventory().CreateOrAddItem(810006, 1);
					SC_SystemMessage.send(pc, "$17948");
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 7);
					Sleep(3000);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					Sleep(5000);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200016, 0, 0, 1);
					Sleep(10000);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 7);

					Sleep(5000);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 7);

					stage = 5;
					break;
				case FOURTH_STEP:
					Sleep(3000);
					SC_PacketBox.send(pc, SC_PacketBox.ROUND, 4, 4);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17703");
					pc.getInventory().CreateOrAddItem(810006, 1);
					SC_SystemMessage.send(pc, "$17948");
					SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17706", 0);

					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 7);
					Sleep(5000);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200016, 0, 0, 1);
					Sleep(5000);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 7);
					Sleep(15000);
					SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17995 : $17713");
					Sleep(5000);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200008, 0, 0, 7);
					CSpawnUtil.spawnCount(32799, 32852, _map, 7200012, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200009, 0, 0, 7);
					CSpawnUtil.spawnCount(32810, 32863, _map, 7200013, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200010, 0, 0, 7);
					CSpawnUtil.spawnCount(32801, 32873, _map, 7200014, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200011, 0, 0, 7);
					CSpawnUtil.spawnCount(32789, 32861, _map, 7200015, 0, 0, 7);
					int chance = GameRandom.nextInt(100) ;
					if(chance <= 30) {
						boss = CSpawnUtil.spawnCount(32789, 32861, _map, bossInt[0], 0, 0, 1);
					}else if(chance > 30 && chance <= 70) {
						boss = CSpawnUtil.spawnCount(32789, 32861, _map, bossInt[1], 0, 0, 1);
					}else {
						boss = CSpawnUtil.spawnCount(32789, 32861, _map, bossInt[2], 0, 0, 1);
					}
					stage = 6;
					break;
				case LAST_STEP:
					if (boss == null) throw new IllegalStateException("Missing Fantasy Island boss");
                    if (boss.isDead()) {
						Sleep(5000);
						SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "지배자가 퇴치 되었습니다.");
						Sleep(5000);
						SC_SkillSound.broadcast(unicorn, unicorn.getId(), 1911);
						Sleep(1000);
						unicorn.sendShape(12493);
						SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17708");
						SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17708", 0);

						Sleep(3000);
						SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17709");
						SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17709", 0);

						Sleep(3000);
						SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17710");
						SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17710", 0);

						Sleep(3000);
						SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "$17712");
						SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17712", 0);

						Sleep(3000);
						SC_SkillSound.broadcast(unicorn, unicorn.getId(), 169);

						int itemId = 0;
						int rnd = GameRandom.nextInt(1000) + 1;
						if (rnd < 300) { itemId = 40074;
						} else if (rnd < 600) { itemId = 40087;
						} else if (rnd < 610) { itemId = 600;
						} else if (rnd < 620) { itemId = 601;
						} else if (rnd < 630) { itemId = 605;
						} else if (rnd < 640) { itemId = 604;
						} else if (rnd < 650) { itemId = 603;
						} else if (rnd < 660) { itemId = 191;
						} else if (rnd < 670) { itemId = 1125;
						} else if (rnd < 680) { itemId = 1124;
						} else if (rnd < 682) { itemId = 1136;
						} else if (rnd < 684) { itemId = 1137;
						}
                        var rewardLocation = new CLocation(unicorn.getX(), unicorn.getY(), unicorn.getMap());
                        CGroundInventory.dropNewItem(rewardLocation, CObjectDB.GetItem(810010), 1, 0);
                        if (itemId != 0) {
                            CGroundInventory.dropNewItem(rewardLocation, CObjectDB.GetItem(itemId), 1, 0);
                        }

						unicorn.deleteMe();
						stage = 7;
					}
					break;
				case END:
					Sleep(2000);
					if(pc.getMapId() == _map){
						SC_SystemMessage.send(pc, "잠시 후 마을로 이동됩니다.");
					}
					Sleep(10000);
					Sleep(5000);
					if (pc.getMapId() == _map) {
						SC_ServerMessage.send(pc, 1480);
					}
                    finishPlayer(33437, 32813);
                    return;
                default:
                    break;
                }
                Sleep(1500);
            }
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Fantasy Island stage failed for map " + _map, failure);
        }
    }

    private void Sleep(int time) throws InterruptedException {
        Thread.sleep(time);
        if (!inside() || CInstantZoneEvents.isStopping()) throw new InterruptedException("Player left Fantasy Island");
    }

    private boolean ownsPlayer() {
        return pc.getSessionStamp() == sessionStamp && !pc.isLogoutStarted()
                && CWorld.getInstance().findObject(pc.getId()) == pc;
    }

    private boolean inside() {
        return ownsPlayer() && pc.getMap() == zone.map();
    }

	private void setting(){
		for(CNPC npc : BasicNpcList){
			if(npc != null){
				if(npc.getName().equalsIgnoreCase("유니콘")){
					unicorn = npc;
				}
			}
		}
	}

	private void checkHp() {
		if ((unicorn.getMaxHp() * 1 / 5) > unicorn.getCurrentHp()) {
			if (_status != 4) {
				SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17949", 0);
				_status = 4;
			}
		} else if ((unicorn.getMaxHp() * 2 / 5) > unicorn.getCurrentHp()) {
			if (_status != 3) {
				SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17950", 0);
				_status = 3;
			}
		} else if ((unicorn.getMaxHp() * 3 / 5) > unicorn.getCurrentHp()) {
			if (_status != 2) {
				SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17952", 0);
				_status = 2;
			}
		} else if ((unicorn.getMaxHp() * 4 / 5) > unicorn.getCurrentHp()) {
			if (_status != 1) {
				SC_NpcChatPacket.broadcastNpc(unicorn, unicorn, "$17952", 0);
				_status = 1;
			}
		}
	}

    private void finishPlayer(int x, int y) {
        if (!inside()) return;
        pc.TeleportToLocation(x, y, 4, 2, 169, true, false);
        returnRequested = true;
        pc.getInventory().DeleteItemInInventory(810006);
        pc.getInventory().DeleteItemInInventory(810007);
    }

    void cleanup() {
        if (!began) return;
        Thread.interrupted();
        if (started && !returnRequested && inside()) {
            try {
                finishPlayer(33437, 32813);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Fantasy Island player cleanup failed for map " + _map, failure);
            }
        }
        if (started && ownsPlayer() && !inside()) pc.isInFantasy = false;
        for (CWorldObject object : CWorld.getInstance().snapshotZoneOccupants(zone.map())) {
            if (object == null || object.getMap() != zone.map()) continue;
            try {
                if (object instanceof CItem item) {
                    CInventory ground = CWorld.getInstance().findGroundInventory(item.getX(), item.getY(), _map);
                    if (ground != null && ground.getMap() == zone.map()) ground.DeleteItemAmount(item);
                } else if (object instanceof CNPC npc && !CInstantZoneManager.isPlayerCompanion(npc)) {
                    npc.deleteMe();
                }
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Fantasy Island object cleanup failed for map " + _map, failure);
            }
        }
        BasicNpcList = null;
        NpcList = null;
        unicorn = null;
        boss = null;
        if (started) LOG.info(() -> "Fantasy Island closed for " + pc.getName() + " on map " + _map);
    }
}
