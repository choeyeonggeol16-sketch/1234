package l1j.server.server.model;

import l1j.server.server.model.npc.spawn.group.L1MobGroupInfo;
import l1j.server.server.model.npc.spawn.group.L1MobGroupSpawn;
import l1j.server.server.datatables.CObjectDB;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.TileOccupancy.TileOccupancy;
import l1j.server.server.model.character.TileOccupancy.TileOccupancyNpc;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Npc;

public class CNpcMaker {

    private static final Logger _log = Logger.getLogger(CNpcMaker.class.getName());

    /*
     * Local timer ids for the CIO-backed NpcMaker bridge.
     * These numeric ids are our implementation detail, not reference design ids.
     */
    public static final int TIMER_NPC_MAKER_WAKE = 1;
    public static final int TIMER_NPC_MAKER_RESPAWN = 2;

    private final L1Npc _template;

    private int _id;
    private String _location;
    private int _maximumCount;
    private int _npcid;
    private int _groupId;
    private int _locx;
    private int _locy;
    private int _randomx;
    private int _randomy;
    private int _locx1;
    private int _locy1;
    private int _locx2;
    private int _locy2;
    private int _heading;
    private int _minRespawnDelay;
    private int _maxRespawnDelay;

    private short _mapid;
    private boolean _respaenScreen;
    private int _movementDistance;
    private boolean _rest;
    private int _delayInterval;

    private int[] _homeX = null;
    private int[] _homeY = null;

    private String _name;

    private static final int SLOT_ACTIVE = 1;
    private static final int SLOT_WAIT_RESPAWN = 2;
    private static final int SLOT_SPAWNING = 3;
    private static final int SLOT_CLAIMED = 4;
    private static final int SLOT_READY = 5;
    private static final int SLOT_PHASE_BITS = 3;
    private static final long SLOT_PHASE_MASK = (1L << SLOT_PHASE_BITS) - 1;
    private static final long MAX_SPAWN_EPOCH = Long.MAX_VALUE >>> SLOT_PHASE_BITS;

    /** 생성 실패 시 busy-loop를 피하면서 population을 다시 채우는 재시도 간격. */
    private static final long SPAWN_RETRY_MS = 1_000L;

    /** Maker 하나가 owner를 독점하지 않도록 한 번에 처리할 due slot 상한. */
    private static final int MAKER_STEP_BUDGET = 32;

    private static final AtomicIntegerFieldUpdater<CNpcMaker> NPC_MAKER_QUEUED =
            AtomicIntegerFieldUpdater.newUpdater(CNpcMaker.class, "_npcMakerQueued");

    private static final VarHandle SLOT_WORD_HANDLE = MethodHandles.arrayElementVarHandle(long[].class);
    private static final VarHandle SINGLE_SLOT_WORD_HANDLE;
    static {
        try {
            SINGLE_SLOT_WORD_HANDLE = MethodHandles.lookup().findVarHandle(CNpcMaker.class, "_singleSlotWord", long.class);
        } catch (ReflectiveOperationException failure) {
            throw new ExceptionInInitializerError(failure);
        }
    }

    @SuppressWarnings("unused")
    private volatile int _npcMakerQueued;

    // The epoch and phase share the CAS word. The winning producer publishes
    // the full reuse ID and death timestamp before the READY release-store.
    private long[] _slotWords;
    private long[] _respawnAtMs;
    private int[] _respawnObjectId;
    private long[] _decayAtMs;

    /** Initialized before the first spawn is published. Slot 1 keeps its external number. */
    private boolean _singleSlot;
    private long _singleSlotWord;
    private long _singleRespawnAtMs;
    private int _singleRespawnObjectId;
    private long _singleDecayAtMs;
    private long _nextSpawnEpoch;
    private volatile boolean _retired;

    /** 통계/검증용. write는 owner-only, 외부 조회를 위해 volatile. */
    private volatile int _activeSpawnCount;
    private volatile int _pendingRespawnCount;

    /**
     * CIO shared wheel timer generation.
     *
     * NPC owner만 변경한다. 새로운 decay wake가 들어오면 generation을
     * 전진시켜 이미 wheel에 남아 있는 이전 respawn task를 stale 처리한다.
     */
    private int _npcMakerTimerGeneration;

    public CNpcMaker(L1Npc mobTemplate) throws SecurityException, ClassNotFoundException {
        _template = mobTemplate;
        _npcid = mobTemplate != null ? mobTemplate.get_npcId() : 0;
    }

    public String getName() {
        return _name;
    }

    public void setName(String name) {
        _name = name;
    }

    public short getMapId() {
        return _mapid;
    }

    public void setMapId(short _mapid) {
        this._mapid = _mapid;
    }

    public boolean isRespawnScreen() {
        return _respaenScreen;
    }

    public void setRespawnScreen(boolean flag) {
        _respaenScreen = flag;
    }

    public int getMovementDistance() {
        return _movementDistance;
    }

    public void setMovementDistance(int i) {
        _movementDistance = i;
    }

    public int getAmount() {
        return _maximumCount;
    }

    public int getGroupId() {
        return _groupId;
    }

    public int getId() {
        return _id;
    }

    public String getLocation() {
        return _location;
    }

    public int getLocX() {
        return _locx;
    }

    public int getLocY() {
        return _locy;
    }

    public int getNpcId() {
        return _npcid;
    }

    public int getHeading() {
        return _heading;
    }

    public int getRandomx() {
        return _randomx;
    }

    public int getRandomy() {
        return _randomy;
    }

    public int getLocX1() {
        return _locx1;
    }

    public int getLocY1() {
        return _locy1;
    }

    public int getLocX2() {
        return _locx2;
    }

    public int getLocY2() {
        return _locy2;
    }

    public int getMinRespawnDelay() {
        return _minRespawnDelay;
    }

    public int getMaxRespawnDelay() {
        return _maxRespawnDelay;
    }

    public void setAmount(int amount) {
        _maximumCount = amount;
    }

    public void setId(int id) {
        _id = id;
    }

    public void setGroupId(int i) {
        _groupId = i;
    }

    public void setLocation(String location) {
        _location = location;
    }

    public void setLocX(int locx) {
        _locx = locx;
    }

    public void setLocY(int locy) {
        _locy = locy;
    }

    public void setNpcid(int npcid) {
        _npcid = npcid;
    }

    public void setHeading(int heading) {
        _heading = heading;
    }

    public void setRandomx(int randomx) {
        _randomx = randomx;
    }

    public void setRandomy(int randomy) {
        _randomy = randomy;
    }

    public void setLocX1(int locx1) {
        _locx1 = locx1;
    }

    public void setLocY1(int locy1) {
        _locy1 = locy1;
    }

    public void setLocX2(int locx2) {
        _locx2 = locx2;
    }

    public void setLocY2(int locy2) {
        _locy2 = locy2;
    }

    public void setMinRespawnDelay(int i) {
        _minRespawnDelay = i;
    }

    public void setMaxRespawnDelay(int i) {
        _maxRespawnDelay = i;
    }

    private long calcRespawnDelay() {
        long respawnDelay = (long) _minRespawnDelay * 1000L;
        if (_delayInterval > 0) {
            respawnDelay += (long) GameRandom.nextInt(_delayInterval) * 1000L;
        }
        return respawnDelay;
    }

    public final void executeSpawnTask(int spawnNumber, long epoch, int objectId) {
        if (npcMakerPublishDecay(spawnNumber, epoch, objectId, nowMs())) {
            CIOThreadCallback.getInstance().wakeNpcMaker(this);
        }
    }

    private boolean _initSpawn;
    private boolean _spawnHomePoint;

    public synchronized void init() {
        if (_retired || _singleSlot || _slotWords != null) return;
        _delayInterval = _maxRespawnDelay - _minRespawnDelay;

        final int size = _maximumCount + 1;
        _singleSlot = _maximumCount == 1;
        if (!_singleSlot) {
            _slotWords = new long[size];
            _respawnAtMs = new long[size];
            _respawnObjectId = new int[size];
            _decayAtMs = new long[size];
        }

        _initSpawn = true;
        if (Config.SPAWN_HOME_POINT && Config.SPAWN_HOME_POINT_COUNT <= getAmount()
                && Config.SPAWN_HOME_POINT_DELAY >= getMinRespawnDelay() && isAreaSpawn()) {
            _spawnHomePoint = true;
            _homeX = new int[size];
            _homeY = new int[size];
        }

        final long initialNow = nowMs();
        boolean hasRetry = false;
        try {
            for (int spawnNumber = 1; spawnNumber <= _maximumCount; spawnNumber++) {
                setSlotWord(spawnNumber, SLOT_SPAWNING);
                boolean spawned;
                try {
                    spawned = doSpawnInternal(spawnNumber, 0, true);
                } catch (VirtualMachineError | ThreadDeath fatal) {
                    throw fatal;
                } catch (Error failure) {
                    spawned = slotPhase(spawnNumber) != SLOT_SPAWNING;
                    _log.log(Level.WARNING, "Initial NPC spawn failed: maker=" + _id, failure);
                }
                if (spawned) {
                    _activeSpawnCount++;
                } else {
                    setRespawnAtMs(spawnNumber, initialNow + SPAWN_RETRY_MS);
                    _pendingRespawnCount++;
                    setSlotWord(spawnNumber, SLOT_WAIT_RESPAWN);
                    hasRetry = true;
                }
            }
        } finally {
            _initSpawn = false;
            if (hasRetry) CIOThreadCallback.getInstance().activateNpcMaker(this);
        }
    }

    protected void doSpawn(int spawnNumber) {
        doSpawn(spawnNumber, 0);
    }

    /** Compatibility for one-off placement. Managed slots are advanced by their owner timer. */
    public synchronized void doSpawn(int spawnNumber, int objectId) {
        if (!_retired && !_singleSlot && _slotWords == null) doSpawnInternal(spawnNumber, objectId, false);
    }

    public final synchronized void retire() {
        _retired = true;
        _activeSpawnCount = 0;
        _pendingRespawnCount = 0;
        npcMakerClearQueued();
    }

    public final boolean isRetired() {
        return _retired;
    }

    /**
     * 실제 NPC 생성 primitive.
     *
     * true  : 최소한 world object 등록까지 성공하여 slot을 ACTIVE로 볼 수 있음
     * false : world 등록 전에 실패. NpcMaker가 동일 slot을 재시도해야 함
     */
    private boolean doSpawnInternal(int spawnNumber, int objectId, boolean managed) {
        final CWorld world = CWorld.getInstance();
        final L1MobGroupSpawn groupSpawner = L1MobGroupSpawn.getInstance();
        L1NpcInstance mob = null;
        L1MobGroupInfo group = null;
        boolean storedInWorld = false;

        try {
            final boolean createsMonster = CObjectDB.CreatesMonster(_template);
            mob = createsMonster ? null : CObjectDB.CreateNPC(_template);
            if (!createsMonster && mob == null) {
                return false;
            }

            final int npcId = _template.get_npcId();
            short mapId = getMapId();
            if (npcId == 45488 && mapId == 9) {
                mapId += GameRandom.nextInt(2);
            } else if (npcId == 45601 && mapId == 11) {
                mapId += GameRandom.nextInt(3);
            }
            final L1Map map = L1WorldMap.getInstance().getMap(mapId);
            final short spawnMapId = (short) map.getId();

            final boolean areaSpawn = isAreaSpawn();
            final boolean randomSpawn = isRandomSpawn();
            int newlocx = getLocX();
            int newlocy = getLocY();
            int tryCount = 0;
            while (tryCount <= 50) {
                if (areaSpawn) {
                    if (!_initSpawn && _spawnHomePoint && _homeX != null
                            && spawnNumber < _homeX.length && _homeX[spawnNumber] != 0) {
                        final int hx = _homeX[spawnNumber];
                        final int hy = _homeY[spawnNumber];
                        newlocx = hx - Config.SPAWN_HOME_POINT_RANGE
                                + GameRandom.nextInt(Config.SPAWN_HOME_POINT_RANGE * 2 + 1);
                        newlocy = hy - Config.SPAWN_HOME_POINT_RANGE
                                + GameRandom.nextInt(Config.SPAWN_HOME_POINT_RANGE * 2 + 1);
                    } else {
                        final int rangeX = getLocX2() - getLocX1();
                        final int rangeY = getLocY2() - getLocY1();
                        newlocx = GameRandom.nextInt(rangeX > 0 ? rangeX : 1) + getLocX1();
                        newlocy = GameRandom.nextInt(rangeY > 0 ? rangeY : 1) + getLocY1();
                    }

                    if (tryCount > 49) {
                        newlocx = getLocX();
                        newlocy = getLocY();
                    }
                } else if (randomSpawn) {
                    final int rx = getRandomx();
                    final int ry = getRandomy();
                    newlocx = getLocX() + (rx > 0 ? GameRandom.nextInt(rx * 2 + 1) - rx : 0);
                    newlocy = getLocY() + (ry > 0 ? GameRandom.nextInt(ry * 2 + 1) - ry : 0);
                }

                if (TileOccupancyNpc.getInstance().getOccupier(spawnMapId, newlocx, newlocy) != 0
                        || TileOccupancy.getInstance().getOccupier(spawnMapId, newlocx, newlocy) != 0
                        || (createsMonster && (!map.isInMap(newlocx, newlocy) || !map.isPassable(newlocx, newlocy)))) {
                    tryCount++;
                    continue;
                }
                break;
            }

            if (createsMonster) {
                // Failed slots can retry without constructing a throwaway monster.
                if (tryCount > 50) return false;
                mob = CObjectDB.CreateNPC(_template);
                if (mob == null) return false;
            }

            mob.setHeading((_heading >= 0 && _heading <= 7) ? _heading : 0);
            mob.setMap(map);
            mob.setMovementDistance(getMovementDistance());
            mob.setRest(isRest());
            mob.setX(newlocx);
            mob.setHomeX(newlocx);
            mob.setY(newlocy);
            mob.setHomeY(newlocy);
            mob.setId(objectId == 0 ? IdFactory.getInstance().nextId() : objectId);

            if (mob instanceof L1MonsterInstance) {
                ((L1MonsterInstance) mob).initHide();
            }

            final long epoch = managed ? nextSpawnEpoch() : 0L;
            mob.assignSpawn(this, spawnNumber, epoch);

            if (_spawnHomePoint && _homeX != null && spawnNumber > 0 && spawnNumber < _homeX.length
                    && (_initSpawn || _homeX[spawnNumber] == 0)) {
                _homeX[spawnNumber] = mob.getX();
                _homeY[spawnNumber] = mob.getY();
            }

            if (getGroupId() != 0) group = groupSpawner.prepareGroup(mob, getGroupId());

            // Arm this cohort before exposing it. A newborn may be deleted
            // before this owner returns from world publication or group creation.
            if (managed) setSlotWord(spawnNumber, slotWord(epoch, SLOT_ACTIVE));
            storedInWorld = world.storeAndEnterWorldIfAbsent(mob);
            if (!storedInWorld && objectId != 0) {
                mob.setId(IdFactory.getInstance().nextId());
                storedInWorld = world.storeAndEnterWorldIfAbsent(mob);
            }
            if (!storedInWorld) return false;

            if (npcId == 45573 && mob.getMapId() == 2) {
                for (L1PcInstance pc : world.getAllPlayers()) {
                    if (pc != null && pc.getMapId() == 2) {
                        pc.TeleportToLocation(32664, 32797, 2, pc.getHeading(), 169, true, false);
                    }
                }
            }
            if (npcId == 5095 && !mob.isDestroyed()) {
                SC_DoActionGFX.broadcast(mob, 4);
                mob.startTimedDelete(60 * 1000);
            }
            if (mob instanceof L1MonsterInstance monster
                    && !_initSpawn && !monster.isDestroyed() && monster.getHiddenStatus() == 0) {
                monster.onNpcAI();
            }
            if (group != null) {
                groupSpawner.spawnPreparedGroup(mob, group, isRespawnScreen(), _initSpawn);
            }
            if (!mob.isDestroyed()) {
                mob.refreshLight();
                mob.startChat(L1NpcInstance.CHAT_TIMING_APPEARANCE);
            }
            return true;

        } catch (Throwable failure) {
            if (!storedInWorld && mob != null) {
                storedInWorld = world.findObject(mob.getId()) == mob;
                if (!storedInWorld && managed) {
                    final int phase = slotPhase(spawnNumber);
                    storedInWorld = phase == SLOT_CLAIMED || phase == SLOT_READY;
                }
            }
            if (!storedInWorld && managed) setSlotWord(spawnNumber, SLOT_SPAWNING);
            if (failure instanceof Error error) throw error;
            _log.log(Level.WARNING, "NPC spawn failed: maker=" + _id + ", npc=" + _npcid, failure);
            return storedInWorld;
        } finally {
            if (group != null && storedInWorld) group.finishSpawn();
        }
    }

    private long nextSpawnEpoch() {
        if (_nextSpawnEpoch == MAX_SPAWN_EPOCH) {
            throw new IllegalStateException("NPC spawn epoch exhausted: " + _id);
        }
        return ++_nextSpawnEpoch;
    }

    public void setRest(boolean flag) {
        _rest = flag;
    }

    public boolean isRest() {
        return _rest;
    }

    private boolean isAreaSpawn() {
        return getLocX1() != 0 && getLocY1() != 0 && getLocX2() != 0 && getLocY2() != 0;
    }

    private boolean isRandomSpawn() {
        return getRandomx() != 0 || getRandomy() != 0;
    }
  
    public long calcRespawnDelayPublic() {
        return calcRespawnDelay();
    }

    // ---------------------------------------------------------------------
    // CIO-backed NpcMaker bridge.
    //
    // external thread:
    //   npcMakerPublishDecay() + CIOThreadCallback.wakeNpcMaker()
    //
    // owner CIOThread only:
    //   TimerExpired()
    //   npcMakerDrainDecayEvents()
    //   npcMakerStep()
    //   npcMakerRecover()
    // ---------------------------------------------------------------------

    /** The callback identifies the NPC or group cohort, even for a reused ID. */
    public final boolean npcMakerPublishDecay(int spawnNumber, long epoch, int objectId, long deathAtMs) {
        if (_retired || epoch <= 0L || epoch > MAX_SPAWN_EPOCH
                || !validSlot(spawnNumber)) return false;
        if (!claimDecay(spawnNumber, epoch)) return false;
        setRespawnObjectId(spawnNumber, objectId);
        if (_singleSlot) _singleDecayAtMs = deathAtMs;
        else _decayAtMs[spawnNumber] = deathAtMs;
        setSlotWord(spawnNumber, slotWord(epoch, SLOT_READY));
        return !_retired;
    }

    private boolean claimDecay(int spawnNumber, long epoch) {
        final long active = slotWord(epoch, SLOT_ACTIVE);
        final long claimed = slotWord(epoch, SLOT_CLAIMED);
        return _singleSlot
                ? SINGLE_SLOT_WORD_HANDLE.compareAndSet(this, active, claimed)
                : SLOT_WORD_HANDLE.compareAndSet(_slotWords, spawnNumber, active, claimed);
    }

    public final synchronized void npcMakerDrainDecayEvents() {
        if (_retired) return;
        if (_singleSlot) {
            if (acquireSlotPhase(1) == SLOT_READY) commitDecay(1, _singleDecayAtMs);
        } else if (_slotWords != null) {
            final int limit = Math.min(_maximumCount, _slotWords.length - 1);
            for (int i = 1; i <= limit; i++) {
                if (acquireSlotPhase(i) == SLOT_READY) commitDecay(i, _decayAtMs[i]);
            }
        }
    }

    private void commitDecay(int spawnNumber, long deathAtMs) {
        setRespawnAtMs(spawnNumber, deathAtMs + calcRespawnDelay());
        if (_activeSpawnCount > 0) _activeSpawnCount--;
        _pendingRespawnCount++;
        setSlotWord(spawnNumber, SLOT_WAIT_RESPAWN);
    }

    private static long slotWord(long epoch, int phase) {
        return (epoch << SLOT_PHASE_BITS) | phase;
    }

    private boolean validSlot(int spawnNumber) {
        return _singleSlot ? spawnNumber == 1
                : _slotWords != null && spawnNumber > 0 && spawnNumber < _slotWords.length;
    }

    private int slotPhase(int spawnNumber) {
        final long value = _singleSlot ? _singleSlotWord : _slotWords[spawnNumber];
        return (int) (value & SLOT_PHASE_MASK);
    }

    private int acquireSlotPhase(int spawnNumber) {
        final long value = _singleSlot ? (long) SINGLE_SLOT_WORD_HANDLE.getAcquire(this)
                : (long) SLOT_WORD_HANDLE.getAcquire(_slotWords, spawnNumber);
        return (int) (value & SLOT_PHASE_MASK);
    }

    private void setSlotWord(int spawnNumber, long value) {
        if (_singleSlot) SINGLE_SLOT_WORD_HANDLE.setRelease(this, value);
        else SLOT_WORD_HANDLE.setRelease(_slotWords, spawnNumber, value);
    }

    private void setRespawnAtMs(int spawnNumber, long deadline) {
        if (_singleSlot) _singleRespawnAtMs = deadline;
        else _respawnAtMs[spawnNumber] = deadline;
    }

    private void setRespawnObjectId(int spawnNumber, int objectId) {
        if (_singleSlot) _singleRespawnObjectId = objectId;
        else _respawnObjectId[spawnNumber] = objectId;
    }

    public final boolean npcMakerTryQueue() {
        if (_retired || !NPC_MAKER_QUEUED.compareAndSet(this, 0, 1)) return false;
        if (!_retired) return true;
        npcMakerClearQueued();
        return false;
    }

    public final void npcMakerClearQueued() {
        _npcMakerQueued = 0;
    }

    /** 현재 Maker가 가진 가장 빠른 WAIT_RESPAWN deadline. owner thread 전용. */
    public final synchronized long npcMakerNextDeadlineMs() {
        if (_retired) return -1L;
        if (_singleSlot) {
            final long deadline = _singleRespawnAtMs;
            return slotPhase(1) == SLOT_WAIT_RESPAWN && deadline > 0L && deadline < Long.MAX_VALUE
                    ? deadline : -1L;
        }
        if (_slotWords == null) {
            return -1L;
        }

        long next = Long.MAX_VALUE;

        for (int i = 1; i <= _maximumCount; i++) {
            if (slotPhase(i) != SLOT_WAIT_RESPAWN) {
                continue;
            }

            final long deadline = _respawnAtMs[i];
            if (deadline > 0L && deadline < next) {
                next = deadline;
            }
        }

        return next == Long.MAX_VALUE ? -1L : next;
    }

    /**
     * 해당 Maker의 CIOThread owner에서만 호출한다.
     *
     * WAIT_RESPAWN -> SPAWNING -> ACTIVE
     *                            -> WAIT_RESPAWN(retry)
     */
    public final synchronized long npcMakerStep(final long nowMs) {
        if (_retired) return -1L;
        if (!_singleSlot && _slotWords == null) return -1L;
        long currentNow = nowMs;
        int processed = 0;
        int scanFrom = 1;

        while (processed < MAKER_STEP_BUDGET) {
            final int spawnNumber = findDueSlot(scanFrom, currentNow);
            if (spawnNumber == 0) {
                break;
            }
            scanFrom = spawnNumber + 1;
            final int objectId = _singleSlot ? _singleRespawnObjectId : _respawnObjectId[spawnNumber];
            setSlotWord(spawnNumber, SLOT_SPAWNING);

            boolean spawned = false;
            Throwable fatal = null;

            try {
                spawned = doSpawnInternal(spawnNumber, objectId, true);
            } catch (Throwable t) {
                fatal = t;
                spawned = slotPhase(spawnNumber) != SLOT_SPAWNING;
            }

            currentNow = System.nanoTime() / 1_000_000L;

            if (spawned) {
                setRespawnAtMs(spawnNumber, 0L);
                _activeSpawnCount++;
                if (_pendingRespawnCount > 0) _pendingRespawnCount--;
            } else {
                setRespawnAtMs(spawnNumber, currentNow + SPAWN_RETRY_MS);
                setSlotWord(spawnNumber, SLOT_WAIT_RESPAWN);
            }

            if (fatal != null) {
                if (fatal instanceof Error) {
                    throw (Error) fatal;
                }
                if (fatal instanceof RuntimeException) {
                    throw (RuntimeException) fatal;
                }
                throw new RuntimeException(fatal);
            }

            processed++;
        }

        /*
         * due slot이 더 있어도 한 Maker가 owner를 독점하지 않는다.
         * CIO shared wheel의 다음 tick으로 넘겨 다른 owner work에 실행권을 돌려준다.
         */
        final long next = npcMakerNextDeadlineMs();

        if (next <= 0L) {
            return -1L;
        }

        return next <= currentNow ? currentNow + 1L : next;
    }

    private int findDueSlot(int first, long nowMs) {
        if (_singleSlot) {
            return first == 1 && slotPhase(1) == SLOT_WAIT_RESPAWN && _singleRespawnAtMs <= nowMs ? 1 : 0;
        }
        for (int i = first; i <= _maximumCount; i++) {
            if (slotPhase(i) == SLOT_WAIT_RESPAWN && _respawnAtMs[i] <= nowMs) return i;
        }
        return 0;
    }

    /** owner 예외 후 SPAWNING으로 남은 slot을 WAIT_RESPAWN으로 복구한다. */
    public final synchronized long npcMakerRecover(final long nowMs) {
        if (_retired) return -1L;
        if (_singleSlot) {
            recoverSlot(1, nowMs);
        } else if (_slotWords != null) {
            for (int i = 1; i <= _maximumCount; i++) recoverSlot(i, nowMs);
        }
        return npcMakerNextDeadlineMs();
    }

    private void recoverSlot(int slot, long nowMs) {
        if (slotPhase(slot) == SLOT_SPAWNING) {
            setRespawnAtMs(slot, nowMs + SPAWN_RETRY_MS);
            setSlotWord(slot, SLOT_WAIT_RESPAWN);
        }
    }

    public final int npcMakerActiveCount() {
        return _activeSpawnCount;
    }

    public final int npcMakerPendingCount() {
        return _pendingRespawnCount;
    }

    /**
     * CIO raw timer callback.
     *
     * WAKE:
     *   외부 producer가 publish한 decay mailbox를 owner state로 commit하고
     *   기존 respawn timer generation을 무효화한 뒤 가장 빠른 deadline을 다시 건다.
     *
     * RESPAWN:
     *   generation이 현재 값과 일치할 때만 due slot을 처리한다.
     */
    public final synchronized void TimerExpired(final int timerId, final int generation) {
        if (_retired) return;
        if (timerId == TIMER_NPC_MAKER_WAKE) {
            /*
             * 먼저 queued flag를 내린다.
             * 이후 새 decay가 들어오면 owner 처리 중에도 다음 wake를 다시 publish할 수 있다.
             */
            npcMakerClearQueued();

            /*
             * 기존 CIO wheel respawn node는 물리적으로 찾지 않는다.
             * generation만 전진시켜 나중에 발화하면 O(1) stale 처리한다.
             */
            nextNpcMakerTimerGeneration();

        } else if (timerId == TIMER_NPC_MAKER_RESPAWN) {
            if (generation != _npcMakerTimerGeneration) {
                return;
            }

        } else {
            return;
        }

        final long nowMs = nowMs();
        long nextDeadline;

        try {
            /*
             * timer 만료 직전에 새 decay가 publish됐어도 한 owner에서 함께 commit한다.
             */
            npcMakerDrainDecayEvents();

            /*
             * due slot은 최대 MAKER_STEP_BUDGET까지만 처리한다.
             * 더 남아 있으면 npcMakerStep()이 near-future deadline을 반환하여
             * CIO에 제어권을 돌려준 뒤 다시 실행된다.
             */
            nextDeadline = npcMakerStep(nowMs);

        } catch (Throwable t) {
            /*
             * SPAWNING으로 남은 slot을 WAIT_RESPAWN으로 되돌리고 재시도한다.
             */
            nextDeadline = npcMakerRecover(nowMs());

            _log.log(
                    Level.WARNING,
                    "[CIO NpcMaker] respawn exception spawnId="
                            + getId()
                            + " npcId="
                            + getNpcId(),
                    t);
        }

        if (nextDeadline > 0L) {
            AddTimer(nextDeadline);
        }
    }

    private void AddTimer(final long deadlineMs) {
        if (deadlineMs <= 0L) {
            return;
        }

        final long delayMs =
                Math.max(
                        1L,
                        deadlineMs - nowMs());

        final int generation =
                nextNpcMakerTimerGeneration();

        CIOThreadCallback.getInstance().scheduleNpcMakerTimer(
                this,
                TIMER_NPC_MAKER_RESPAWN,
                generation,
                delayMs);
    }

    private int nextNpcMakerTimerGeneration() {
        int next = _npcMakerTimerGeneration + 1;

        if (next == 0) {
            next = 1;
        }

        _npcMakerTimerGeneration = next;
        return next;
    }

    private static long nowMs() {
        return System.nanoTime() / 1_000_000L;
    }

}
