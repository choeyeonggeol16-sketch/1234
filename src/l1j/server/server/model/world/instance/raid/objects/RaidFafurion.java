package l1j.server.server.model.world.instance.raid.objects;

import java.util.ArrayList;
import java.util.TimerTask;

import l1j.server.server.model.world.instance.CInstantZoneEvents;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.world.instance.raid.RaidObject;
import l1j.server.server.model.world.instance.raid.RaidType;
import l1j.server.server.model.world.instance.raid.boss.skill.RaidBossCombo;
import l1j.server.server.model.world.instance.raid.boss.skill.RaidBossSkill;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.model.world.instance.raid.spawn.RaidNpcSpawn;
import l1j.server.server.shared.GameRandom;

public class RaidFafurion extends RaidObject{
	private static final int[] s_startMessages = {1657, 1658, 1659, 1660, 1661, 1662};
	private static final String s_lastMessage = "시스템 메세지 : 파푸리온을 공략 하실수 있습니다.";
	public RaidFafurion(User owner, RaidType type){
		super(owner, type);
	}

	@Override
	protected void readyRaid() {
		prepareBossPhase(s_startMessages, s_lastMessage);
	}

	@Override
	protected void runRaid() {
		try{
			int ssize 					= 0;
			int csize					= 0;
			int count					= 0;
			int phase					= 0;
			double perToHp				= 0;
			RaidBossSkill skill 		= null;
			RaidBossCombo combo		= null;
			long startTime				= System.currentTimeMillis();
			long cur					= 0;
			
			perToHp = ((double)_boss.getMaxHp() / 100D);
			if(_skills != null)
				ssize = _skills.size();
			
			if(_combos != null)
				csize = _combos.size();
			
			while (_state == RS_START && !CInstantZoneEvents.isStopping()) {
				try{
					Thread.sleep(RaidLoadManager.MRS_THREAD_CLOCK);
					
					// 한번 더 검사.
					if (_state != RS_START || CInstantZoneEvents.isStopping())
						return;
					
					if(!isInRaid()){
						requestReset();
						return;
					}
					
					if(_boss == null)
						continue;
					
					if(_boss.isDead()){
						successRaid();
						waitClose();
						closeRaid();
						return;
					}
					
					cur = System.currentTimeMillis();
					if(cur - startTime >= RaidLoadManager.MRS_SP_PRODUCT_TIME){
						startTime = cur;
						SC_NpcChatPacket.broadcastNpc(_boss, _boss, "$8467", 0);
						new SpawnProductTask();
						Thread.sleep(3000);
						continue;
					}
					
					if(csize != 0 && (++count % RaidLoadManager.MRS_CB_COUNT) == 0){
						combo = _combos.get(GameRandom.nextInt(csize));
						phase = combo.getPhase();
						if(((int)(perToHp * phase)) > _boss.getCurrentHp()){
							combo.action(_boss, _users);
							continue;
						}
					}
					
					if(ssize != 0 && GameRandom.nextInt(100) <= RaidLoadManager.MRS_BS_USE_RATE){
						skill = _skills.get(GameRandom.nextInt(ssize));
						skill.action(_boss, _users);
					}
				} catch (InterruptedException stopping) {
					Thread.currentThread().interrupt();
					return;
				} catch (Exception e) {
					e.printStackTrace();
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
	}
	
	private RaidNpcSpawn createSpawn(int npcId, int type, int numOfSpawn, int range, int heading){
		return new RaidNpcSpawn(
				npcId, 
				type, 
				numOfSpawn, 
				_boss.getX() - range,
				_boss.getY() - range,
				_boss.getX() + range,
				_boss.getY() + range,
				0);
	}
	
	class SpawnProductTask extends TimerTask{
		ArrayList<CNPC> 	_pearlList;
		ArrayList<CNPC> 	_torList;
		CNPC 				_mystPearl;
		CNPC 				_sael1;
		CNPC 				_sael2;
		
		public SpawnProductTask(){
			int mid				= getCopyMapId();
			RaidNpcSpawn sp 	= createSpawn(RaidLoadManager.MRS_SP_5COLOR_PEARL_ID, RaidNpcSpawn.ST_RECT, 3, 10, 0);
			_pearlList 			= sp.spawnRectangleBoss(mid);
			sp					= createSpawn(RaidLoadManager.MRS_SP_MYST_5COLOR_PEARL_ID, RaidNpcSpawn.ST_RECT, 1, 10, 0);
			_mystPearl			= sp.spawnRandomBoss(mid);
			sp					= createSpawn(RaidLoadManager.MRS_SP_TORNAR_ID, RaidNpcSpawn.ST_RECT, 4, 20, 0);
			_torList			= sp.spawnRectangleBoss(mid);
			sp					= createSpawn(RaidLoadManager.MRS_SP_SAEL1_ID, RaidNpcSpawn.ST_RECT, 1, 5, 0);
			_sael1				= sp.spawnRandomBoss(mid);
			sp					= createSpawn(RaidLoadManager.MRS_SP_SAEL2_ID, RaidNpcSpawn.ST_RECT, 1, 5, 0);
			_sael2				= sp.spawnRandomBoss(mid);
			try {
				scheduleProduct(this, RaidLoadManager.MRS_SP_PRODUCT_DESTTIME - 50);
			} catch (RuntimeException | Error failure) {
				// This wave is already in the world. The combat loop can
				// continue after rejection, so retire only its own products.
				removeProducts(failure);
				throw failure;
			}
		}

		@Override
		public void run() {
			if ((_state & RS_START) == 0 || _boss == null || _boss.isDead()) return;
			Throwable failure = removeProducts(null);
			if (failure instanceof RuntimeException ex) throw ex;
			if (failure instanceof Error ex) throw ex;
		}

		private Throwable removeProducts(Throwable failure) {
			if (_pearlList != null) {
				for (CNPC npc : _pearlList) failure = removeProduct(npc, failure);
				_pearlList = null;
			}
			if (_torList != null) {
				for (CNPC npc : _torList) failure = removeProduct(npc, failure);
				_torList = null;
			}
			failure = removeProduct(_mystPearl, failure);
			failure = removeProduct(_sael1, failure);
			failure = removeProduct(_sael2, failure);
			_mystPearl = _sael1 = _sael2 = null;
			return failure;
		}

		private static Throwable removeProduct(CNPC npc, Throwable failure) {
			if (npc != null) {
				try {
					npc.deleteMe();
				} catch (RuntimeException | Error cleanup) {
					if (failure == null) return cleanup;
					if (cleanup != failure) failure.addSuppressed(cleanup);
				}
			}
			return failure;
		}
	}
}
