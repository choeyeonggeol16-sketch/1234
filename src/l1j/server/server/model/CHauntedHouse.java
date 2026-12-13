// 유령의 집 참가자를 관리하고 경기 준비와 진행을 맡는다.
package l1j.server.server.model;

import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CFieldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_CharVisualUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.door.CDoorDB;
import l1j.server.server.model.world.instance.CInstantZoneWork;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.CNPCClassConst;
import l1j.server.server.utils.GameUtils;

public class CHauntedHouse implements Runnable {
    private static final Logger GAME_NOTICE_LOG =
            Logger.getLogger(CHauntedHouse.class.getName());

	public static final int STATUS_NONE = 0;
	public static final int STATUS_READY = 1;
	public static final int STATUS_PLAYING = 2;
	public static final int STATUS_CLEANUP = 3;

	public static final int EXECUTE_STATUS_NONE = 0;
	public static final int EXECUTE_STATUS_PREPARE = 1;
	public static final int EXECUTE_STATUS_READY = 2;
	public static final int EXECUTE_STATUS_PROGRESS = 3;
	public static final int EXECUTE_STATUS_FINALIZE = 4;

	private final ArrayList<User> _members = new ArrayList<User>();

	private int _hauntedHouseStatus = STATUS_NONE;
	private int _executeStatus = EXECUTE_STATUS_NONE;
	private int _count = 0;

	private CNPC _guide = null;
	private CFieldObject _fire = null;

	private static final CHauntedHouse INSTANCE = new CHauntedHouse();

	public static CHauntedHouse getInstance() {
		return INSTANCE;
	}

	@Override
	public void run() {
		try {
			switch (_executeStatus) {
			case EXECUTE_STATUS_NONE: {
				if (getHauntedHouseStatus() == STATUS_READY) {
					_executeStatus = EXECUTE_STATUS_PREPARE;
					CInstantZoneWork.scheduleRequired(this, 60000L);
				} else {
					CInstantZoneWork.scheduleRequired(this, 1000L);
				}
			}
				break;

			case EXECUTE_STATUS_PREPARE: {
				removeRetiredMembers();

				if (readyHauntedHouse()) {
					_count = 10;

					_executeStatus = EXECUTE_STATUS_READY;
				} else {
					_executeStatus = EXECUTE_STATUS_NONE;
				}

				CInstantZoneWork.scheduleRequired(this, 1000L);
			}
				break;

			case EXECUTE_STATUS_READY: {
				if (countDown()) {
					removeRetiredMembers();
					startHauntedHouse();

					_count = 60 * 5;

					_executeStatus = EXECUTE_STATUS_PROGRESS;
				}

				CInstantZoneWork.scheduleRequired(this, 1000L);
			}
				break;

			case EXECUTE_STATUS_PROGRESS: {

				if (getHauntedHouseStatus() == STATUS_CLEANUP) {
					if (endCountDown()) {
						_executeStatus = EXECUTE_STATUS_FINALIZE;
						CInstantZoneWork.scheduleRequired(this, 5 * 60 * 000L);
					} else {
						CInstantZoneWork.scheduleRequired(this, 1000L);
					}
				} else {
					if (--_count == 0) {
						if (_count % 10 == 0)
						{
							removeRetiredMembers();
						}

						endHauntedHouse();

					}
					CInstantZoneWork.scheduleRequired(this, 1000L);
				}
			}
				break;

			case EXECUTE_STATUS_FINALIZE: {
				_executeStatus = EXECUTE_STATUS_NONE;
				setHauntedHouseStatus(STATUS_NONE);

				CInstantZoneWork.scheduleRequired(this, 1000L);
			}
				break;
			}
		} catch (Exception e) {
		}
	}

	public void addMember(User pc) {
		final int position;
		synchronized (_members) {
			if (pc.isLogoutStarted()) return;
			if (_members.contains(pc)) position = 0;
			else {
				_members.add(pc);
				position = _members.size();
			}
		}
		if (position != 0) {
			SC_ServerMessage.send(pc, 1253, Integer.toString(position));

			if (getMembersCount() > 1) {
				if (getHauntedHouseStatus() == STATUS_NONE) {
					setHauntedHouseStatus(STATUS_READY);
				}

				final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_MessageYN.nativeWriter(1256,""));
				try {
for (User player : getMembersArray()) {
					if (player.getMap().getId() != 5140)
						GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,player);
				}
} finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }
			}
		} else {
			SC_ServerMessage.send(pc, 1254);
		}

	}

	public void clearBuff(User pc) {

		CSkillUse.cast(pc, CSkillId.CANCELLATION, pc.getId(), pc.getX(), pc.getY(), null, 0, CSkillUse.TYPE_LOGIN);

		int classId = pc.getClassId();
		pc.setCurrentSprite(classId);
		pc.sendShape(classId);
		CItem weapon = pc.getWeapon();
		if (weapon != null) {
			final long charVisual = SC_CharVisualUpdate.pack(pc);
			SC_CharVisualUpdate.sendPacked(pc, charVisual);
			SC_CharVisualUpdate.broadcastPacked(pc, charVisual);
		}
	}

	private boolean readyHauntedHouse() {
		if (getMembersCount() < 2) {
			final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_ServerMessage.nativeWriter(1264));
			try {
            for (User pc : getMembersArray()) {
				if (pc.getMapId() == 5140) {
					GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,pc);
					pc.getInventory().CreateOrAddItem(40308, 1000);

					pc.TeleportToLocation(32624, 32813, 4, pc.getHeading(), 169, true, false);
				}
				removeMember(pc);

				setHauntedHouseStatus(STATUS_NONE);
			}
        } finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }
            setHauntedHouseStatus(STATUS_NONE);
			return false;
		}

		setHauntedHouseStatus(STATUS_PLAYING);

		try {
            CSharedBroadcast.sendWrittenArrayBestEffort(getMembersArray(),SC_ServerMessage.nativeWriter(1257));
        } catch (RuntimeException failure) {
            GAME_NOTICE_LOG.log(Level.WARNING,
                    "Haunted House start notice failed", failure);
        }

		return true;
	}

	public void removeRetiredMembers() {
		for (User pc : getMembersArray()) {
			if (pc.getMapId() != 5140) {
				removeMember(pc);
			}
		}

		for (User pc : CWorld.getInstance().getAllPlayers3()) {
			if (pc.getMapId() == 5140 && !isMember(pc)) {
				pc.TeleportToLocation(32624, 32813, 4, pc.getHeading(), 169, true, false);
			}
		}
	}

	private void broadcast(String msg) {
        final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_SystemMessage.nativeWriter(msg));
        try {
            for(User pc:getMembersArray()){
                if(pc.getMapId()==5140)
                    GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,pc);
            }
        } finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }
    }

	private void npcBroadcast(String msg) {
		if (_guide == null) {
			for (CNPC npc : CWorld.getInstance().getNpcsByTemplateId(80085)) {
				if (npc.getClusterMapId() == 4) {
					_guide = npc;
					break;
				}
			}
		}

		if (_guide == null) {
			return;
		}

		final CSharedBroadcast.NativeWireWriter wire;
        try { wire = SC_NpcChatPacket.nativeNpcWriter(_guide,msg,2); }
        catch (RuntimeException failure) {
            GAME_NOTICE_LOG.log(Level.WARNING,
                    "Haunted House NPC notice encoding failed", failure);
            return;
        }
        if(wire==null)return;
        final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, wire);
        try {
            for (User pc : getMembersArray()) {
                if (pc.getMapId() == 5140) {
                    GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,pc);
                }
            }
        } finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }
	}

	private boolean countDown() {
		if (_count == 0) {
			return true;
		}

		broadcast(_count + "초후 게임이 시작됩니다.");

		--_count;

		return false;

	}

	private boolean endCountDown() {
		if (_count == 0) {
			kickAllPlayers();
			closeDoor();

			return true;
		}

		broadcast(_count + "초후 유령의 집 밖으로 이동합니다.");

		--_count;

		return false;

	}

	private void startHauntedHouse() {
		openDoor();

		if (_fire == null) {
			spawnFire();
		}

	}

	private void openDoor() {
		setDoorOpen(true);
	}

	private void closeDoor() {
		setDoorOpen(false);
	}

	private void setDoorOpen(boolean open) {
		final CDoor door = CDoorDB.getInstance().GetDoor(3001);
		if (door == null || door.getMapId() != 5140 || CWorld.getInstance().findObject(door.getId()) != door) return;
		if (open) door.Open();
		else door.Close();
	}

	public void spawnFire() {
		try {
			CNPCClassConst npcTemplate = CObjectDB.GetNPC(81171);
			if (npcTemplate != null) {
				try {
					CNPC npc = CObjectDB.CreateNPC(npcTemplate);

					npc.setId(IdFactory.getInstance().nextId());
					npc.setMap((short) 5140);
					npc.setX(32871);
					npc.setY(32830);
					npc.setHomeX(32871);
					npc.setHomeY(32830);
					npc.setHeading(0);

					CWorld.getInstance().storeAndEnterWorld(npc);
					CWorldObject object = CWorld.getInstance().findObject(npc.getId());
					_fire = (CFieldObject) object;
					_fire.onNpcAI();
					_fire.refreshLight();
					_fire.startChat(CNPC.CHAT_TIMING_APPEARANCE);
				} catch (Exception e) {
				}
			}
		} catch (Exception exception) {
		}
	}

	private void despawnFire() {
		if (_fire != null) {
			_fire.deleteMe();
			_fire = null;
		}
	}

	private void kickAllPlayers() {
		for (User pc : getMembersArray()) {
			if (pc.getMapId() == 5140) {
				pc.TeleportToLocation(32624, 32813, 4, pc.getHeading(), 169, true, false);
			}
		}

		clearMembers();
	}

	public void endHauntedHouse() {
		setHauntedHouseStatus(STATUS_CLEANUP);

		npcBroadcast("시간이 다 되었군. 다음에 또 보세나.");

		_count = 5;
	}

	public void endHauntedHouse(User pc) {
		setHauntedHouseStatus(STATUS_CLEANUP);
		SC_SystemMessage.send(pc, "영혼의 불꽃을 파괴했습니다.");

		final CItem item = CObjectDB.CreateItem(41308);

		if (item != null) {
			try {
				if (pc.getInventory().CheckAddable(item, 1) == CInventory.OK) {
					item.setCount(1);
					if (pc.getInventory().CreateOrAddItem(item) != null) {
						SC_ServerMessage.send(pc, 403, item.getLogName());

						if (GameRandom.isWinning(100, 33)) {
							CItem bonus = pc.getInventory().CreateOrAddItem(3000023, 1);
							if (bonus != null) {
								SC_ServerMessage.send(pc, 403, bonus.getNumberedName(1));
							}
						}
					}
				}
			} finally {
				if (pc.getInventory().GetByServerID(item.getId()) != item) {
					CWorld.getInstance().removeObject(item);
				}
			}
		}

		despawnFire();

		npcBroadcast("예상보다 일찍 도착했군.");

		_count = 5;
	}

	public void removeMember(User pc) {
		synchronized (_members) { _members.remove(pc); }
	}

	public void clearMembers() {
		synchronized (_members) { _members.clear(); }
	}

	public boolean isMember(User pc) {
		synchronized (_members) { return _members.contains(pc); }
	}

	public User[] getMembersArray() {
		synchronized (_members) { return _members.toArray(new User[_members.size()]); }
	}

	public int getMembersCount() {
		synchronized (_members) { return _members.size(); }
	}

	private void setHauntedHouseStatus(int i) {
		_hauntedHouseStatus = i;
	}

	public int getHauntedHouseStatus() {
		return _hauntedHouseStatus;
	}
}
