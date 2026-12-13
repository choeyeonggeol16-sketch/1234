package l1j.server.server.model.world.instance.raid;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.concurrent.RejectedExecutionException;
import l1j.server.server.Account;
import l1j.server.server.model.network.thread.CServerTimer;

import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.raid.CRaidDoor;
import l1j.server.server.model.Instance.CRaidPortal;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.network.core.sc.packet.SC_DisplayEffect;
import l1j.server.server.model.network.core.sc.packet.SC_OnlyEffect;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.world.instance.CInstantZoneEvents;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.cleanup.MapCleaner;
import l1j.server.server.model.world.instance.CInstantZoneWork;
import l1j.server.server.model.world.instance.raid.boss.skill.RaidBossCombo;
import l1j.server.server.model.world.instance.raid.boss.skill.RaidBossSkill;
import l1j.server.server.model.world.instance.raid.compensator.CompensatorElement;
import l1j.server.server.model.world.instance.raid.compensator.ExpCompensator;
import l1j.server.server.model.world.instance.raid.compensator.GiveItemCompensator;
import l1j.server.server.model.world.instance.raid.compensator.ItemCompensator;
import l1j.server.server.model.world.instance.raid.loader.RaidBossSkillLoader;
import l1j.server.server.model.world.instance.raid.loader.RaidCompensatorLoader;
import l1j.server.server.model.world.instance.raid.loader.RaidLoadManager;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.model.world.instance.raid.loader.RaidSpawnLoader;
import l1j.server.server.model.world.instance.raid.loader.RaidUserTimeStore;
import l1j.server.server.model.world.instance.raid.spawn.RaidNpcSpawn;

public abstract class RaidObject implements Runnable, CInstantZone.UserAdmission {
	protected static final int s_quakeDisplay = SC_DisplayEffect.QUAKE_DISPLAY;
	
	// RS is Raid State.
	protected static final int RS_CLOSE = 1;	// 닫힌 상태.
	protected static final int RS_OPEN 	= 2;	// 오픈 상태.
	protected static final int RS_READY = 4;	// 준비 상태.
	protected static final int RS_START = 8;	// 진행 상태.
	
	
	protected volatile int								_state;			// 현재 오브젝트의 상태
	protected final Object							_lock;			// 각각 오브젝트 인스턴스를 동기화하기 위한.
	protected int								_baseMapId;		// base map id.
	protected volatile CMap 							_copyMap;		// copy map.
	protected volatile ArrayList<User> 			_users;			// 현재 입장 유저 리스트.
    // Keep the opener through portal creation and admission only.
    protected volatile User _owner;
    private WeakReference<User> openedOwner;
    private String openingName;
	protected CRaidPortal				_portal;		// 포탈 인스턴스.
	protected CRaidDoor				_door;			// 도어 인스턴스.
	protected CNPC						_boss;			// 보스 몬스터.
	protected RaidType						_type;			// 레이드 타입.
	protected ArrayList<CompensatorElement>		_compensators;	// 보상 리스트
	protected ArrayList<RaidBossSkill>		_skills;		// 스킬 리스트
	protected ArrayList<RaidBossCombo>		_combos;		// 콤보 리스트
	private static final Logger LOG = Logger.getLogger(RaidObject.class.getName());
    // Only _users appears in combat, door, reward and announcement snapshots.
    // Both lists change under _lock. User identity follows the specific session.
    private final ArrayList<User> enteringUsers = new ArrayList<>();
    private final Set<Thread> eventThreads = new HashSet<>();
    private final Set<CServerTimer> productTimers = new HashSet<>();
    private CServerTimer expiry;
    private volatile CInstantZone<RaidObject> zone;
    private boolean closing;
    private volatile boolean opened;
    private static final int RS_RESET = 16;
    private int active;
    protected ArrayList<CNPC> _npcList;
    protected RaidNpcSpawn _bossSpawn;
    public RaidObject(User owner, RaidType type){
		_state			= RS_CLOSE;
		_lock			= new Object();
		_baseMapId 		= type.getInputMapId();
		_copyMap		= null;
		_users           = new ArrayList<>();
		_owner 			= owner;
		_portal			= null;
		_door			= null;
		_type			= type;
		ArrayList<CompensatorElement> clist = RaidCompensatorLoader.getInstance().get(_type.getId());
		if(clist != null)
			setCompensators(clist);
		
		ArrayList<RaidBossSkill> sklist = RaidBossSkillLoader.getInstance().get(_type.getId());
		if(sklist != null)
			setSkills(sklist);
		
		ArrayList<RaidBossCombo> cblist = RaidBossSkillLoader.getInstance().getCombo(_type.getId());
		if(cblist != null)
			setCombos(cblist);
	}
	
	/**
	 ********************************************** 필드 접근자를 정의한다. **********************************************
	 *  **/
	/** raid type instance. **/
	public RaidType getRaidType(){
		return _type;
	}
	
	/** base map info. **/
	public int getBaseMapId(){
		return _baseMapId;
	}
	
	/** copy map info. **/
    final void attach(CInstantZone<RaidObject> instantZone) {
        zone = instantZone;
        _copyMap = instantZone.map();
        instantZone.setExit(_type.getOutX(), _type.getOutY(), _type.getOutMapId());
        instantZone.onClose(this::disposeWorld);
    }

    final boolean open(BooleanSupplier accept) {
        final CInstantZone<RaidObject> room = zone;
        if (room == null) return false;
        final boolean[] accepted = {false};
        room.enter(() -> {
            synchronized (_lock) {
                if (closing) return;
                try {
                    init();
                    if (accept.getAsBoolean()) {
                        final User opener = _owner;
                        if (opener != null) {
                            openingName = opener.getName();
                            openedOwner = new WeakReference<>(opener);
                            _owner = null;
                        }
                        opened = true;
                        _state = RS_OPEN;
                        accepted[0] = true;
                    }
                } finally {
                    if (!opened) closeRaid();
                }
            }
        });
        return accepted[0];
    }

	public CMap getCopyMap(){
		return _copyMap;
	}
	public int getCopyMapId(){
        CMap map = _copyMap;
        return map == null ? -1 : map.getId();
	}
	
	/**
	 ********************************************** 기본 공용 메서드를 정의한다. **********************************************
	 **/
	/** 사이즈 오버를 통지한다. **/
    private User opener() {
        User owner = _owner;
        if (owner != null) return owner;
        WeakReference<User> ref = openedOwner;
        return ref == null ? null : ref.get();
    }

    public void notifySizeOver() {
        User owner = opener();
        if (owner != null) RaidMessage.RAID_OPEN_FAIL_SIZEOVER.sendMessage(owner);
    }
	
	/** raid object dispose... **/
    protected void dispose() {
        openedOwner = null;
        openingName = null;
        _owner = null;
        _users = new ArrayList<>();
        _boss = null;
        _bossSpawn = null;
        _compensators = null;
        _skills = null;
        _combos = null;
        _npcList = null;
        if (_portal != null) {
            _portal.setRaidObject(null);
            deleteNpc(_portal);
            _portal = null;
        }
        _door = null;
        _copyMap = null;
        zone = null;
    }

    private static void deleteNpc(CNPC npc) {
        try {
            npc.deleteMe();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Removing dragon raid NPC " + npc.getId(), failure);
        }
    }

    public void addUser(User pc) {
        final CInstantZone<RaidObject> room = zone;
        if (room != null && opened) room.EnterZone(pc);
    }

    @Override
    public final boolean RequestEnterZone(User pc) {
        if (pc.hasSkillEffect(CSkillId.DRAGONRAID_BUFF)) {
            SC_ServerMessage.send(pc, 1626);
            return false;
        }
        final RaidMessage rejection;
        synchronized (_lock) {
            if (closing || !opened || (_state != RS_READY && _state != RS_OPEN)) {
                rejection = RaidMessage.RAID_INPUT_FAIL_BEGIN;
            } else if (_users.contains(pc) || enteringUsers.contains(pc)) {
                return false;
            } else if (_users.size() + enteringUsers.size() >= _type.getMaxUser()) {
                rejection = RaidMessage.RAID_INPUT_FAIL_OVERUSER;
            } else {
                enteringUsers.add(pc);
                rejection = null;
            }
        }
        if (rejection != null) {
            rejection.sendMessage(pc);
            return false;
        }
        // The zone pins the terrain and holds the PC monitor, never the raid
        // lock, while invoking the normal effect and delayed teleport path.
        boolean started = false;
        try {
            _type.inputRaid(pc, getCopyMapId());
            started = pc.IsTeleportingTo(getCopyMapId());
            return started;
        } finally {
            if (!started) OnEnterZone(pc, false);
        }
    }

    @Override
    public final boolean OnEnterZone(User pc, boolean arrived) {
        synchronized (_lock) {
            if (!enteringUsers.remove(pc) || !arrived || closing || _state == RS_RESET
                    || pc.getMap() != _copyMap || pc.isLogoutStarted()) return false;
            // Readers can still hold the old snapshot. Copy once at its final size.
            final var current = _users;
            final int count = current.size();
            var members = new ArrayList<User>(count + 1);
            for (int i = 0; i < count; i++) members.add(current.get(i));
            members.add(pc);
            _users = members;
            return true;
        }
    }

    public void delUser(User pc) {
        LeaveZoneWithoutTeleport(pc);
    }

    @Override
    public void LeaveZoneWithoutTeleport(User pc) {
        synchronized (_lock) {
            final var current = _users;
            final int at = current.indexOf(pc);
            if (at < 0) return;
            final int count = current.size();
            var members = new ArrayList<User>(count - 1);
            for (int i = 0; i < count; i++) if (i != at) members.add(current.get(i));
            _users = members;
        }
    }

    public void doorMove(User pc) {
        final CInstantZone<RaidObject> room = zone;
        if (room == null) return;
        room.enter(() -> {
            final boolean rejected;
            final boolean launch;
            synchronized (_lock) {
                rejected = closing || !opened || (_state != RS_READY && _state != RS_OPEN);
                if (!rejected && (!_users.contains(pc) || pc.getMap() != room.map())) return;
                launch = !rejected && _state == RS_OPEN;
                if (launch) _state = RS_READY;
            }
            if (rejected) {
                RaidMessage.RAID_INPUT_FAIL_BEGIN.sendMessage(pc);
                return;
            }
            try {
                _type.move(pc, room.mapId());
                if (launch) CInstantZoneEvents.start(() -> runActivity(() -> {
                    try {
                        run();
                    } finally {
                        if (_state != RS_RESET) closeRaid();
                    }
                }, null, true));
            } catch (RuntimeException failure) {
                synchronized (_lock) { if (launch && _state == RS_READY) _state = RS_OPEN; }
                throw failure;
            }
        });
    }

    void startEffect(CNPC caster, Runnable effect) {
        CInstantZoneEvents.start(() -> runActivity(effect, caster, true));
    }

    protected void scheduleProduct(Runnable action, long delay) {
        synchronized (_lock) {
            if (closing || _state != RS_START) return;
            final CNPC boss = _boss;
            final CServerTimer[] handle = new CServerTimer[1];
            handle[0] = CInstantZoneWork.schedule(() -> {
                synchronized (_lock) { productTimers.remove(handle[0]); }
                runActivity(action, boss, false);
            }, delay);
            if (handle[0] == null) throw new RejectedExecutionException("Raid product deadline unavailable");
            productTimers.add(handle[0]);
        }
    }

    private void runActivity(Runnable action, CNPC expectedBoss, boolean interruptible) {
        final CInstantZone<RaidObject> room = zone;
        if (room == null) return;
        room.enter(() -> {
            Thread current = Thread.currentThread();
            synchronized (_lock) {
                if (closing || (expectedBoss != null && (_state != RS_START || _boss != expectedBoss))) return;
                active++;
                if (interruptible) eventThreads.add(current);
            }
            try {
                action.run();
            } finally {
                final boolean reset;
                synchronized (_lock) {
                    eventThreads.remove(current);
                    reset = --active == 0 && !closing && _state == RS_RESET;
                }
                if (reset) {
                    try {
                        resetRaid();
                        synchronized (_lock) { if (!closing) _state = RS_OPEN; }
                    } catch (RuntimeException | Error failure) {
                        closeRaid();
                        throw failure;
                    }
                }
            }
        });
    }

    /** The same room event owns preparation and the subsequent combat loop. */
    @Override
    public void run() {
        if (_state != RS_READY || CInstantZoneEvents.isStopping()) return;
        readyRaid();
        if (_state != RS_START || CInstantZoneEvents.isStopping()) return;
        try {
            Thread.sleep(RaidLoadManager.MRS_MESSAGE_DELAY);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
            return;
        }
        if (_state == RS_START && !CInstantZoneEvents.isStopping()) runRaid();
    }

    protected final void enterCombatPhase() {
        synchronized (_lock) {
            if (_state == RS_READY && !CInstantZoneEvents.isStopping()) _state = RS_START;
        }
    }

	/**
	 ********************************************** 레이드 메서드 및 추상메서드. **********************************************
	 *  **/
	/** initialize raid object. **/
	protected void init(){
        ArrayList<RaidNpcSpawn> spawns = RaidSpawnLoader.getInstance().get(_type.getId());
        if (spawns != null) setSpawn(spawns);
        expiry = CInstantZoneWork.schedule(this::closeRaid, _type.getRaidTime());
        if (expiry == null) throw new RejectedExecutionException("Raid close deadline unavailable");
    }

	protected void setCombos(ArrayList<RaidBossCombo> list){
		_combos = list;
	}
	
	protected void setSkills(ArrayList<RaidBossSkill> list){
		_skills = list;
	}
	
	protected void setCompensators(ArrayList<CompensatorElement> list){
		_compensators = list;
	}
	
	/** 스폰을 실시한다. **/
	protected void setSpawn(ArrayList<RaidNpcSpawn> spawnList){
		// spSize is spawn size.
		// stype is spawn type.
		int spSize 				= spawnList.size();	
		int stype				= 0;
		RaidNpcSpawn 	spawn 	= null;
		_npcList				= new ArrayList<CNPC>(spSize);
		for(int i=0; i<spSize; i++){
			spawn 	= spawnList.get(i);
			stype	= spawn.getSpawnType();
			
			if((stype & RaidNpcSpawn.ST_NORMAL) > 0)
				setNormalSpawn(spawn);
			else if((stype & RaidNpcSpawn.ST_RECT) > 0)
				setRectSpawn(spawn);
			else if((stype & RaidNpcSpawn.ST_CIRCLE) > 0)
				setCircleSpawn(spawn);
			else if((stype & RaidNpcSpawn.ST_BOSS) > 0)
				setBossSpawn(spawn);
			else if((stype & RaidNpcSpawn.ST_PORTAL) > 0)
				setPortalSpawn(spawn);
			else if((stype & RaidNpcSpawn.ST_DOOR) > 0)
				setDoorSpawn(spawn);
		}
	}
	
	// 스폰 지정
	protected void setNormalSpawn(RaidNpcSpawn spawn) {
		_npcList.add(spawn.spawn(getCopyMapId()));
	}

	protected void setRectSpawn(RaidNpcSpawn spawn) {
		var npcs = spawn.spawnRectangle(getCopyMapId());
		if (npcs != null) _npcList.addAll(npcs);
	}

	protected void setCircleSpawn(RaidNpcSpawn spawn) {
		var npcs = spawn.spawnCircle(getCopyMapId());
		if (npcs != null) _npcList.addAll(npcs);
	}

	protected void setBossSpawn(RaidNpcSpawn spawn) {
		_bossSpawn = spawn;
	}

	protected void setPortalSpawn(RaidNpcSpawn spawn){			// portal spawn은 공용으로 자주 사용될 것이므로 abstract가 아니다.
		_portal = (CRaidPortal)spawn.spawn(_owner.getMapId(), _owner.getX(), _owner.getY());
		_portal.setRaidObject(this);
	}
	protected void setDoorSpawn(RaidNpcSpawn spawn){				// door 역시 portal과 같은맥락.
		_door	= (CRaidDoor)spawn.spawn(getCopyMapId());
		_door.setRaidObject(this);
		_npcList.add(_door);
	}
	
	// 레이드 진행
	protected abstract void readyRaid();							// 레이드를 준비 상태로 만든다.

    protected final void prepareBossPhase(int[] startMessages, String lastMessage) {
        try {
            final int copyMapId = getCopyMapId();
            boolean reachedBossArea = false;
            while (!reachedBossArea && _state == RS_READY && !CInstantZoneEvents.isStopping()) {
                Thread.sleep(500);
                for (User player : _users) {
                    if (player == null) continue;
                    if (player.getMap() != _copyMap || player.isLogoutStarted()) continue;
                    if (_bossSpawn.isInArea(player)) {
                        reachedBossArea = true;
                        break;
                    }
                }
            }

            if (_state != RS_READY || CInstantZoneEvents.isStopping()) return;
            for (int index = 0; index <= startMessages.length; index++) {
                Thread.sleep(RaidLoadManager.MRS_MESSAGE_DELAY);
                try (var shared = new CAsyncSendConstBuffer(
                        index < startMessages.length ? SC_ServerMessage.nativeWriter(startMessages[index])
                                : SC_SystemMessage.nativeWriter(lastMessage),
                        Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                    for (User player : _users) {
                        if (player != null && player.getMapId() == copyMapId)
                            CSharedBroadcast.sendRecipient(shared, player);
                    }
                }
            }
            if (_state != RS_READY || CInstantZoneEvents.isStopping()) return;
            if (_bossSpawn != null) _boss = _bossSpawn.spawnBoss(getCopyMapId());
            enterCombatPhase();
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            failure.printStackTrace();
        }
    }

    protected void runRaid() {
        try {
            final double hpPerPercent = _boss.getMaxHp() / 100D;
            final int skillCount = _skills == null ? 0 : _skills.size();
            final int comboCount = _combos == null ? 0 : _combos.size();
            int ticks = 0;
            while (_state == RS_START && !CInstantZoneEvents.isStopping()) {
                Thread.sleep(RaidLoadManager.MRS_THREAD_CLOCK);
                if (_state != RS_START || CInstantZoneEvents.isStopping()) return;
                if (!isInRaid()) {
                    requestReset();
                    return;
                }
                if (_boss == null) continue;
                if (_boss.isDead()) {
                    successRaid();
                    waitClose();
                    closeRaid();
                    return;
                }
                if (comboCount != 0 && (++ticks % RaidLoadManager.MRS_CB_COUNT) == 0) {
                    final RaidBossCombo combo = _combos.get(GameRandom.nextInt(comboCount));
                    if ((int) (hpPerPercent * combo.getPhase()) > _boss.getCurrentHp()) {
                        combo.action(_boss, _users);
                        continue;
                    }
                }
                if (skillCount != 0 && GameRandom.nextInt(100) <= RaidLoadManager.MRS_BS_USE_RATE) {
                    _skills.get(GameRandom.nextInt(skillCount)).action(_boss, _users);
                }
            }
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
        } catch (Exception failure) {
            failure.printStackTrace();
        }
    }
    protected final void closeRaid() {
        final CInstantZone<RaidObject> room;
        synchronized (_lock) {
            if (closing) return;
            stopScripts();
            room = zone;
        }
        if (room != null) room.close(this::disposeWorld);
    }

    private void stopScripts() {
        closing = true;
        enteringUsers.clear();
        _state = RS_CLOSE;
        if (expiry != null) expiry.cancel();
        expiry = null;
        for (CServerTimer timer : productTimers) timer.cancel();
        productTimers.clear();
        for (Thread thread : eventThreads) {
            if (thread != Thread.currentThread()) thread.interrupt();
        }
    }

    private void disposeWorld() {
        synchronized (_lock) { if (!closing) stopScripts(); }
        final var room = zone;
        try {
            for (CWorldObject object : CWorld.getInstance().snapshotZoneOccupants(room.map())) {
                if (object instanceof User pc) {
                    try { _type.outRaid(pc); }
                    catch (RuntimeException failure) {
                        LOG.log(Level.WARNING, "Evacuating dragon raid member " + pc.getId(), failure);
                    }
                } else if (object instanceof CNPC npc
                        && !(npc instanceof CSummon)
                        && !CInstantZoneManager.isPlayerCompanion(npc)) {
                    if (npc == _door) _door.setRaidObject(null);
                    deleteNpc(npc);
                }
            }
            MapCleaner.removeGroundItems(room.map());
        } finally {
            dispose();
        }
    }

	private void compensatePc(CompensatorElement element){
		var members = _users;
		int usize = members.size();
		int mid		= getCopyMapId();
		User pc;
		for(int i=0; i<usize; i++){
			pc = members.get(i);
			if(pc != null && !pc.isDead() && pc.getMapId() == mid)
				element.compensate(pc);
		}
	}
	
	protected void successRaid(){
		if(_compensators != null && _boss != null){
			int size 				= _compensators.size();
			int mid					= getCopyMapId();
			int x					= _boss.getX();
			int y					= _boss.getY();
			CompensatorElement element = null;
			for(int i=0; i<size; i++){
				element = _compensators.get(i);
				if(element instanceof ExpCompensator || element instanceof GiveItemCompensator)
					compensatePc(element);
				else if(element instanceof ItemCompensator)
					element.compensate(new int[]{mid, x, y});
			}
			_compensators = null;
			
			var members = _users;
			size = members.size();
			
			User pc 		= null;
			try(var raidShared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                    SC_PacketBox.nativeDragonRaidBuffWriter(
                       (int)(RaidLoadManager.MRS_RAID_DELAY/1000)),
                    Integer.MIN_VALUE,Integer.MAX_VALUE)){
            for(int i=0; i<size; i++){
				pc = members.get(i);
				if(pc == null || pc.getMapId() != mid)
					continue;
				
				final Account account = pc.getAccount();
				SC_OnlyEffect.send(pc, pc.getId(), 7783);
                SC_OnlyEffect.broadcast(pc, pc.getId(), 7783);
				pc.setSkillEffect(CSkillId.DRAGONRAID_BUFF, (int)RaidLoadManager.MRS_RAID_DELAY);
				long raidBuffUntil = System.currentTimeMillis() + RaidLoadManager.MRS_RAID_DELAY;
				l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(raidShared,pc);
				RaidUserTimeStore.update(account, raidBuffUntil);
			}
        }
			
			ArrayList<User> pcs = new ArrayList<User>();
			pcs.addAll(CWorld.getInstance().getAllPlayers());
			RaidMessage.RAID_CLEAR_SUCCESS_MESSAGE.sendMessage(pcs);
			pcs.clear();

		}
	}
	
	public void failRaid(){
		closeRaid();
	}
	
	/**
	 ********************************************** 로깅용 메서드. **********************************************
	 *  **/
	@Override
	public String toString(){
        User owner = opener();
        String name = owner == null ? openingName : owner.getName();
        return "Dragon raid " + _type.getName() + ", map " + getCopyMapId() + ", state " + _state
                + ", owner " + (name == null ? "-" : name) + ", members " + _users.size();
    }

    protected boolean isInRaid() {
        // A portal click admitted just before combat may still be awaiting
        // the teleport ACK when the last confirmed player leaves.
        synchronized (_lock) {
            if (!enteringUsers.isEmpty()) return true;
            for (User pc : _users) if (pc.getMap() == _copyMap) return true;
            return false;
        }
    }

    protected final void requestReset() {
        synchronized (_lock) {
            if (closing) return;
            _state = RS_RESET;
            for (CServerTimer timer : productTimers) timer.cancel();
            productTimers.clear();
            for (Thread thread : eventThreads) {
                if (thread != Thread.currentThread()) thread.interrupt();
            }
        }
    }

    protected void resetRaid() {
        for (CWorldObject object : CWorld.getInstance().snapshotZoneOccupants(_copyMap)) {
            if (object instanceof CNPC npc
                    && !(npc instanceof CSummon)
                    && !CInstantZoneManager.isPlayerCompanion(npc)
                    && npc != _portal && (_npcList == null || !_npcList.contains(npc))) {
                deleteNpc(npc);
            }
        }
        synchronized (_lock) {
            _boss = null;
            enteringUsers.clear();
            _users = new ArrayList<>();
        }
    }

	private static final long _divTime = 10 * 1000; 
	protected void waitClose(){
		if(_users == null || _users.size() <= 0)
			return;
		
		long allTime 			= RaidLoadManager.MRS_BOSSSPAWN_DELAY;
		int	size				= 0;
		int mid					= getCopyMapId();
		String pck = null;
		User pc			= null;
		while(allTime > 10){
			try{
				pck = String.format("%d초 후 마을로 이동합니다.", allTime / 1000);
				if(_users == null)
					return;
				
				var members = _users;
				size = members.size();
				try(var shared=new l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer(
                    SC_PacketBox.nativeGreenWriter(pck),Integer.MIN_VALUE,Integer.MAX_VALUE)){
for(int i=0; i<size; i++){
					pc = members.get(i);
					
					if(pc == null || pc.getMapId() != mid)
						continue;
					
					// [TEST] s_quakeDisplay 임시 주석 처리 - 종료 카운트다운 중 지진파 이펙트 차단
					//SC_DisplayEffect.send(pc, s_quakeDisplay);
					l1j.server.server.model.network.core.broadcast.CSharedBroadcast.sendRecipient(shared,pc);
				}
                }
			//	pck.clear();
				allTime -= _divTime;
				Thread.sleep(_divTime);
			}catch(InterruptedException stopping){
                Thread.currentThread().interrupt();
                return;
			}
		}
	}
	
	public Collection<User> getUsersView(){
        return Collections.unmodifiableList(_users);
	}
	public void notifyRaidPickupItem(User pc, CItem item, int count){
		try{
			String msg = String.format("[%s]님이 %s(을)를 %d개를 획득했습니다.", pc.getName(), item.getLogName(), count);
			SC_SystemMessage.broadcastRecipients(getUsersView(),msg);
		//	msg.clear();
		}catch(NullPointerException excp){
		}catch(Exception e){
			e.printStackTrace();
		}
	}
}
