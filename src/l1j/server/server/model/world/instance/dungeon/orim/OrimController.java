package l1j.server.server.model.world.instance.dungeon.orim;

import java.util.ArrayList;
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import java.util.Iterator;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CEffect;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;

import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CommonUtil;
import l1j.server.server.utils.CSpawnUtil;

public class OrimController extends Thread {
	private static final Logger LOG = Logger.getLogger(OrimController.class.getName());
	private static OrimController _instance;
	private boolean admissionReserved;
	private volatile boolean Close;
	private volatile boolean _InDunStart = false;

	private volatile boolean _InDunOpen = false;

	// Admission publishes one ordered snapshot. Only removal and cleanup replace it.
	private static final User[] EMPTY_MEMBERS = new User[0];
	private volatile User[] playmember = EMPTY_MEMBERS;

	private CLocation[] dependLoc;
	private CLocation attackLoc;
	private ArrayList<CNPC> _list = new ArrayList<CNPC>();
	private ArrayList<CMonster> _list1 = new ArrayList<CMonster>();
	private int spawnCount;
	private int shipType;
	private CNPC shellNpc1 = null;
	private CNPC shellNpc2 = null;
	private int totalScore;
	private int dependCount;
	private int attackCount;
	private int dangerCount;
	public boolean explain;
	int[][] _MonsterList = { 
			{ 91214, 91213, 91216, 91215, 91214 }, { 91202, 91203, 91204, 91205, 91206 },
			{ 91203, 91204, 91205, 91208, 91209 }, { 91209, 91204, 91208, 91205, 91202 },
			{ 91207, 91209, 91211, 91208, 91210 }, { 91211, 91212, 91218, 91217, 91219 },
			{ 91219, 91212, 91217, 91220, 91221 }, { 91220, 91212, 91213, 91207, 91218 },
			{ 91221, 91212, 91207, 91217, 91218 }, { 91211, 91212, 91217, 91217, 91218 },
			{ 91218, 91212, 91217, 91207, 91218 }, { 91219, 91212, 91217, 91207, 91218 },
			{ 91211, 91212, 91217, 91220, 91219 } };

	int[] _MonsterList1 = { 91202, 91203, 91204, 91205, 91206 };
	int[] _MonsterList2 = { 91207, 91204, 91205, 91208, 91209 };
	int[] _MonsterList3 = { 91209, 91204, 91208, 91205, 91206 };
	int[] _MonsterList4 = { 91210, 91209, 91211, 91208, 91207 };
	int[] _MonsterList5 = { 91211, 91212, 91213, 91213, 91215 };

	public OrimController() {
		Close = false;
	}

	public static synchronized OrimController getInstance() {
		if (_instance == null) {
			_instance = new OrimController();
		}
		return _instance;
	}

	public static synchronized OrimController reserveAdmission() {
		OrimController controller = getInstance();
		if (controller.admissionReserved || controller._InDunOpen) return null;
		controller.admissionReserved = true;
		return controller;
	}

	boolean isCurrentRoom() {
		synchronized (OrimController.class) {
			return _instance == this && _InDunOpen;
		}
	}

	public void cancelAdmission() {
		synchronized (OrimController.class) {
			if (_instance == this && admissionReserved && !_InDunOpen) admissionReserved = false;
		}
	}

	public void startAdmission(User[] players) {
		synchronized (OrimController.class) {
			if (_instance != this || !admissionReserved || _InDunOpen)
				throw new IllegalStateException("Orim admission is no longer reserved");
			playmember = java.util.Arrays.copyOf(players, players.length, User[].class);
			_InDunOpen = true;
			try {
				start();
			} catch (RuntimeException | Error failure) {
				_InDunOpen = false;
				clearPlayMember();
				throw failure;
			} finally {
				admissionReserved = false;
			}
		}
	}

	public boolean getInDunStart() {
		return _InDunStart;
	}

	public void setInDunStart(boolean indun) {
		_InDunStart = indun;
	}

	public boolean getInDunOpen() {
		return _InDunOpen;
	}

	public void setInDunOpen(boolean indun) {
		_InDunOpen = indun;
	}

	public synchronized int getPlayMembersCount() {
		return playmember.length;
	}

	private synchronized void removePlayMember(User pc) {
		final User[] current = playmember;
		for (int i = 0; i < current.length; i++) {
			if (current[i] != pc) continue;
			if (current.length == 1) playmember = EMPTY_MEMBERS;
			else {
				final User[] remaining = new User[current.length - 1];
				System.arraycopy(current, 0, remaining, 0, i);
				System.arraycopy(current, i + 1, remaining, i, remaining.length - i);
				playmember = remaining;
			}
			return;
		}
	}

	private synchronized void clearPlayMember() {
		playmember = EMPTY_MEMBERS;
	}

	public synchronized boolean isPlayMember(User pc) {
		for (User member : playmember) if (member == pc) return true;
		return false;
	}

	public synchronized User[] getPlayMemberArray() {
		return playmember.clone();
	}

	// The entry teleport is asynchronous. Only discard retired slots here;
	// the initial difficulty remains fixed for every subsequent stage.
	private int initialMemberCount() {
		for (User pc : playmember) {
			if (pc == null || pc.isLogoutStarted()) removePlayMember(pc);
		}
		return getPlayMembersCount();
	}

	private void checkMember() {
		// Read the player's teleport state outside the membership monitor.
		for (User pc : playmember) {
			if (pc == null) {
				removePlayMember(null);
				continue;
			}
			final var party = pc.getParty();
			if (pc.getMapId() != 9101 && !pc.IsTeleportingTo(9101) && pc.getMapId() != 9101) {
				removePlayMember(pc);
				if (party != null && party.isLeader(pc)) Close = true;
			} else {
				if (pc.isLogoutStarted()) removePlayMember(pc);
				if (party == null) Close = true;
			}
		}
	}

	public void attackFormat() {
		attackLoc = null;
	}

	public CNPC getShell1() {
		return shellNpc1;
	}

	public CNPC getShell2() {
		return shellNpc2;
	}

	public void setShell1(CNPC npc) {
		shellNpc1 = npc;
	}

	public void setShell2(CNPC npc) {
		shellNpc2 = npc;
	}

	public void spawnShell() {
		CSpawnUtil.spawn5(32792, 32809, (short)9101, 4, 91240, 1, false);
		CSpawnUtil.spawn5(32803, 32809, (short)9101, 5, 91240, 1, false);
		CSpawnUtil.spawn5(32798, 32806, (short)9101, 5, 91232, 1, false);
	}

	public void addScore(int i) {
		totalScore += i;
		scoreMark();
	}

	public int getDeCount() {
		return dependCount;
	}

	public void addDeCount() {
		dependCount += 1;
	}

	public int getAtCount() {
		return attackCount;
	}

	public void addAtCount() {
		attackCount += 1;
	}

	public void run() {
		try {
			setInDunOpen(true);
			setInDunStart(true);
			spawnShell();
			totalScore = 0;
			explain = false;
			try {
				Thread.sleep(10000L);
			} catch (Exception e) {
				
			}
			spawnCount = initialMemberCount();
			if (spawnCount == 0) return;

			MSGOrimAndPartyleader(0);
			if (!explain) {
				MSGOrimAndPartyleader(2);
			}
			if (Config.seadunshippass == 1){
				MSGOrimAndPartyleader(2);
			}

			MSGOrim(0, 0);
			SpawnMonster(0, 0);
			try {
				Thread.sleep(15000L);
			} catch (Exception e) {
				
			}
			getScore();
			int stage = 1;
			for (int stageNum = 1; stageNum <= 12; stageNum++) {
				dependCount = 0;
				attackCount = 0;
				shipType = 0;
				stage = stageNum;
				stageMark(stageNum);

				MSGOrim(1, stageNum);
				eventSpawn((stageNum - 1) % 3);
				try {
					Thread.sleep(15000L);
				} catch (Exception e) {
					
				}
				MSGOrim(2, stageNum);
				StarZone(1, 1);
				try {
					Thread.sleep(15000L);
				} catch (Exception e) {
					
				}
				attackFormat();

				MSGOrim(3, stageNum);
				StarZone(1, 1);
				try {
					Thread.sleep(15000L);
				} catch (Exception e) {
					
				}
				spawnShelling();

				if (Close) break;
				attackFormat();

				MSGOrim(4, stageNum);
				StarZone(1, 1);
				spawnShip(stageNum, 0);
				try {
					Thread.sleep(15000L);
				} catch (Exception e) {
					
				}
				attackFormat();

				MSGOrim(5, stageNum);
				try {
					Thread.sleep(10000L);
				} catch (Exception e) {
					
				}
				MSG1(stageNum, 0);

				MSG1(stageNum, 1);
				SpawnMonster(stageNum, 0);
				if ((stageNum == 4) || (stageNum == 8) || (stageNum == 12))
					Boss(stageNum);
				try {
					Thread.sleep(20000L);
				} catch (Exception e) {
					
				}
				getScore();
				MSG1(stageNum, 2);
				SpawnMonster(stageNum, 0);
				if (stageNum == 12)
					Boss(12);
				try {
					Thread.sleep(10000L);
				} catch (Exception e) {
					
				}
				getScore();
				if (_list1.size() > spawnCount + 1)
					MSGOrim(10, stageNum);
				try {
					Thread.sleep(10000L);
				} catch (Exception e) {
					
				}
				MSG1(stageNum, 3);
				SpawnMonster(stageNum, 0);

				if (stageNum == 12)
					Boss(12);
				try {
					Thread.sleep(15000L);
				} catch (Exception e) {
					
				}
				getScore();
				if (_list1.size() > spawnCount + 1) {
					MSGOrim(11, stageNum);
				}
				try {
					Thread.sleep(5000L);
				} catch (Exception e) {
					
				}
				getScore();

				for (int k = 0; k < 3; k++) {
					MSGOlden(1);
					SpawnMonster(stageNum, 1);
					try {
						Thread.sleep(10000L);
					} catch (Exception e) {
						
					}
					getScore();
				}

				MSGOlden(2);

				checkMember();
				Effect(3);
				try {
					Thread.sleep(2000L);
				} catch (Exception e) {
					
				}
				if (getPlayMembersCount() == 0) return;
				OrimFight summonTrd = OrimFight.getInstance(shipType);
				if (summonTrd.getState() == Thread.State.NEW) summonTrd.start();

				SpawnMonster(stageNum, 0);
				try {
					Thread.sleep(5000L);
				} catch (Exception e) {
					
				}
				MSGOrim(6, stageNum);
				try {
					Thread.sleep(20000L);
				} catch (Exception e) {
					
				}
				getScore();
				checkMember();

				if (Close) break;
			}
			if (stage == 12) {
				MSGOrim(12, stage);
				cuttleSpawn();
				try {
					Thread.sleep(100000L);
				} catch (Exception e) {
					
				}
			}
		} catch (RuntimeException failure) {
			LOG.log(Level.SEVERE, "Orim dungeon failed", failure);
		} finally {
			try {
				End();
			} finally {
				synchronized (OrimController.class) {
					_InDunOpen = false;
					if (_instance == this) _instance = null;
				}
			}
		}
	}

	private void getScore() {
		checkMember();
		final int count = getPlayMembersCount();
		if (count == 0) return;
		int subScore = 0;
		try{
		for (int i = 0; i < _list1.size(); i++) {
			CMonster mon = (CMonster) _list1.get(i);
			if ((mon.getCurrentHp() <= 0) || (mon.isDead())) {
				subScore += mon.getLevel() / count;
				_list1.remove(i);
			}
		}
		addScore(subScore);
		} catch (Exception e) {
			
		}
	}

	private void InDunclear() {
		_list.clear();
		_list1.clear();

		CMonster mob = null;
		CEffect efNpc = null;
		CNPC Npc = null;

		Iterator<CWorldObject> localIterator = CWorld.getInstance().getMapObjects(9101).iterator();
	
		while (localIterator.hasNext()) {
			Object obj = localIterator.next();
			if ((obj instanceof CMonster)) {
				mob = (CMonster) obj;
				if (!mob.isDead()) {
					mob.setDead(true);
					mob.setStatus(8);
					mob.setCurrentHp(0);
					mob.deleteMe();
				}
			} else if ((obj instanceof CEffect)) {
				efNpc = (CEffect) obj;
				if (efNpc.getNpcTemplate().get_npcId() != 91232)
					efNpc.deleteMe();
			} else if ((obj instanceof CNPC)) {
				Npc = (CNPC) obj;
				Npc.deleteMe();
			}
		}
	}

	private void Boss(int i) {
		CSpawnUtil.spawn3(32797, 32801, (short) 9101, 0, 91243, 1, false, 2000);
		switch (i) {
		case 4:
			int k1 = 91223 + CommonUtil.random(3);
			CSpawnUtil.spawn5(32797, 32801, (short)9101, 4, k1, 1, false);
			break;
		case 8:
			int k2 = 91223 + CommonUtil.random(3);
			CSpawnUtil.spawn5(32797, 32801, (short)9101, 4, k2, 1, false);
			break;
		case 12:
			for (int j = 0; j < 3; j++) {
				int bossId = 91226 + CommonUtil.random(6);
				CSpawnUtil.spawn5(32797, 32801, (short)9101, 4, bossId, 1, false);
			}
		}
	}

	private void cuttleSpawn() {
		CSpawnUtil.spawn5(32801, 32795, (short)9101, 4, 91200, 1, false);
		CSpawnUtil.spawn5(32804, 32796, (short)9101, 4, 91201, 1, false);
		CSpawnUtil.spawn5(32793, 32796, (short)9101, 4, 91201, 1, false);
	}

	private void eventSpawn(int i) {
		switch (i) {
		case 0:
			try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                    SC_EffectLocation.nativeWriter(32801,32788,8142),
                    Integer.MIN_VALUE,Integer.MAX_VALUE)) {
                    for (User pc : playmember)
                        try {
                            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,pc);
                            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,pc);
                        } catch(Exception e) {
                        }
                }
			break;
		case 1:
			for (int j = 0; j < 5; j++) {
				CSpawnUtil.spawn6(32799, 32788, (short)9101, 91241, 15, 10000, 9101);
			}
			break;
		case 2:
			for (int j = 0; j < 5; j++)
				CSpawnUtil.spawn6(32799, 32788, (short)9101, 91242, 20, 10000, 9101);
		}
	}

	private void spawnShip(int stageNum, int heading) {
		if ((stageNum == 4) && (totalScore > 1000)) {
			CSpawnUtil.spawn3(32797, 32819, (short)9101, heading, 91236, 1, false, 125000);
			shipType = 1;
		} else if ((stageNum == 8) && (totalScore > 2000)) {
			CSpawnUtil.spawn3(32797, 32819, (short)9101, heading, 91237, 1, false, 125000);
			shipType = 2;
		} else {
			CSpawnUtil.spawn3(32797, 32819, (short)9101, heading, 91234, 1, false, 125000);
			shipType = 0;
		}
	}

	private void SpawnMonster(int stageNum, int j) {
		int ran = 0;

		if (j == 0) {
			for (int k = 0; k < spawnCount * 3 / 2; k++) {
				ran = CommonUtil.random(_MonsterList[stageNum].length);
				CSpawnUtil.spawn5(32797, 32801, (short) 9101, 4, _MonsterList[stageNum][ran], 5, false);
			}
		} else {
			for (int k = 0; k < spawnCount; k++) {
				ran = CommonUtil.random(_MonsterList[stageNum].length);
				int x = 32789 + GameRandom.nextInt(18);
				int y = 32796 + GameRandom.nextInt(13);

				CSpawnUtil.spawn3(x, y, (short)9101, 0, 91244, 1, false, 2000);

				CSpawnUtil.spawn5(x, y, (short)9101, 4, _MonsterList[stageNum][ran], 1, false);
			}

			Effect(0);
		}
	}

	private void StarZone(int i, int j) {
		if (i == 1) {
			attackFormat();
		      int x = 32789 + GameRandom.nextInt(18);
		      int y = 32796 + GameRandom.nextInt(13);
			int time = j == 0 ? 10000 : 10000 + GameRandom.nextInt(10) * 1000;
			CSpawnUtil.spawn3(x, y, (short)9101, 0, 91238, 1, false, time);
			attackLoc = new CLocation(x, y, 9101);
		}

		if (j == 1) {
			if (spawnCount <= 2) {
				return;
			}
			dependLoc = new CLocation[spawnCount - 2];
			for (int k = 0; k < spawnCount - 2; k++) {
				dependLoc[k] = new CLocation();
			      int x1 = 32789 + GameRandom.nextInt(18);
			      int y1 = 32796 + GameRandom.nextInt(13);
				CSpawnUtil.spawn3(x1, y1, (short)9101, 0, 91239, 1, false, 10000 + GameRandom.nextInt(5) * 1000);
				dependLoc[k] = new CLocation(x1, y1, 9101);
			}
		}
	}

	private void sendMessage(String msg) {
        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenArrayBestEffort(
                playmember, SC_PacketBox.nativeGreenWriter(msg));
    }

	private void sendMessage1(String msg) {
          l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenArrayBestEffort(playmember,
                  SC_PacketBox.nativeColorNoticeWriter(SC_PacketBox.YELLOW_MESSAGE,msg));
      }

	private void sendMessage2(String msg) {
          l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenArrayBestEffort(playmember,
                  SC_PacketBox.nativeColorNoticeWriter(SC_PacketBox.RED_MESSAGE,msg));
      }

	private void talkPartyleader(String msg) {
        checkMember();
        final User[] members = playmember;
        if (members.length == 0 || members[0] == null) return;
        final User leader = members[0];
        final var party = leader.getParty();
        if (party == null || !party.isLeader(leader)) return;
        final var chatWire = SC_ChatPacket.nativeWriter(
                l1j.server.server.Opcodes.S_SAY, 15, leader.getId(), msg, true);
        if (chatWire == null) return;
        l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer shared = null;
        try {
            shared = new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                    chatWire, Integer.MIN_VALUE, Integer.MAX_VALUE);
            // The original loop sent the same packet to the leader once for
            // *each* viewer. Self must be sent once, before visible members.
            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(shared, leader);
            for (User viewer : CWorld.getInstance().getVisiblePlayer(leader)) {
                if (viewer == leader) continue; // Do not duplicate the self SEND if AOI includes self.
                l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipientBestEffort(shared, viewer);
            }
        } catch (RuntimeException noticeFailure) {
            // Narrative speech is optional, not the Orim round controller.
            java.util.logging.Logger.getLogger(OrimController.class.getName())
                    .log(java.util.logging.Level.WARNING, "Orim leader broadcast failed", noticeFailure);
        } finally {
            l1j.server.server.model.network.core.broadcast.CSharedBroadcast.closeOptional(shared);
        }
	}

	private void MSGOrimAndPartyleader(int i) {
		checkMember();
		switch (i) {
		case 0:
			sendMessage("오림: 여러분 당황하지 마시고 제 말을 들어주세요.");
			talkPartyleader("여러분 당황하지 마시고 제 말을 들어주세요.");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			sendMessage("오림: 스승님을 만나러 섬을 떠나 본토로 가고 있습니다.");
			talkPartyleader("오림은 지금 스승을 만나러 섬을 떠나 본토로 가고 있습니다.");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			sendMessage("오림: 저는 지금 흑마법사 올딘에게 쫓기고 있습니다.");
			talkPartyleader("오림은 지금 흑마법사 올딘에게 몰리우고 있습니다.");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 상황 설명이 필요 없다면, [alt + 1]으로 생략하겠습니다.");
			talkPartyleader("상황 설명이 필요 없다면, [alt + 1]으로 생략합니다.");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
		case 1:
			sendMessage("오림 : 우리 배를 공격하고 있는 것은 올딘이라 불리는 것입니다.");
			talkPartyleader("우리 배를 공격하고 있는 것은 올딘이라 불리는 것입니다.");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 우선 함포를 사용하는 방법을 알려 드리겠습니다.");
			talkPartyleader("우선 함포를 사용하는 방법을 알려 드리겠습니다.");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 잠시후 바닥에 붉은색 원이 생기면 중심에 들어가주세요.");
			talkPartyleader("잠시후 바닥에 붉은색 원이 생기면 중심에 들어가주세요.");
			try {
				Thread.sleep(3000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 저는 대포 사이에 있는 같은 무늬의 발판위에 서겠습니다.");
			talkPartyleader("저는 대포 사이에 있는 같은 무늬의 발판위에 서겠습니다.");
			StarZone(1, 0);
			try {
				Thread.sleep(3000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 그런 뒤, 제가 [alt + 4]를 누르게 되면 포가 발사됩니다.");
			talkPartyleader("그런 뒤, 제가 [alt + 4]를 누르게 되면 포가 발사됩니다.");
			try {
				Thread.sleep(10000L);
			} catch (Exception e) {
			}
			attackFormat();
			sendMessage("오림 : 시간이 없으니 다음으로 넘어가겠습니다.");
			talkPartyleader("시간이 없으니 다음으로 넘어가겠습니다.");
			try {
				Thread.sleep(3000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 하지만 적들도 공격을 하기 때문에, 방어 역시 필요합니다.");
			talkPartyleader("하지만 적들도 공격을 하기 때문에, 방어 역시 필요합니다.");
			try {
				Thread.sleep(3000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 방어를 위해서는, 노란색 원 안에 들어가 주세요.");
			talkPartyleader("방어를 위해서는, 노란색 원 안에 들어가 주세요.");
			StarZone(0, 1);
			try {
				Thread.sleep(3000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 저는 같은 자리에서 [alt + 2]로 방어 주문을 시전 합니다.");
			talkPartyleader("저는 같은 자리에서 [alt + 2]로 방어 주문을 시전 합니다.");
			try {
				Thread.sleep(12000L);
			} catch (Exception e) {
			}
		case 2:
			try {
				Thread.sleep(100L);
			} catch (Exception e) {
			}
		}
	}

	private void MSGOrim(int i, int stageNum) {
		checkMember();
		switch (i) {
		case 0:
			sendMessage("오림: 이제, 적의 공격에 대비해야 합니다. 서둘러 주세요.");
			Config.seadunshippass = 0;
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			sendMessage("오림: 배에 숨어들었던 몬스터들이 있습니다. 처치해주세요.");
			break;
		case 1:
			sendMessage("오림: 주변에 뭔가가 맴돌고 있는 기운이 감지됩니다. 조심하세요.");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			switch (stageNum) {
			case 1:
			case 4:
			case 7:
			case 10:
				sendMessage("오림 : 주변에 상어떼가 있습니다. 조심하세요.");
				break;
			case 2:
			case 5:
			case 8:
			case 11:
				sendMessage("오림: 근처에 바다 하피의 서식지가 있나 봅니다. 조심하세요.");
				break;
			case 3:
			case 6:
			case 9:
			case 12:
				sendMessage("오림 : 바다 드레이크네요. 신기하다고 가까이 가지 마세요.");
			}

			break;
		case 2:
			if (stageNum == 1)
				sendMessage("오림 : 적의 배가 다가오고 있습니다! 준비해주세요!");
			else if (stageNum == 4)
				sendMessage("오림 : 으..! 이번에 오는 배에서는 올딘의 기운이 느껴집니다!");
			else if (stageNum == 8)
				sendMessage("오림 : 조심하세요! 이번에 오는 배는 여느때보다 강한 기운이 있습니다.");
			else {
				sendMessage("오림 : 전보다 강한 기운이 느껴집니다! 조심하세요!");
			}
			Effect(0);
			break;
		case 3:
			sendMessage("오림 : 적의 공격으로 배가 손상됩니다. 여러번 손상되면 배가 침몰하니 주의하세요.");
			Effect(0);
			break;
		case 4:
			sendMessage("오림 : 배가 곧 충돌합니다! 바다에 빠지지 않게 조심하세요!");
			Effect(0);
			break;
		case 5:
			sendMessage("오림 : 배가 충돌하면, 적들이 뛰여들것입니다! 조심하세요!");
			Config.seadunship = 1;
			Effect(0);
			break;
		case 6:
			sendMessage("오림 : 어서 탈출하세요! 어딘가에 당신을 가둔 물건이 있을겁니다!");
			break;
		case 7:
			sendMessage("오림 : 배가 침몰하기 직전입니다. 어떻게든 배를 사수해야 합니다!");
			Effect(0);
			break;
		case 8:
			sendMessage("오림 : 배가 침몰합니다! 서둘러 탈출하세요! 이상태로는 무리입니다!");
			Effect(1);
			break;
		case 9:
			sendMessage("오림 : 거의다 물리쳤습니다. 조금 더 힘내주세요!");
			break;
		case 10:
			sendMessage("오림 : 난입한 적이 우리 배에 손상을 입히고 있습니다! 서둘러주세요!");
			break;
		case 11:
			sendMessage("오림 : 시간이 별로 없습니다. 서둘러주세요.");
			break;
		case 12:
			sendMessage("오림 : 저 징그러운건 뭐지! 위험해 보입니다!");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
			sendMessage("오림 : 으윽! 바다 생물까지 공격해 오고 있습니다! 하필, 이럴때!");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
		}
	}

	private void MSG1(int stageNum, int j) {
		checkMember();
		switch (j) {
		case 0:
			sendMessage1("전투가 시작됩니다 [" + stageNum + "/12]");
			try {
				Thread.sleep(5000L);
			} catch (Exception e) {
			}
		case 1:
			sendMessage1("첫번째 부대가 난입 했습니다.");
			break;
		case 2:
			sendMessage1("두번째 부대가 난입 했습니다.");
			break;
		case 3:
			if ((stageNum == 4) || (stageNum == 8) || (stageNum == 12))
				MSGOrim(9, 0);
			else
				sendMessage1("세번째 부대가 난입 했습니다.");
		}
	}

	private void MSGOlden(int i) {
		checkMember();
		switch (i) {
		case 1:
			sendMessage2("올딘 : 게으른것들! 어서 나가 싸워라! 저것들을 다 쓸어버려!");
			break;
		case 2:
			sendMessage2("올딘 : 저놈을 잡아 들여라!");
		}
	}

	private void stageMark(int stageNum) {
          checkMember();
          l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenArrayBestEffort(playmember,SC_PacketBox.nativeRoundWriter(stageNum));
      }

	private void scoreMark() {
          checkMember();
          l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendWrittenArrayBestEffort(playmember,
                  SC_PacketBox.nativeScoreWriter(Integer.toString(totalScore)));
      }

	public void addMonList(CNPC npc) {
		if (npc == null) return;
		_list.add(npc);
	}

	private void EndTelePort() {
		checkMember();
		for (User c : playmember)
		c.TeleportToLocation(32596, 32916, 0, 5, 169, true, false);
	}

	private void Effect(int i) {
        final int first = switch(i) {
            case 0,1 -> 1;
            case 2 -> 2;
            case 3 -> 4;
            default -> 0;
        };
        if(first==0)return;
        try(var primary=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                SC_PacketBox.nativeHadinDisplayWriter(first),
                Integer.MIN_VALUE,Integer.MAX_VALUE);
            var secondary=i==0 ? new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                SC_PacketBox.nativeHadinDisplayWriter(2),
                Integer.MIN_VALUE,Integer.MAX_VALUE) : null) {
            for (User c : playmember)
                try {
                    l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(primary,c);
                    if(secondary!=null)
                        l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(secondary,c);
                } catch(Exception e) {
                }
        }
    }

	private void spawnShelling() {
		checkMember();
		for (int shellCount = 0; shellCount < 5 - attackCount / 2; shellCount++) {
			for (User pc : playmember)
				try {
					int x = 32789 + GameRandom.nextInt(18);
					int y = 32796 + GameRandom.nextInt(13);
					SC_EffectLocation.send(pc, x, y, 762);
					SC_EffectLocation.send(pc, x, 32815, 8233);
				} catch (Exception e) {
					
				}
			Effect(2);
			try {
				Thread.sleep(1000L);
			} catch (Exception e) {
				
			}
			if (shellCount + 1 > dependCount) {
				int x = 32789 + GameRandom.nextInt(18);
				int y = 32796 + GameRandom.nextInt(13);

				CSpawnUtil.spawn5(x, y, (short)9101, 4, 91233, 1, false);
				dangerCount += 1;
				if (dangerCount == 15) {
					MSGOrim(7, 0);
					try {
						Thread.sleep(5000L);
					} catch (Exception e) {
						
					}
				} else if (dangerCount > 17) {
					MSGOrim(8, 0);
					try {
						Thread.sleep(10000L);
					} catch (Exception e) {
						
					}
					Close = true;
					break;
				}
			}
		}
	}

	public Boolean dependTrap() {
		int count = 0;
		if (dependLoc == null){
			return  Boolean.valueOf(false);
		}
		if ( dependLoc.length == 0) {
			return Boolean.valueOf(false);
		}
		checkMember();
		final User[] present = playmember;
		for (int i = 0; i < dependLoc.length; i++) {
			for (User pc : present)
				try {
					if (pc.getMapId() == 9101 && (pc.getX() == dependLoc[i].getX()) && (pc.getY() == dependLoc[i].getY()))
						count++;
				} catch (Exception e) {
					
				}
		}
		if (count == dependLoc.length) {
			return Boolean.valueOf(true);
		}
		return Boolean.valueOf(false);
	}

	public Boolean attackTrap() {
		checkMember();
		if (attackLoc == null)
			return Boolean.valueOf(false);
		boolean tr = false;
		for (User pc : playmember) {
			try {
				if (pc.getMapId() == 9101 && (pc.getX() == attackLoc.getX()) && (pc.getY() == attackLoc.getY()))
					tr = true;
			} catch (Exception e) {
				
			}
		}
		return Boolean.valueOf(tr);
	}

	private void End() {
		setInDunStart(false);
		try {
			EndTelePort();
		} finally {
			try { InDunclear(); }
			finally { clearPlayMember(); }
		}
		CWorld.getInstance().broadcastServerMessage("해상던전이 초기화 되였습니다.");
	}
}