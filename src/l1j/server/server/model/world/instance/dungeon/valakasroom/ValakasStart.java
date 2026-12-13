// 발라카스 전투를 시작하고 보스 등장 조건과 참가자 상태를 확인한다.
package l1j.server.server.model.world.instance.dungeon.valakasroom;

import java.util.ArrayList;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneEvents;

public class ValakasStart {
	private final CInstantZone<ValakasStart> zone;
	private final short _map;
	private int stage = 1;
	private static final int FIRST_STEP = 1;
	private static final int WAIT_RAID = 2;
	private static final int VALAKAS = 3;
	private static final int END = 4;

	private CNPC death;
	private CNPC ifrit;
	private CNPC phoenix;
	private CNPC valakas;
	private CNPC leo1;
	private CNPC leo2;
	private CNPC leo3;

	private CDoor briddge1;
	private CDoor briddge2;
	private CDoor briddge3;

	private User pc;

	private boolean Running = true;

	public ArrayList<CNPC> BasicNpcList;
	ArrayList<CNPC> NpcList;
	public ArrayList<CNPC> BossList;

	ValakasStart(CInstantZone<ValakasStart> zone, User pc) {
		this.zone = zone;
		_map = (short) zone.mapId();
		this.pc = pc;
	}

	public int mapId() { return _map; }

	private void runRaid() {
		setting();
		while (Running && !CInstantZoneEvents.isStopping() && !Thread.currentThread().isInterrupted()) {
			try {

				if(NpcList != null){
					NpcList.removeIf(npc -> npc == null || npc.isDead());
				}

				if(leo1 != null && leo1.isDead()
						&& ((briddge1.getOpenStatus() == ActionCodes.ACTION_Close))) {
					NpcList.remove(leo1);
					briddge1.Open();
				}
				if(leo2 != null && leo2.isDead()
						&& ((briddge2.getOpenStatus() == ActionCodes.ACTION_Close))) {
					NpcList.remove(leo2);
					briddge2.Open();
				}
				if(leo3 != null && leo3.isDead()
						&& ((briddge3.getOpenStatus() == ActionCodes.ACTION_Close))) {
					NpcList.remove(leo3);
					briddge3.Open();
				}

				if (BossList != null && valakas != null && hasBossTrigger()) {
					stage = VALAKAS;
				}

				if(ifrit != null && ifrit.isDead()) {
					BossList.remove(ifrit);
					stage = END;
				}
				if(phoenix != null && phoenix.isDead()) {
					BossList.remove(phoenix);
					stage = END;
				}
				if(valakas != null && valakas.isDead()) {
					BossList.remove(valakas);
					stage = END;
				}
				switch(stage){
				case FIRST_STEP:
					Thread.sleep(2000);
					SC_NpcChatPacket.broadcastCharacter(death, death, "$18645");
					Thread.sleep(3000);
					SC_NpcChatPacket.broadcastCharacter(death, death, "$18646");
					Thread.sleep(3000);

					SC_NpcChatPacket.broadcastCharacter(death, death, "$18647");
					stage = WAIT_RAID;
					break;
				case WAIT_RAID:
					break;
				case VALAKAS:
					SC_NpcChatPacket.broadcastCharacter(valakas, valakas, "$18869");
					Thread.sleep(2000);
					if(pc.getMapId() == _map){
						SC_NpcChatPacket.sendCharacter(pc, pc, "$18870");
					}

					Thread.sleep(2000);
					SC_NpcChatPacket.broadcastCharacter(valakas, valakas, "$18871");
					Thread.sleep(2000);
					if(pc.getMapId() == _map){
						SC_NpcChatPacket.sendCharacter(pc, pc, "$18872");
					}
					Thread.sleep(2000);
					SC_NpcChatPacket.broadcastCharacter(valakas, valakas, "$18873");
					clearBossTrigger();
					stage = WAIT_RAID;
					break;
				case END:
					ValakasReady.exitCountdown(pc, _map);
					if(pc.getMapId() == _map){
						pc.TeleportToLocation(33705, 32504, 4, 5, 169, true, false);
						pc.getInventory().DeleteItemInInventory(203003);
					}
					Running = false;
					break;
				default:
					break;
				}
				Thread.sleep(1000);
				checkPc();
			} catch (InterruptedException stopping) {
				Thread.currentThread().interrupt();
			} catch (Exception e) {
			} finally {
				if (!CInstantZoneEvents.isStopping() && !Thread.currentThread().isInterrupted()) {
					try { Thread.sleep(1500L); }
					catch (InterruptedException stopping) { Thread.currentThread().interrupt(); }
				}
			}
		}
	}

    void enter(User entrant) {
        if (pc != entrant) return;
        zone.enter(() -> {
            try {
                zone.start(this::runRaid, this::cleanup, 2000L);
                zone.EnterZoneWithNoCheck(entrant, 32624, 33059, 5, 169, true);
            } catch (RuntimeException failure) {
                endRaid();
                throw failure;
            }
        });
    }

	private void setting(){
		for(CNPC npc : BasicNpcList){
			if(npc != null){
				if(npc.getName().equalsIgnoreCase("데스나이트")){
					death = npc;
				}
				if(npc.getName().equalsIgnoreCase("화룡의 레오")){
					leo1 = npc;
				}
				if(npc.getName().equalsIgnoreCase("화룡의 붉은 레오")){
					leo2 = npc;
				}
				if(npc.getName().equalsIgnoreCase("화룡의 불타는 레오")){
					leo3 = npc;
				}
				if (npc instanceof CDoor) {
					CDoor door = (CDoor) npc;
					if(npc.getName().equalsIgnoreCase("다리1")){
						briddge1 = door;
					}
					if(npc.getName().equalsIgnoreCase("다리2")){
						briddge2 = door;
					}
					if(npc.getName().equalsIgnoreCase("다리3")){
						briddge3 = door;
					}
				}
			}
		}

		for(CNPC npc : BossList){
			if(npc != null){
				if(npc.getName().equalsIgnoreCase("이프리트")){
					ifrit = npc;
				}
				if(npc.getName().equalsIgnoreCase("피닉스")){
					phoenix = npc;
				}
				if(npc.getName().equalsIgnoreCase("발라카스")){
					valakas = npc;
				}
			}
		}
	}

	private boolean hasBossTrigger() {
		synchronized (pc) {
			return pc.getMap() == zone.map() && pc.isInValakasBoss;
		}
	}

	private void clearBossTrigger() {
		synchronized (pc) {
			if (pc.getMap() == zone.map()) pc.isInValakasBoss = false;
		}
	}

	private void checkPc() {
        if (!ValakasRoomSpawn.hasPlayers(zone)) Running = false;
    }

    void endRaid() {
        zone.close(this::cleanup);
    }

    void cleanup() {
        ValakasRoomSpawn.clearRoom(zone);

		pc = null;
		death = null;
		ifrit = null;
		phoenix = null;
		valakas = null;
		leo1 = null;
		leo2 = null;
		leo3 = null;
		briddge1 = null;
		briddge2 = null;
		briddge3 = null;
		if (NpcList != null) NpcList.clear();
		if (BasicNpcList != null) BasicNpcList.clear();
		if (BossList != null) BossList.clear();
	}
}
