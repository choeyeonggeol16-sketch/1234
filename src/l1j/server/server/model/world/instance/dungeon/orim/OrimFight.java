package l1j.server.server.model.world.instance.dungeon.orim;

import java.util.ArrayList;
import java.util.Iterator;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CSpawnUtil;

class OrimFight extends Thread {
	private static OrimFight _instance;
	public CNPC oldin = null;

	private final int type;
	private OrimController room;
	User summonChar = null;

	private ArrayList<CNPC> _mimikList = new ArrayList<CNPC>();

	public static OrimFight getInstance(int type) {
		OrimController current = OrimController.getInstance();
		synchronized (OrimFight.class) {
			if (_instance == null || _instance.room != current) _instance = new OrimFight(type, current);
			return _instance;
		}
	}

	private OrimFight(int t, OrimController current) {
		room = current;
		type = t;
	}

	@Override
	public void run() {
		try {
			// A delayed worker must never select players from a later voyage.
			if (!room.isCurrentRoom()) return;
			summonChar = selectMember();
			if (summonChar != null) fight();
		} finally {
			// A skipped or failed fight must not pin actors or return a spent Thread.
			summonChar = null;
			oldin = null;
			_mimikList.clear();
			synchronized (OrimFight.class) {
				room = null;
				if (_instance == this) _instance = null;
			}
		}
	}

	private User selectMember() {
		User[] members = room.getPlayMemberArray();
		return members.length == 0 ? null : members[GameRandom.nextInt(members.length)];
	}

	private void fight() {
		int ranDie = GameRandom.nextInt(3) + 1;
		if (!summonChar.isLogoutStarted() && !summonChar.isDead() && room.isCurrentRoom()) {
			switch (type) {
			case 0:
				for (int i = 0; i < 3; i++) {
					CSpawnUtil.spawn5(32673, 32801, (short) 9101, 4, 91222, 8, false);
				}

				CSpawnUtil.spawn5(32676, 32796, (short)9101, 4, 91243, 1, false);
				CSpawnUtil.spawn5(32676, 32796, (short)9101, 4, 91235, 1, false);

				summonChar.TeleportToLocation(32673, 32801, 9101, 2, 169, true, false);
				break;
			case 1:
				for (int i = 0; i < 3; i++) {
					CSpawnUtil.spawn5(32735, 32862, (short)9101, 4, 91222, 8, false);
				}

				CSpawnUtil.spawn5(32739, 32857, (short)9101, 4, 91243, 1, false);
				CSpawnUtil.spawn5(32739, 32857, (short)9101, 4, 91235, 1, false);

				summonChar.TeleportToLocation(32735, 32862, 9101, 2, 169, true, false);
				break;
			case 2:
				for (int i = 0; i < 3; i++) {
					CSpawnUtil.spawn5(32799, 32863, (short)9101, 4, 91222, 8, false);
				}

				CSpawnUtil.spawn5(32804, 32857, (short)9101, 4, 91243, 1, false);
				CSpawnUtil.spawn5(32804, 32857, (short)9101, 4, 91235, 1, false);

				summonChar.TeleportToLocation(32799, 32863, 9101, 2, 169, true, false);
			}

			getOwnNpc();
			oldinMSG(1);
			try {
				Thread.sleep(8000L);
			} catch (InterruptedException e) {
				e.printStackTrace();
			}
			if (!room.isCurrentRoom()) return;
			oldinMSG(2);
			int boundTime = 0;
			while (room.isCurrentRoom() && dieMimik() < ranDie) {
				try {
					Thread.sleep(1000L);
				} catch (InterruptedException e) {
					e.printStackTrace();
				}
				boundTime++;
				if (boundTime == 15)
					break;
			}
			if (!room.isCurrentRoom()) return;
			if (!summonChar.isLogoutStarted() && room.isPlayMember(summonChar)) {
				if (boundTime == 15)
					summonChar.TeleportToLocation(32582, 32927, 0, 5, 169, true, false);
				else
					summonChar.TeleportToLocation(32797, 32801, 9101, 5, 169, true, false);
			}
			ownEnd();
		}
	}

	private void getOwnNpc() {
		CWorld world = CWorld.getInstance();
		var guides = world.getNpcsByTemplateId(91235);
		if (!guides.isEmpty()) oldin = guides.getLast();
		_mimikList.addAll(world.getNpcsByTemplateId(91222));
	}

	int dieMimik() {
		int dieCount = 0;
		for (int i = 0; i < _mimikList.size(); i++) {
			if (((CNPC) _mimikList.get(i)).isDead()) {
				dieCount++;
			}
		}
		return dieCount;
	}

	private void oldinMSG(int i) {
		switch (i) {
		case 1:
			SC_NpcChatPacket.broadcastNpc(oldin, oldin, "자네는 지금 오림에게 속고 있는거야.", 0);
			break;
		case 2:
			SC_NpcChatPacket.broadcastNpc(oldin, oldin, "그를 믿어서는 안돼!. 어서 이 배를 빠져 나가 말하는 섬으로 돌아가!", 0);
		}
	}

	private void ownEnd() {
		for (int i = 0; i < _mimikList.size(); i++) {
			if (!((CNPC) _mimikList.get(i)).isDead()) {
				((CNPC) _mimikList.get(i)).setDead(true);
				((CNPC) _mimikList.get(i)).setStatus(8);
				((CNPC) _mimikList.get(i)).setCurrentHp(0);
				((CNPC) _mimikList.get(i)).deleteMe();
			}
		}

		CNPC Npc = null;

		Iterator<CWorldObject> localIterator = CWorld.getInstance().getMapObjects(9101).iterator();

		while (localIterator.hasNext()) {
			Object obj = localIterator.next();
			if ((obj instanceof CNPC)) {
				Npc = (CNPC) obj;
				if ((Npc.getNpcTemplate().get_npcId() != 91243) && (Npc.getNpcTemplate().get_npcId() != 91235)) 
					continue;
				Npc.deleteMe();
			}

		}
	}
}