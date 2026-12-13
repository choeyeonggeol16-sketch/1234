// 펫 레이싱 참가자와 경유지 통과 상황을 관리한다.
package l1j.server.server.model;

import java.util.ArrayList;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.transform.TransformType;
import l1j.server.server.model.network.core.sc.packet.SC_EtcPacket;
import l1j.server.server.model.network.core.sc.packet.SC_GameEnd;
import l1j.server.server.model.network.core.sc.packet.SC_GameList;
import l1j.server.server.model.network.core.sc.packet.SC_GameOver;
import l1j.server.server.model.network.core.sc.packet.SC_GameRap;
import l1j.server.server.model.network.core.sc.packet.SC_GameStart;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_NpcChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.door.CDoorDB;
import l1j.server.server.model.world.instance.CInstantZoneWork;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.GameUtils;

@SuppressWarnings("unchecked")
public class CRacing implements Runnable
{
    private static final Logger GAME_NOTICE_LOG =
            Logger.getLogger(CRacing.class.getName());

	public static final int STATUS_NONE = 0;
	public static final int STATUS_READY = 1;
	public static final int STATUS_PLAYING = 2;
	public static final int STATUS_CLEANUP = 3;

	public static final int EXECUTE_STATUS_NONE = 0;
	public static final int EXECUTE_STATUS_PREPARE = 1;
	public static final int EXECUTE_STATUS_READY = 2;
	public static final int EXECUTE_STATUS_PROGRESS = 3;
	public static final int EXECUTE_STATUS_FINALIZE = 4;

	private int _gameStatus = STATUS_NONE;
	private int _executeStatus = EXECUTE_STATUS_NONE;
	private int _count = 0;

	private static final short mapId = 5143;

	public final int 일반 = 0;
	public final int 순위00 = 1;
	public final int 순위01 = 2;
	public final int 순위02 = 3;
	public final int 순위03 = 4;
	public final int 순위10 = 5;
	public final int 순위11 = 6;
	public final int 순위12 = 7;
	public final int 순위13 = 8;
	public final int 순위20 = 9;
	public final int 순위21 = 10;
	public final int 순위22 = 11;
	public final int 순위23 = 12;
	public final int 순위30 = 13;
	public final int 순위31 = 14;
	public final int 순위32 = 15;
	public final int 순위33 = 16;
	public final int 순위99 = 17;

	private static final CRacing instance = new CRacing();

	public static CRacing getInstance(){
		return instance;
	}

	private final ArrayList<User> _List[] = new ArrayList[18];

	{
		for(int i = 0; i < 18; i++) _List[i] = new ArrayList<User>();
	}

	private CRacing(){}

	private int Rnd(int rnd){
		return (int)(GameRandom.nextDouble() * rnd);
	}

	@Override
	public void run() {
		try{
			switch(_executeStatus)
			{
				case EXECUTE_STATUS_NONE:
				{
					if( getGameStatus() == STATUS_READY )
					{
						_executeStatus = EXECUTE_STATUS_PREPARE;

						npcBroadcast("잠시후 펫 레이싱을 진행하겠습니다.");

						CInstantZoneWork.scheduleRequired(this, 60000L);
					}
					else
					{
						CInstantZoneWork.scheduleRequired(this, 1000L);
					}
				}
				break;

				case EXECUTE_STATUS_PREPARE:
				{
					removeRetiredMembers();

					if( readyPetRacing() )
					{
						_count = 5;

						_executeStatus = EXECUTE_STATUS_READY;
					}
					else
					{
						_executeStatus = EXECUTE_STATUS_NONE;
					}

					CInstantZoneWork.scheduleRequired(this, 1000L);
				}
				break;

				case EXECUTE_STATUS_READY:
				{
					if( countDown() )
					{
						removeRetiredMembers();
						startPetRacing();

						_count = 60 * 5;

						_executeStatus = EXECUTE_STATUS_PROGRESS;
					}

					CInstantZoneWork.scheduleRequired(this, 1000L);
				}
				break;

				case EXECUTE_STATUS_PROGRESS:
				{

					if( getGameStatus() == STATUS_CLEANUP )
					{
						if( endCountDown() )
						{
							_executeStatus = EXECUTE_STATUS_FINALIZE;
							CInstantZoneWork.scheduleRequired(this, 5 * 60 * 000L);
						}
						else
						{
							CInstantZoneWork.scheduleRequired(this, 1000L);
						}
					}
					else
					{
						if( --_count == 0 )
						{
							if( _count % 10 == 0 )
							{
								removeRetiredMembers();
							}

							endGame();

						}
						CInstantZoneWork.scheduleRequired(this, 1000L);
					}
				}
				break;

				case EXECUTE_STATUS_FINALIZE:
				{
					_executeStatus = EXECUTE_STATUS_NONE;
					setGameStatus(STATUS_NONE);

					CInstantZoneWork.scheduleRequired(this, 1000L);
				}
				break;
			}
		}catch(Exception e){
		}
	}

	public void removeRetiredMembers() {
		for(int i = 0; i < 18; i++)
		{
			for (User pc : toArray(i)) {
				if (pc.getMapId() != getMapId()) {
					removeMember(pc);
				}
			}
		}

		for (User pc : CWorld.getInstance().getAllPlayers3())
		{
			if( pc.getMapId() == getMapId() && !isMember(pc))
			{
				pc.TeleportToLocation(32616 + Rnd(4), 32774 + Rnd(4), 4, 5, 169, true, false);
			}
		}
	}

	public synchronized void removeMember(User pc) {
		for (ArrayList<User> members : _List) members.remove(pc);
	}

	public synchronized boolean advanceCheckpoint(User pc, int previous, int checkpoint) {
		final ArrayList<User> roster = _List[일반];
		final ArrayList<User> reached = _List[checkpoint];
		if (pc.isLogoutStarted() || !_List[previous].contains(pc)
				|| reached.contains(pc) || !roster.remove(pc)) return false;
		roster.add(reached.size(), pc);
		reached.add(pc);
		return true;
	}

	public synchronized int getMembersCount()
	{
		int memberCount = 0;
		for(int i = 0; i < 18; i++)
		{
			memberCount += _List[i].size();
		}

		return memberCount;
	}

	public synchronized boolean isMember(User pc)
	{
		for(int i = 0; i < 18; i++)
		{
			if(_List[i].contains(pc))
			{
				return true;
			}
		}

		return false;
	}

	private boolean readyPetRacing() {
		if( size(일반) < 2 )
		{
			final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_ServerMessage.nativeWriter(1264));
			try {
            for(int i = 0; i < 18; i++)
			{
				for (User pc : toArray(i)) {
					if(pc.getMapId() == getMapId()){
						GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,pc);
						pc.getInventory().CreateOrAddItem(40308, 1000);

						pc.TeleportToLocation(32616 + Rnd(4), 32774 + Rnd(4), 4, 5, 169, true, false);
					}
					removeMember(pc);

					setGameStatus(STATUS_NONE);
				}
			}
        } finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }
            setGameStatus(STATUS_NONE);
			return false;
		}

		setGameStatus(STATUS_PLAYING);

		int i = 0;
		final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_ServerMessage.nativeWriter(1258));
		try {
            final var startShared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_GameStart.nativeWriter());
            final var rapShared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_GameRap.nativeWriter(1));
            final var etcShared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_EtcPacket.nativeWriter());
            try {
            final User[] racers = toArray(일반);
            for (User pc : racers) {
			pc.Transform(5065, 1000,TransformType.NPC, false);
			GameUtils.sendGameNotice(GAME_NOTICE_LOG, startShared,pc);
			GameUtils.sendGameNotice(GAME_NOTICE_LOG, rapShared,pc);
            try {
                SC_GameList.send(pc.getNetConnection(), i++, racers);
            } catch (RuntimeException failure) {
                GAME_NOTICE_LOG.log(Level.WARNING,
                        "Racing game-list notice failed", failure);
            }
			GameUtils.sendGameNotice(GAME_NOTICE_LOG, etcShared,pc);

			GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,pc);

		}
} finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, etcShared); GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, rapShared); GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, startShared); }
        } finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }

		return true;
	}

	private void startPetRacing(){
		openDoor();
	}

	private void openDoor()
	{
		setDoorsOpen(true);
	}

	private void closeDoor()
	{
		setDoorsOpen(false);
	}

	private void setDoorsOpen(boolean open) {
		final CWorld world = CWorld.getInstance();
		for (CDoor door : CDoorDB.getInstance().GetSpriteDoors(6677)) {
			if (!door.equalsCurrentSprite(6677) || world.findObject(door.getId()) != door) continue;
			if (open) door.Open();
			else door.Close();
		}
	}

	private void broadcast(String msg)
    {
        final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_SystemMessage.nativeWriter(msg));
        try {
            for(int i=0;i<18;i++){
                for(User pc:toArray(i)){
                    if(pc.getMapId()==getMapId())
                        GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,pc);
                }
            }
        } finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }
    }

	private void npcBroadcast(String msg)
	{
		for (CNPC npc : CWorld.getInstance().getNpcsByTemplateId(300000)) {
			try {
				SC_NpcChatPacket.broadcastNpc(npc, npc, "잠시후 펫 레이싱을 진행하겠습니다.", 2);
			} catch (RuntimeException failure) {
				GAME_NOTICE_LOG.log(Level.WARNING, "Racing NPC notice failed", failure);
			}
		}
	}

	private boolean countDown()
	{
		--_count;

		if( _count == 0 )
		{
			return true;
		}

		return false;
	}

	private void kickAllPlayers()
	{
		final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_GameEnd.nativeWriter());
		try {
for(int i = 0; i < 18; i++)
		{
			for (User pc : toArray(i)) {
				if (pc.getMapId() == getMapId()) {
					GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,pc);
					pc.TeleportToLocation(32624, 32813, 4, 5, 169, true, false);
				}
			}
		}
} finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }

		clear();
	}

	private boolean endCountDown()
	{
		if( _count == 0 )
		{
			kickAllPlayers();
			closeDoor();

			return true;
		}

		broadcast( _count + "초후 밖으로 이동합니다." );

		--_count;

		return false;

	}

	public void endGame()
	{
		if( getGameStatus() != STATUS_PLAYING )
		{
			return;
		}

		final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_GameOver.nativeWriter());
		try {
for(User c : CWorld.getInstance().getOnlinePlayersOnMap(getMapId())){
			if(c.getMapId() == getMapId()){
				GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,c);
			}
		}
} finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }

		_count = 10;

		setGameStatus(STATUS_CLEANUP);
	}

	public void setGameStatus(int status)
	{
		_gameStatus = status;
	}

	public int getGameStatus()
	{
		return _gameStatus;
	}
	public synchronized int size(int index){
		return _List[index].size();
	}
	public synchronized User[] toArray(int index){
		return _List[index].toArray(User[]::new);
	}
	public synchronized User toArray(int index, int i){
		return (User) _List[index].get(i);
	}
	public synchronized ArrayList<User> arrayList(int index){
		return new ArrayList<>(_List[index]);
	}
	public void add(int index, User c){
		final boolean added;
		synchronized (this) {
			if (c.isLogoutStarted()) return;
			added = !_List[index].contains(c);
			if (added) _List[index].add(c);
		}
		if(added){

			if(index == 일반 )
			{
				SC_ServerMessage.send(c, 1253, Integer.toString(size(index)));

				if( size(index) > 1)
				{
					if(getGameStatus() == STATUS_NONE){
						setGameStatus(STATUS_READY);
					}

					final var shared = GameUtils.openGameBroadcast(GAME_NOTICE_LOG, SC_MessageYN.nativeWriter(1256,""));
					try {
for(User player : toArray(일반)){
						if(player.getMap().getId() != getMapId()) GameUtils.sendGameNotice(GAME_NOTICE_LOG, shared,player);
					}
} finally { GameUtils.closeGameBroadcast(GAME_NOTICE_LOG, shared); }
				}
			}
		}
		else if(index == 일반)
		{
			SC_ServerMessage.send(c, 1254);
		}
	}
	public synchronized void remove(int index, User c){
		if (index == 일반) removeMember(c);
		else _List[index].remove(c);
	}
	public synchronized boolean contains(int index, User c){
		return _List[index].contains(c);
	}

	public synchronized void clear(int index){
		_List[index].clear();
	}
	public synchronized void clear(){
		for(int i = 0; i < _List.length; i++){
			_List[i].clear();
		}
	}

	public short getMapId() {
		return mapId;
	}
}
