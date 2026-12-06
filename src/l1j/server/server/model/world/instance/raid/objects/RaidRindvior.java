package l1j.server.server.model.world.instance.raid.objects;

import l1j.server.server.model.world.instance.CInstanceEvents;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.raid.RaidObject;
import l1j.server.server.model.world.instance.raid.RaidType;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;

public class RaidRindvior extends RaidObject{
	private static final int[] s_startMessages = {1755, 1756, 1757, 1758};
	private static final String s_lastMessage = "시스템 메시지 : 린드비오르를 공략할 수 있습니다.";
	public RaidRindvior(L1PcInstance owner, RaidType type){
		super(owner, type);
	}
	
	@Override
	protected void readyRaid() {
		L1PcInstance 	pc 		= null;
		int 			size 			= 0;
		int 			cpMap		= 0;
		try{
			cpMap				= getCopyMapId();
			boolean isInArea 	= true;
	
			while (isInArea && _state == RS_READY && !CInstanceEvents.isStopping()) {
				Thread.sleep(500);
				for(L1PcInstance member : _users){
					pc = member;
					if(pc == null)
						continue;
					
					if(pc.getMapId() != cpMap){
						delUser(pc);						
						continue;
					}
					
					if(_bossSpawn.isInArea(pc)){
						isInArea = false;
						break;
					}
				}
			}
			
			if (_state != RS_READY || CInstanceEvents.isStopping()) return;
			for(int i=0; i<=s_startMessages.length; i++){
				Thread.sleep(RaidLoadManager.MRS_MESSAGE_DELAY);
				try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                  i<s_startMessages.length
                    ? SC_ServerMessage.nativeWriter(s_startMessages[i])
                    : SC_SystemMessage.nativeWriter(s_lastMessage),
                  Integer.MIN_VALUE,Integer.MAX_VALUE)){
                 for(L1PcInstance member : _users){
					pc = member;
					if(pc != null && pc.getMapId() == cpMap){
												l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,pc);
						
						// [TEST] 3.8 클라이언트 크래시 방지 - s_quakeDisplay(화면 흔들림) 차단
						//if(i == 0)
						//	pc.sendPackets(s_quakeDisplay, false);
					}
				}
             }
			}
			if (_state != RS_READY || CInstanceEvents.isStopping()) return;
			if(_bossSpawn != null)
				_boss = _bossSpawn.spawnBoss(getCopyMapId());
			
			enterCombatPhase();
		} catch (InterruptedException stopping) {
			Thread.currentThread().interrupt();
			return;
		} catch (Exception e) {
			e.printStackTrace();
		}
	}

}
