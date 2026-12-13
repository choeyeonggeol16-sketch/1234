// 발라카스 대기실에서 전투 준비와 퇴장 안내를 진행한다.
package l1j.server.server.model.world.instance.dungeon.valakasroom;

import java.util.ArrayList;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneEvents;

public class ValakasReady {
	private final CInstantZone<ValakasReady> zone;
	private final short _map;
	private int stage = 1;
	private static final int READY_START = 1;
	private static final int WAIT_RAID = 2;
	private static final int END = 3;

	private CNPC death;

	private User pc;

	private boolean Running = false;

	public ArrayList<CNPC> BasicNpcList;

	ValakasReady(CInstantZone<ValakasReady> zone, User pc) {
		this.zone = zone;
		_map = (short) zone.mapId();
		this.pc = pc;
	}

	public int mapId() { return _map; }

	private void runRaid() {
		setting();
		Running = true;
		while(Running && !CInstantZoneEvents.isStopping() && !Thread.currentThread().isInterrupted()){
			try {
				switch(stage){
				case READY_START:
					Thread.sleep(2000);
					SC_NpcChatPacket.broadcastCharacter(death, death, "$18861");
					Thread.sleep(3000);
					if (pc.getMapId() == _map) {
						SC_NpcChatPacket.sendCharacter(pc, pc, "$18862");
					}
					Thread.sleep(3000);
					SC_NpcChatPacket.broadcastCharacter(death, death, "$18863");
					Thread.sleep(3000);
					if (pc.getMapId() == _map) {
						SC_NpcChatPacket.sendCharacter(pc, pc, "$18864");
					}
					Thread.sleep(3000);
					SC_NpcChatPacket.broadcastCharacter(death, death, "$18865");
					Thread.sleep(3000);
					if (pc.getMapId() == _map) {
						SC_NpcChatPacket.sendCharacter(pc, pc, "$18866");
					}
					Thread.sleep(3000);
					SC_NpcChatPacket.broadcastCharacter(death, death, "$18867");
					Thread.sleep(3000);
					SC_NpcChatPacket.broadcastCharacter(death, death, "$18868");
					stage = WAIT_RAID;
					break;
				case WAIT_RAID:
					break;
				case END:
					if(pc.getMapId() == _map){
						SC_SystemMessage.send(pc, "시스템 메시지: 곧 이어 텔레포트 됩니다.");
					}
					Thread.sleep(30000);
					ValakasReady.exitCountdown(pc, _map);
					if(pc.getMapId() == _map){
						pc.TeleportToLocation(33705, 32504, 4, 5, 169, true, false);
					}
					Running = false;
					break;
				default:
					break;
				}
				Thread.sleep(1000);
				checkPc();
			}catch(InterruptedException interrupted){
				Thread.currentThread().interrupt();
				break;
			}catch(Exception e){
			}finally{
				if (!Thread.currentThread().isInterrupted()) {
					try { Thread.sleep(1500); }
					catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
				}
			}
		}
	}

    void enter(User entrant) {
        if (pc != entrant) return;
        zone.enter(() -> {
            try {
                zone.start(this::runRaid, this::cleanup);
                zone.EnterZoneWithNoCheck(entrant, 32624, 33059, 5, 169, true);
            } catch (RuntimeException failure) {
                endRaid();
                throw failure;
            }
        });
    }

    static void exitCountdown(User pc, short map) throws InterruptedException {
        if(pc.getMapId() == map){
        	SC_SystemMessage.send(pc, "시스템 메시지: 30초 후에 텔레포트 합니다.");
        }
        Thread.sleep(20000);
        if(pc.getMapId() == map){
        	SC_SystemMessage.send(pc, "시스템 메시지: 20초 후에 텔레포트 합니다.");
        }
        Thread.sleep(10000);
        if(pc.getMapId() == map){
        	SC_SystemMessage.send(pc, "시스템 메시지: 10초 후에 텔레포트 합니다.");
        }
        Thread.sleep(5000);
        if(pc.getMapId() == map){
        	SC_SystemMessage.send(pc, "시스템 메시지: 5초 후에 텔레포트 합니다.");
        }
        Thread.sleep(3000);
        if(pc.getMapId() == map){
        	SC_SystemMessage.send(pc, "시스템 메시지: 3초 후에 텔레포트 합니다.");
        }
        Thread.sleep(1000);
    }

	private void setting(){
		for(CNPC npc : BasicNpcList){
			if(npc != null){
				if(npc.getName().equalsIgnoreCase("진데스나이트")){
					death = npc;
				}
			}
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
		if (BasicNpcList != null) BasicNpcList.clear();
		Running = false;
	}
}
