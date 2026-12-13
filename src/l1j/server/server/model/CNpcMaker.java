// 설정된 수와 위치에 맞춰 NPC를 생성하고 다시 배치한다.
package l1j.server.server.model;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.TileOccupancy.TileOccupancy;
import l1j.server.server.model.character.TileOccupancy.TileOccupancyNpc;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.spawn.group.CMobGroupInfo;
import l1j.server.server.model.npc.spawn.group.CMobGroupSpawn;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.CNPCClassConst;

public class CNpcMaker {

    private static final Logger _log = Logger.getLogger(CNpcMaker.class.getName());

    public static final int TIMER_NPC_MAKER_WAKE = 1;
    public static final int TIMER_NPC_MAKER_RESPAWN = 2;

    private final CNPCClassConst _template;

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

    private static final long SPAWN_RETRY_MS = 1_000L;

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

    private long[] _slotWords;
    private long[] _respawnAtMs;
    private int[] _respawnObjectId;
    private long[] _decayAtMs;

    private boolean _singleSlot;
    private long _singleSlotWord;
    private long _nextRespawnAtMs = Long.MAX_VALUE;
    private int _singleRespawnObjectId;
    private long _singleDecayAtMs;
    private long _nextSpawnEpoch;
    private volatile boolean _retired;

    private volatile int _activeSpawnCount;
    private volatile int _pendingRespawnCount;

    private volatile int _npcMakerTimerGeneration;

    public CNpcMaker(CNPCClassConst mobTemplate) throws SecurityException, ClassNotFoundException {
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
            final int indexedSize = size + Math.max(0, (_maximumCount - 1) >> 6);
            _respawnAtMs = new long[indexedSize];
            _respawnObjectId = new int[size];
            _decayAtMs = new long[indexedSize];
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
                    RegisterRespawn(spawnNumber, initialNow + SPAWN_RETRY_MS);
                    _pendingRespawnCount++;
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

    public synchronized void doSpawn(int spawnNumber, int objectId) {
        if (!_retired && !_singleSlot && _slotWords == null) doSpawnInternal(spawnNumber, objectId, false);
    }

    public final synchronized void retire() {
        _retired = true;
        ResetRespawn();
        _activeSpawnCount = 0;
        _pendingRespawnCount = 0;
        npcMakerClearQueued();
    }

    public final boolean isRetired() {
        return _retired;
    }

    public final boolean isNpcMakerTimerCurrent(int timerId, int generation) {
        return !_retired && (timerId == TIMER_NPC_MAKER_WAKE
                || (timerId == TIMER_NPC_MAKER_RESPAWN && generation == _npcMakerTimerGeneration));
    }

    private boolean doSpawnInternal(int spawnNumber, int objectId, boolean managed) {
        final CWorld world = CWorld.getInstance();
        final CMobGroupSpawn groupSpawner = CMobGroupSpawn.getInstance();
        CNPC mob = null;
        CMobGroupInfo group = null;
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
            final CMap map = CWorldMap.getInstance().getMap(mapId);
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

            if (mob instanceof CMonster) {
                ((CMonster) mob).initHide();
            }

            final long epoch = managed ? nextSpawnEpoch() : 0L;
            mob.assignSpawn(this, spawnNumber, epoch);

            if (_spawnHomePoint && _homeX != null && spawnNumber > 0 && spawnNumber < _homeX.length
                    && (_initSpawn || _homeX[spawnNumber] == 0)) {
                _homeX[spawnNumber] = mob.getX();
                _homeY[spawnNumber] = mob.getY();
            }

            if (getGroupId() != 0) group = groupSpawner.prepareGroup(mob, getGroupId());

            if (managed) setSlotWord(spawnNumber, slotWord(epoch, SLOT_ACTIVE));
            storedInWorld = world.storeAndEnterWorldIfAbsent(mob);
            if (!storedInWorld && objectId != 0) {
                mob.setId(IdFactory.getInstance().nextId());
                storedInWorld = world.storeAndEnterWorldIfAbsent(mob);
            }
            if (!storedInWorld) return false;

            if (npcId == 45573 && mob.getMapId() == 2) {
                for (User pc : world.getAllPlayers()) {
                    if (pc != null && pc.getMapId() == 2) {
                        pc.TeleportToLocation(32664, 32797, 2, pc.getHeading(), 169, true, false);
                    }
                }
            }
            if (npcId == 5095 && !mob.isDestroyed()) {
                SC_DoActionGFX.broadcast(mob, 4);
                mob.startTimedDelete(60 * 1000);
            }
            if (mob instanceof CMonster monster
                    && !_initSpawn && !monster.isDestroyed() && monster.getHiddenStatus() == 0) {
                monster.onNpcAI();
            }
            if (group != null) {
                groupSpawner.spawnPreparedGroup(mob, group, isRespawnScreen(), _initSpawn);
            }
            if (!mob.isDestroyed()) {
                mob.refreshLight();
                mob.startChat(CNPC.CHAT_TIMING_APPEARANCE);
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

    public final boolean npcMakerPublishDecay(int spawnNumber, long epoch, int objectId, long deathAtMs) {
        if (_retired || epoch <= 0L || epoch > MAX_SPAWN_EPOCH
                || !validSlot(spawnNumber)) return false;
        if (!claimDecay(spawnNumber, epoch)) return false;
        setRespawnObjectId(spawnNumber, objectId);
        if (_singleSlot) _singleDecayAtMs = deathAtMs;
        else _decayAtMs[spawnNumber] = deathAtMs;
        setSlotWord(spawnNumber, slotWord(epoch, SLOT_READY));
        if (!_singleSlot) {
            final int bit = spawnNumber - 1;
            SLOT_WORD_HANDLE.getAndBitwiseOr(_decayAtMs, maskIndex(bit >>> 6), 1L << (bit & 63));
        }
        return !_retired;
    }

    private boolean claimDecay(int spawnNumber, long epoch) {
        final long active = slotWord(epoch, SLOT_ACTIVE);
        final long claimed = slotWord(epoch, SLOT_CLAIMED);
        return _singleSlot
                ? SINGLE_SLOT_WORD_HANDLE.compareAndSet(this, active, claimed)
                : SLOT_WORD_HANDLE.compareAndSet(_slotWords, spawnNumber, active, claimed);
    }

    private int maskIndex(int block) {
        return block == 0 ? 0 : _slotWords.length - 1 + block;
    }

    private int maskCount() {
        return (_slotWords.length - 1 + 63) >>> 6;
    }

    public final synchronized void npcMakerDrainDecayEvents() {
        if (_retired) return;
        if (_singleSlot) {
            if (acquireSlotPhase(1) == SLOT_READY) commitDecay(1, _singleDecayAtMs);
        } else if (_slotWords != null) {
            for (int block = 0, blocks = maskCount(); block < blocks; block++) {
                final int index = maskIndex(block);
                long ready = (long) SLOT_WORD_HANDLE.getAndSet(_decayAtMs, index, 0L);
                while (ready != 0L) {
                    final int slot = (block << 6) + Long.numberOfTrailingZeros(ready) + 1;
                    if (acquireSlotPhase(slot) == SLOT_READY) commitDecay(slot, _decayAtMs[slot]);
                    ready &= ready - 1L;
                }
            }
        }
    }

    private void commitDecay(int spawnNumber, long deathAtMs) {
        RegisterRespawn(spawnNumber, deathAtMs + calcRespawnDelay());
        if (_activeSpawnCount > 0) _activeSpawnCount--;
        _pendingRespawnCount++;
    }

    private void RegisterRespawn(int slot, long deadline) {
        if (_singleSlot) {
            _nextRespawnAtMs = deadline;
        } else {
            final int bit = slot - 1;
            _respawnAtMs[slot] = deadline;
            _respawnAtMs[maskIndex(bit >>> 6)] |= 1L << (bit & 63);
            _nextRespawnAtMs = Math.min(_nextRespawnAtMs, deadline);
        }
        setSlotWord(slot, SLOT_WAIT_RESPAWN);
    }

    private void ResetRespawn() {
        _nextRespawnAtMs = Long.MAX_VALUE;
        if (_slotWords != null) {
            for (int block = 0, blocks = maskCount(); block < blocks; block++)
                _respawnAtMs[maskIndex(block)] = 0L;
        }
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

    public final synchronized long npcMakerNextDeadlineMs() {
        if (_retired || _nextRespawnAtMs == Long.MAX_VALUE) return -1L;
        if (_nextRespawnAtMs > 0L) return _nextRespawnAtMs;
        if (_singleSlot || _slotWords == null) return -1L;
        long next = Long.MAX_VALUE;
        for (int slot = 1; slot < _slotWords.length; slot++) {
            if (slotPhase(slot) == SLOT_WAIT_RESPAWN && _respawnAtMs[slot] > 0L)
                next = Math.min(next, _respawnAtMs[slot]);
        }
        return next == Long.MAX_VALUE ? -1L : next;
    }

    public final synchronized long npcMakerStep(final long nowMs) {
        if (_retired || (!_singleSlot && _slotWords == null)) return -1L;
        if (_nextRespawnAtMs > nowMs) return npcMakerNextDeadlineMs();

        long currentNow = nowMs;
        if (_singleSlot) {
            if (slotPhase(1) != SLOT_WAIT_RESPAWN) return -1L;
            _nextRespawnAtMs = Long.MAX_VALUE;
            currentNow = DoRespawn(1);
        } else {
            _nextRespawnAtMs = Long.MAX_VALUE;
            int budget = MAKER_STEP_BUDGET;
            for (int block = 0, blocks = maskCount(); block < blocks; block++) {
                final int index = maskIndex(block);
                long pending = _respawnAtMs[index];
                while (pending != 0L) {
                    final int bit = Long.numberOfTrailingZeros(pending);
                    final int slot = (block << 6) + bit + 1;
                    final long deadline = _respawnAtMs[slot];
                    if (budget > 0 && deadline <= currentNow) {
                        _respawnAtMs[index] &= ~(1L << bit);
                        currentNow = DoRespawn(slot);
                        budget--;
                    } else {
                        _nextRespawnAtMs = Math.min(_nextRespawnAtMs, deadline);
                    }
                    pending &= pending - 1L;
                }
            }
        }
        final long next = npcMakerNextDeadlineMs();
        if (next <= 0L) return -1L;
        return next <= currentNow ? currentNow + 1L : next;
    }

    private long DoRespawn(int slot) {
        final int objectId = _singleSlot ? _singleRespawnObjectId : _respawnObjectId[slot];
        setSlotWord(slot, SLOT_SPAWNING);
        boolean spawned;
        Throwable fatal = null;
        try {
            spawned = doSpawnInternal(slot, objectId, true);
        } catch (Throwable t) {
            fatal = t;
            spawned = slotPhase(slot) != SLOT_SPAWNING;
        }

        final long currentNow = nowMs();
        if (spawned) {
            if (!_singleSlot) _respawnAtMs[slot] = 0L;
            _activeSpawnCount++;
            if (_pendingRespawnCount > 0) _pendingRespawnCount--;
        } else {
            RegisterRespawn(slot, currentNow + SPAWN_RETRY_MS);
        }
        if (fatal instanceof Error error) throw error;
        if (fatal instanceof RuntimeException exception) throw exception;
        if (fatal != null) throw new RuntimeException(fatal);
        return currentNow;
    }

    public final synchronized long npcMakerRecover(final long nowMs) {
        if (_retired) return -1L;
        if (_singleSlot) {
            if (slotPhase(1) == SLOT_SPAWNING) RegisterRespawn(1, nowMs + SPAWN_RETRY_MS);
        } else if (_slotWords != null) {
            ResetRespawn();
            for (int slot = 1; slot < _slotWords.length; slot++) {
                switch (acquireSlotPhase(slot)) {
                    case SLOT_WAIT_RESPAWN -> RegisterRespawn(slot, _respawnAtMs[slot]);
                    case SLOT_SPAWNING -> RegisterRespawn(slot, nowMs + SPAWN_RETRY_MS);
                    case SLOT_READY -> commitDecay(slot, _decayAtMs[slot]);
                    default -> { }
                }
            }
        }
        return npcMakerNextDeadlineMs();
    }

    public final int npcMakerActiveCount() {
        return _activeSpawnCount;
    }

    public final int npcMakerPendingCount() {
        return _pendingRespawnCount;
    }

    public final synchronized void TimerExpired(final int timerId, final int generation) {
        if (_retired) return;
        if (timerId == TIMER_NPC_MAKER_WAKE) {
            npcMakerClearQueued();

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
            npcMakerDrainDecayEvents();

            nextDeadline = npcMakerStep(nowMs);

        } catch (Throwable t) {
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
