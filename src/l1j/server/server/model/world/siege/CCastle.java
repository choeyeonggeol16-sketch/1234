package l1j.server.server.model.world.siege;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Calendar;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.storage.CacheD;
import l1j.server.server.model.world.instance.CInstantZoneWork;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.model.world.door.CDoorDB;
import l1j.server.server.model.Instance.CCrown;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.Instance.CFieldObject;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CLocation;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWarSpawn;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.network.core.sc.packet.SC_CastleMaster;
import l1j.server.server.model.network.core.sc.packet.SC_IconMessage;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.sc.packet.SC_WarStartMessage;
import l1j.server.server.model.world.siege.WarFactory.WAR_TYPE;
import l1j.server.server.packets.Protocol.MainServer.Proto.Proto;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_SIEGE_INJURY_TIME_NOIT;
import l1j.server.server.shared.SimpleRgb;

public final class CCastle extends War {
    private static final Logger _log = Logger.getLogger(CCastle.class.getName());
    private static final int GUARDIAN_TOWER_REVEAL_RANGE = 3;

    private final int _castleId;
    private final String _castleName;
    private volatile CastleSiegeSchedule schedule;
    private volatile int _taxRate;
    private volatile int _publicMoney;
    private volatile int _security;
    private volatile CastleSiegeState _state;
    private CServerTimer evacuationRetry;
    private volatile Capture capture;
    // Guarded by _warLock. At most one ordered save or world step can be
    // in flight. A rejected submission is retried by the existing real clock.
    private enum WorldStep { OPEN, RESUME, CLOSE }
    private record Change(CastleSiegeState before, CastleSiegeSchedule previous,
                          CastleSiegeState after, CastleSiegeSchedule next,
                          boolean resetTax, WorldStep effect) {}
    private Change pending;
    private WorldStep worldStep;
    private BitSet installedFlags;
    private boolean busy;
    private boolean warned;
    private boolean endRequested;

    record Capture(CPledge oldDefense, CPledge winner, CCrown crown,
                   CastleSiegeSchedule round, CastleSiegeSchedule defenseTime, int taxRate) {}

    CCastle(CPledge defense, int id, CastleSiegeTable.Entry entry) {
        super(WAR_TYPE.CASTLE, id);
        _castleId = entry.castleId();
        _castleName = entry.name();
        _taxRate = entry.taxRate();
        _publicMoney = entry.publicMoney();
        schedule = entry.schedule();
        _state = entry.phase();
        if (_state == CastleSiegeState.RUN) worldStep = WorldStep.RESUME;
        publish(defense);
    }

    public int getCastleId() {
        return _castleId;
    }

    public String getCastleName() {
        return _castleName;
    }

    public Calendar getNextStartCalendar() {
        return schedule.copyStart();
    }

    public int getTaxRate() {
        return _taxRate;
    }

    public void setTaxRate(int i) {
        _warLock.lock();
        try {
            if (!disposed && capture == null && _state != CastleSiegeState.CLOSING) _taxRate = i;
        } finally {
            _warLock.unlock();
        }
    }

    public int getPublicMoney() {
        return _publicMoney;
    }

    public void setPublicMoney(int i) {
        _publicMoney = i;
    }

    public int getCastleSecurity() {
        return _security;
    }

    public void setCastleSecurity(int i) {
        _security = i;
    }

    public boolean IsUnderSiege() {
        if (disposed || _state != CastleSiegeState.RUN) return false;
        CastleSiegeSchedule current = schedule;
        long now = System.currentTimeMillis();
        return now >= current.startMillis && now < current.endMillis;
    }

    boolean hasGuardianTowerNear(User pc) {
        if (pc.isGmInvis() || pc.isGhost() || pc.isDead() || pc.isLogoutStarted()) return false;
        for (CWorldObject object : CWorld.getInstance().getClusterGrid().queryNearby(pc, GUARDIAN_TOWER_REVEAL_RANGE)) {
            if (!(object instanceof CControlTower tower) || tower.isDestroyed() || tower.isDead()
                    || tower.getCurrentHp() <= 0 || tower.getMap() != pc.getMap()) continue;
            if (tower.isSubTower()) {
                if (_castleId == CCastleLocation.ADEN_CASTLE_ID
                        && CCastleLocation.checkInWarArea(_castleId, tower)) return true;
            } else if (CCastleLocation.getCastleId(tower.getX(), tower.getY(), tower.getMapId()) == _castleId) {
                return true;
            }
        }
        return false;
    }

    public boolean isReady() {
        if (disposed || _state != CastleSiegeState.READY) return false;
        CastleSiegeSchedule current = schedule;
        long now = System.currentTimeMillis();
        return now >= current.readyMillis && now < current.startMillis;
    }

    public int getRemainingSeconds() {
        if (disposed) return 0;
        long seconds = (schedule.endMillis - System.currentTimeMillis()) / 1000L;
        return (int) Math.clamp(seconds, 0L, Integer.MAX_VALUE);
    }

    public boolean SetSiegeDate(Calendar cal) {
        _warLock.lock();
        try {
            if (!canReplaceSchedule() || CCastleSiegeManager.getInstance().transitionPaused()) return false;
            change(CastleSiegeState.IDLE, new CastleSiegeSchedule(cal), false, null);
            return true;
        } finally {
            _warLock.unlock();
        }
    }

    private boolean canReplaceSchedule() {
        return !disposed && capture == null && pending == null && worldStep == null
                && _state != CastleSiegeState.RUN && _state != CastleSiegeState.CLOSING;
    }

    boolean readyForManualAssignment() {
        _warLock.lock();
        try {
            return canReplaceSchedule();
        } finally {
            _warLock.unlock();
        }
    }

    void replaceIdleDefense(CPledge clan) {
        _warLock.lock();
        try {
            if (IsUnderSiege() || disposed) throw new IllegalStateException("Active castle assignment");
            if (_defense != null) _defense.clearCurrentWar(this);
            setDefenseClan(clan);
        } finally {
            _warLock.unlock();
        }
    }

    boolean capturePending() { return capture != null; }

    Capture reserveCapture(CPledge winner, CCrown crown) {
        _warLock.lock();
        try {
            final CWorld world = CWorld.getInstance();
            if (capture != null || worldStep != null || !IsUnderSiege() || winner == null || winner.getCurrentWar() != this
                    || _offenses.get(winner.getClanId()) != winner || winner.getCastleId() != 0
                    || world.getClan(winner.getClanId()) != winner
                    || world.findObject(crown.getId()) != crown
                    || (_defense != null && (world.getClan(_defense.getClanId()) != _defense
                        || _defense.getCastleId() != _castleId))) return null;
            return capture = new Capture(_defense, winner, crown, schedule,
                    schedule.withDefenseTime(CGameTime.getRealTimeCalendar(), Config.수성시간), _taxRate);
        } finally {
            _warLock.unlock();
        }
    }

    synchronized void confirmCapture(Capture expected) {
        _warLock.lock();
        try {
            final CWorld world = CWorld.getInstance();
            // Admission checked the deadline. A commit may complete after it.
            if (capture != expected || disposed || _state != CastleSiegeState.RUN || schedule != expected.round()
                    || _defense != expected.oldDefense() || expected.winner().getCastleId() != 0
                    || world.getClan(expected.winner().getClanId()) != expected.winner()
                    || world.findObject(expected.crown().getId()) != expected.crown()
                    || (_defense != null && (world.getClan(_defense.getClanId()) != _defense
                        || _defense.getCastleId() != _castleId))) {
                throw new IllegalStateException("Castle capture world preimage changed");
            }
            if (_defense != null) _defense.setCastleId(0);
            expected.winner().setCastleId(_castleId);
            schedule = expected.defenseTime();
            super.updateDefense(expected.winner());
        } finally {
            _warLock.unlock();
        }
        expected.crown().deleteMe();
        applyCaptureEffects(expected.winner());
        finishCapture(expected);
    }

    void finishCapture(Capture expected) {
        _warLock.lock();
        try {
            if (capture != expected) return;
            capture = null;
            if (endRequested) requestEndSiege();
        } finally {
            _warLock.unlock();
        }
    }

    private void applyCaptureEffects(CPledge nextDefense) {
        cancelEvacuationRetry();
        try {
            final CLocation loc = createGetBackLocation();
            // Keep random landing assignment and notifications in the existing fan-out order.
            final Set<User> areaPlayers = Collections.newSetFromMap(new IdentityHashMap<>());
            forEachAreaPlayer(areaPlayers::add);
            try (var shared = new CAsyncSendConstBuffer(
                         SC_ServerMessage.nativeWriter(643), Integer.MIN_VALUE, Integer.MAX_VALUE);
                 var ownerShared = new CAsyncSendConstBuffer(
                         SC_CastleMaster.nativeWriter(_castleId, nextDefense.getLeaderId()),
                         Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                for (User pc : CWorld.getInstance().getAllPlayers()) {
                    if (pc == null) continue;
                    CPledge clan = pc.getClan();
                    if (clan == null || clan.getCastleId() != _castleId) {
                        if (areaPlayers.contains(pc)) evacuateAfterCapture(pc, loc, false);
                        offLordBuff(pc);
                    } else {
                        CSharedBroadcast.sendRecipientBestEffort(shared, pc);
                    }
                    CCastleSiegeManager.updateSiegeZone(pc);
                    CSharedBroadcast.sendRecipientBestEffort(ownerShared, pc);
                }
            }
            evacuationRetry = CInstantZoneWork.scheduleRequired(() -> retryEvacuation(nextDefense, loc), 1000L);
        } catch (Exception failure) {
            _log.log(Level.WARNING, "Siege capture notices or evacuation failed", failure);
        }
        try {
            deleteTower();
            spawnTower();
            spawnDoor();
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Siege structures could not be restored after capture", failure);
        }
        try {
            CInstantZoneWork.execute(() -> {
                if (!IsUnderSiege() || _defense != nextDefense) return;
                byte[] injury = createInjury(nextDefense, SC_SIEGE_INJURY_TIME_NOIT.SiegeKind.DEFENCE);
                if (injury != null) CSharedBroadcast.sendWrittenClanBestEffort(nextDefense, out -> out.put(injury));
            });
        } catch (RejectedExecutionException rejected) {
            _log.log(Level.WARNING, "Siege capture notice rejected", rejected);
        }
    }

    private synchronized void retryEvacuation(CPledge expectedDefense, CLocation loc) {
        if (!IsUnderSiege() || _defense != expectedDefense) return;
        evacuationRetry = null;
        forEachAreaPlayer(pc -> evacuateAfterCapture(pc, loc, true));
    }

    private void evacuateAfterCapture(User pc, CLocation loc, boolean retry) {
        final int session = pc.getSessionStamp();
        final CMap terrain = pc.getMap();
        final CWorld world = CWorld.getInstance();
        synchronized (pc) {
            if (pc.getSessionStamp() != session || pc.getMap() != terrain || !pc.isPublishedIn(terrain)
                    || world.findObject(pc.getId()) != pc || pc.isLogoutStarted() || pc.isGm()
                    || !CCastleLocation.checkInWarArea(_castleId, pc)) return;
            CPledge clan = pc.getClan();
            if (clan != null && clan.getCastleId() == _castleId) return;
            final CLocation destination = loc.randomLocation(15, true);
            if (retry) {
                pc.TeleportToLocation(destination.getX(), destination.getY(), destination.getMapId(),
                        pc.getHeading(), 169, true, true);
            } else {
                teleport(pc, destination.getX(), destination.getY(), destination.getMapId());
            }
        }
    }

    private void cancelEvacuationRetry() {
        CServerTimer retry = evacuationRetry;
        evacuationRetry = null;
        if (retry != null) retry.cancel();
    }

    @Override
    public synchronized void dispose() {
        super.dispose();
        cancelEvacuationRetry();
    }

    void onClockTick(long nowMillis, CCastleSiegeManager manager) {
        if (!_warLock.tryLock()) return;
        try {
            if (disposed || busy || capture != null || (manager != null && manager.transitionPaused())) return;
            if (pending != null) {
                submitSave();
            } else if (_state == CastleSiegeState.RUN && (endRequested || nowMillis >= schedule.endMillis)) {
                closeRound(nowMillis);
            } else if (worldStep != null) {
                if (worldStep == WorldStep.CLOSE || nowMillis >= schedule.startMillis) submitWorldStep();
            } else if (_state != CastleSiegeState.RUN) {
                if (nowMillis >= schedule.endMillis) {
                    // Old installations use long-expired war_time values for
                    // disabled castles. Only advance schedules we have tracked.
                    if (schedule.tracked)
                        change(CastleSiegeState.IDLE, schedule.nextOccurrence(nowMillis), false, null);
                } else if (nowMillis >= schedule.startMillis) {
                    change(CastleSiegeState.RUN, schedule.tracked(), false, WorldStep.OPEN);
                } else if (nowMillis >= schedule.readyMillis && _state != CastleSiegeState.READY) {
                    change(CastleSiegeState.READY, schedule.tracked(), false, null);
                } else if (!schedule.tracked) {
                    change(CastleSiegeState.IDLE, schedule.tracked(), false, null);
                }
            }
        } finally {
            _warLock.unlock();
        }
    }

    public void requestEndSiege() {
        _warLock.lock();
        try {
            if (disposed || _state != CastleSiegeState.RUN) return;
            endRequested = true;
            if (capture == null && !busy) closeRound(System.currentTimeMillis());
        } finally {
            _warLock.unlock();
        }
    }

    private void closeRound(long nowMillis) {
        // Expired during downtime (or before opening ran): there is no live
        // battlefield to clean up, and no ending notification to replay.
        WorldStep cleanup = worldStep == null || installedFlags != null ? WorldStep.CLOSE : null;
        CastleSiegeSchedule next = schedule.nextOccurrence(nowMillis);
        installedFlags = null;
        worldStep = null;
        endRequested = false;
        change(CastleSiegeState.IDLE, next, true, cleanup);
    }

    private void change(CastleSiegeState after, CastleSiegeSchedule next, boolean resetTax, WorldStep effect) {
        pending = new Change(_state, schedule, after, next, resetTax, effect);
        if (resetTax) _state = CastleSiegeState.CLOSING;
        submitSave();
    }

    private void submitSave() {
        Change expected = pending;
        busy = true;
        try {
            CacheD.getInstance().submitDbJobOrdered(CCastleSiegeManager.TREASURY_ORDER_KEY,
                    () -> saveRound(expected));
        } catch (RuntimeException rejected) {
            retryTransition(rejected);
        }
    }

    private void saveRound(Change expected) {
        final boolean changed;
        try (var con = DatabaseFactory.getInstance().getConnection()) {
            changed = CastleSiegeTable.transition(con, _castleId, expected.before(), expected.previous(),
                    expected.after(), expected.next(), expected.resetTax());
        } catch (SQLException | RuntimeException failure) {
            _warLock.lock();
            try {
                if (!disposed && pending == expected) retryTransition(failure);
            } finally {
                _warLock.unlock();
            }
            return;
        }
        _warLock.lock();
        try {
            if (disposed || pending != expected) return;
            schedule = expected.next();
            if (expected.resetTax()) _taxRate = Config.Tax_Rate;
            worldStep = expected.effect();
            if (!changed && worldStep == WorldStep.OPEN) worldStep = WorldStep.RESUME;
            if (worldStep != WorldStep.CLOSE) _state = expected.after();
            pending = null;
            busy = warned = false;
            if (worldStep == WorldStep.CLOSE || (worldStep != null && IsUnderSiege())) submitWorldStep();
        } finally {
            _warLock.unlock();
        }
    }

    private void submitWorldStep() {
        WorldStep step = worldStep;
        busy = true;
        try {
            CInstantZoneWork.execute(() -> runWorldStep(step));
        } catch (RejectedExecutionException rejected) {
            retryTransition(rejected);
        }
    }

    private void retryTransition(Exception failure) {
        busy = false;
        if (!warned) {
            warned = true;
            if (failure == null) _log.warning("Siege flag setup will retry for castle " + _castleId);
            else _log.log(Level.WARNING, "Siege transition will retry for castle " + _castleId, failure);
        }
    }

    private synchronized void runWorldStep(WorldStep step) {
        if (disposed) return;
        if (step != WorldStep.CLOSE && !IsUnderSiege()) {
            // If dispatch crossed the deadline, keep the unstarted step so
            // the next tick advances without evacuating an unopened field.
            _warLock.lock();
            try {
                busy = false;
            } finally {
                _warLock.unlock();
            }
            return;
        }
        RuntimeException setupFailure = null;
        try {
            switch (step) {
                case OPEN -> StartSiege();
                case RESUME -> {
                    // Only transient map structures are missing after restart.
                    // Do not repeat security evacuation, opening messages or buffs.
                    spawns();
                }
                case CLOSE -> EndSiege();
            }
        } catch (RuntimeException failure) {
            if (step == WorldStep.RESUME) setupFailure = failure;
            else _log.log(Level.WARNING, "Siege world transition failed for castle " + _castleId, failure);
        } finally {
            _warLock.lock();
            try {
                if (installedFlags != null) {
                    // Retry only incomplete structure setup. Even a failed OPEN
                    // has already sent its notices and must never run twice.
                    worldStep = WorldStep.RESUME;
                    retryTransition(setupFailure);
                } else {
                    worldStep = null;
                    busy = warned = false;
                }
            } finally {
                _warLock.unlock();
            }
        }
    }

    private void teleport(User pc, int x, int y, int mid) {
        boolean effect = CCreatureSkillMod.CanAct(pc) && !pc.hasSkillEffect(CSkillId.DESPERADO)
                && !pc.hasSkillEffect(CSkillId.SHOCK_STUN);
        pc.TeleportToLocation(x, y, mid, pc.getHeading(), 169, effect, false);
    }

    public CCastle proclaim(CPledge clan) {
        if (!registerAttacker(clan)) return null;
        byte[] stream = createInjury(clan, SC_SIEGE_INJURY_TIME_NOIT.SiegeKind.ATTACK);
        clan.onlinePlayers().forEach(member -> {
            if (stream != null && CCastleLocation.checkInWarArea(_castleId, member)) Proto.sendRaw(member, stream);
            onLordBuff(member);
        });
        return this;
    }

    public CCastle proclaim(User pc) {
        if (!IsUnderSiege())
            return null;

        CPledge clan = pc.getRedKnightClanId() > 0
                ? ClanTable.getInstance().getRedKnight(_castleId) : pc.getClan();
        if (!registerAttacker(clan)) {
            if (War.isOffenseClan(clan)) pc.sendPackets("전쟁: 이미 전쟁 중");
            return null;
        }

        byte[] stream = createInjury(clan, SC_SIEGE_INJURY_TIME_NOIT.SiegeKind.ATTACK);
        clan.onlinePlayers().forEach(member -> {
            if (CCastleLocation.checkInWarArea(_castleId, member)) {
                if (stream != null) Proto.sendRaw(member, stream);
                onLordBuff(member);
                final CLocation loc = createGetBackLocation();
                CLocation nloc = loc.randomLocation(15, true);
                teleport(member, nloc.getX(), nloc.getY(), nloc.getMapId());
            }
        });
        return this;
    }

    private boolean registerAttacker(CPledge clan) {
        if (clan == null) return false;
        War previous = clan.getCurrentWar();
        if (previous != null && previous.getOffenseClan(clan.getClanId()) != null) return false;
        _warLock.lock();
        try {
            return IsUnderSiege() && register(clan, previous);
        } finally {
            _warLock.unlock();
        }
    }

    /** 수성/공성측별 injury 패킷 — clan null 가드는 기존 유지 */
    public byte[] createInjury(CPledge clan, SC_SIEGE_INJURY_TIME_NOIT.SiegeKind kind) {
        if (clan == null) {
            _log.warning("[CCastle] createInjury — clan is null. (castle: "
                    + getCastleId() + ", kind: " + kind + ")");
            return null;
        }
        final String clanName = clan.getClanName();
        if (clanName == null) {
            _log.warning("[CCastle] createInjury — clanName is null. clanId: "
                    + clan.getClanId());
            return null;
        }
        return SC_SIEGE_INJURY_TIME_NOIT.encodeFields(kind, getRemainingSeconds(), clanName);
    }

    /** off 상태용 — kind=ATTACK, 0초, 혈맹명 없음*/
    public static byte[] createInjury() {
        return SC_SIEGE_INJURY_TIME_NOIT.encodeFields(SC_SIEGE_INJURY_TIME_NOIT.SiegeKind.ATTACK, 0, null);
    }

    public void onLordBuff(User pc) {
        pc.setSkillEffect(CSkillId.주군의버프, 3600000);
        SC_PacketBox.send(pc, SC_PacketBox.NONE_TIME_ICON, 1, 490);
    }

    public void offLordBuff(User pc) {
        CPledge clan = pc.getClan();
        if (clan != null && clan.getCurrentWar() instanceof CCastle otherSiege
                && otherSiege != this && otherSiege.IsUnderSiege()) return;
        pc.removeSkillEffect(CSkillId.주군의버프);
        SC_PacketBox.send(pc, SC_PacketBox.NONE_TIME_ICON, 0, 490);
    }

    
    private void clearEndedSiege() {
        _warLock.lock();
        try {
            clearOffenses();
            _state = CastleSiegeState.IDLE;
        } finally {
            _warLock.unlock();
        }

        CLocation loc = createGetBackLocation();
        forEachAreaPlayer(pc -> {
            try {
                CPledge clan = pc.getClan();
                if (!pc.isGm() && (clan == null || clan.getCastleId() != _castleId)) {
                    CLocation destination = loc.randomLocation(15, true);
                    teleport(pc, destination.getX(), destination.getY(), destination.getMapId());
                }
            } catch (Exception failure) {
                _log.log(Level.WARNING, "Siege evacuation failed", failure);
            }
        });
    }

    private void forEachAreaPlayer(Consumer<User> action) {
        CWorld world = CWorld.getInstance();
        int outer = CCastleLocation.getCastleByMapId(_castleId);
        int inner = CCastleLocation.getCastleInnerMapId(_castleId);
        for (User pc : world.getVisiblePlayers(outer)) {
            if (CCastleLocation.checkInWarArea(_castleId, pc)) action.accept(pc);
        }
        if (inner != 0 && inner != outer) {
            for (User pc : world.getVisiblePlayers(inner)) {
                if (CCastleLocation.checkInWarArea(_castleId, pc)) action.accept(pc);
            }
        }
    }

    private void spawnTower() {
        CWarSpawn wsp = new CWarSpawn();
        wsp.SpawnTower(_castleId);
    }

    private void spawnDoor() {
        for (CDoor door : CDoorDB.getInstance().GetCastleDoors(_castleId)) {

            door.ResetDoorState();
        }
    }

    private void spawns() {
        if (installedFlags == null) installedFlags = new BitSet();
        if (!new CWarSpawn().spawnFlags(_castleId, installedFlags)) return;
        spawnDoor();
        installedFlags = null;
    }

    private void deleteTower() {
        deleteTowers(fieldObjects());
        int innerMap = CCastleLocation.getCastleInnerMapId(_castleId);
        if (innerMap != 0) deleteTowers(CWorld.getInstance().getMapObjects(innerMap));
    }

    private void deleteTowers(Iterable<CWorldObject> objects) {
        for (CWorldObject object : objects) {
            if (object instanceof CControlTower tower && CCastleLocation.checkInWarArea(_castleId, tower)) {
                tower.deleteMe();
            }
        }
    }

    private List<CWorldObject> fieldObjects() {
        int[] area = CCastleLocation.getWarArea(_castleId);
        var terrain = CWorldMap.getInstance().findMap(area[4]);
        List<CWorldObject> objects = new ArrayList<>();
        CWorld.getInstance().getClusterGrid().queryRectangle(terrain, area[0], area[2], area[1], area[3], objects);
        return objects;
    }

    public CLocation createGetBackLocation() {
        int[] arr = CCastleLocation.getGetBackLoc(_castleId);
        return new CLocation(arr[0], arr[1], arr[2]);
    }

    private static final int[] SECURITY_MAP_IDS = {52, 248, 249, 250, 251};

    static void forEachSecurityEvacuee(int defenderId, Consumer<User> evacuate) {
        CWorld world = CWorld.getInstance();
        for (int id : SECURITY_MAP_IDS) {
            var terrain = CWorldMap.getInstance().findMap(id);
            for (User pc : world.getVisiblePlayers(terrain)) {
                if (pc.getMap() == terrain && pc.isPublishedIn(terrain) && world.findObject(pc.getId()) == pc
                        && !pc.isLogoutStarted() && !pc.isGm() && (defenderId <= 0 || pc.getClanid() != defenderId))
                    evacuate.accept(pc);
            }
        }
    }

    private synchronized void StartSiege() {
        if (!IsUnderSiege()) return;
        try { spawns(); } catch (Exception failure) { _log.log(Level.WARNING, "Siege spawns", failure); }
        try { if (_security == 1) openCastleSecurity(); }
        catch (Exception failure) { _log.log(Level.WARNING, "Siege security", failure); }
        try { broadcastOpening(); }
        catch (Exception failure) { _log.log(Level.WARNING, "Siege opening notices", failure); }
        try { prepareDefenders(); }
        catch (Exception failure) { _log.log(Level.WARNING, "Siege defenders", failure); }
        SC_SystemMessage.broadcast(String.format("현재 진행중인 공성: '%s'", _castleName));
    }

    private void openCastleSecurity() {
        if (_castleId >= 1 && _castleId <= 4) {
            int[] loc = CCastleLocation.getGetBackLoc(_castleId);
            forEachSecurityEvacuee(_defenseId, pc -> teleport(pc, loc[0], loc[1], loc[2]));
        }
        setCastleSecurity(0);
        CCastleSiegeManager.getInstance().updateCastle(this);
        CUserDb.getInstance().updateLoc(_castleId, 52, 248, 249, 250, 251);
    }

    private void broadcastOpening() {
        String[] names = SC_WarStartMessage.snapshot();
        try (var icon = new CAsyncSendConstBuffer(
                     SC_IconMessage.nativeIndexWriter(1510, SimpleRgb.red(), 6298, 10),
                     Integer.MIN_VALUE, Integer.MAX_VALUE);
             var roster = new CAsyncSendConstBuffer(
                     SC_WarStartMessage.nativeWriter(names), Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (User pc : CWorld.getInstance().getAllPlayers()) {
                if (pc == null) continue;
                CSharedBroadcast.sendRecipientBestEffort(icon, pc);
                CSharedBroadcast.sendRecipientBestEffort(roster, pc);
            }
        }
    }

    private void prepareDefenders() {
        CPledge defense = _defense;
        if (defense == null) {
            _log.info("무소유 성 공성 개시 — 방어측 처리 스킵. castle: " + _castleName);
            return;
        }
        byte[] injury = createInjury(defense, SC_SIEGE_INJURY_TIME_NOIT.SiegeKind.DEFENCE);
        int[] loc = CCastleLocation.getGetBackLoc(_castleId);
        forEachAreaPlayer(pc -> {
            try {
                CPledge clan = pc.getClan();
                if (clan == null) return;
                if (clan.getCastleId() == _castleId) {
                    CCastleSiegeManager.updateSiegeZone(pc);
                    if (injury != null) Proto.sendRaw(pc, injury);
                    onLordBuff(pc);
                } else {
                    teleport(pc, loc[0], loc[1], loc[2]);
                }
            } catch (Exception failure) {
                _log.log(Level.WARNING, "Siege defender setup failed", failure);
            }
        });
    }

    private synchronized void EndSiege() {
        if (disposed || _state != CastleSiegeState.CLOSING) return;
        try {
            cancelEvacuationRetry();
            for (User pc : CWorld.getInstance().getVisiblePlayers(CCastleLocation.getCastleByMapId(_castleId))) {
                try {
                    CCastleSiegeManager.updateSiegeZone(pc);
                    offLordBuff(pc);
                } catch (RuntimeException failure) {
                    _log.log(Level.WARNING, "Siege cleanup failed for player " + pc.getId(), failure);
                }
            }
            for (CWorldObject obj : fieldObjects()) {
                if (!(obj instanceof CFieldObject || obj instanceof CCrown
                        || obj instanceof CControlTower)) continue;
                CNPC npc = (CNPC) obj;
                try {
                    if (CCastleLocation.checkInWarArea(_castleId, npc)) npc.deleteMe();
                } catch (RuntimeException failure) {
                    _log.log(Level.WARNING, "Siege cleanup failed for object " + obj.getId(), failure);
                }
            }
            endDeclarations();
            spawnTower();
            spawnDoor();
        } catch (Exception failure) {
            _log.log(Level.WARNING, "Siege finish failed for castle " + _castleId, failure);
        } finally {
            clearEndedSiege();
        }
    }

    private void endDeclarations() {
        final CPledge defense;
        final List<CPledge> offenses;
        _warLock.lock();
        try {
            defense = _defense;
            offenses = clearOffenses();
        } finally {
            _warLock.unlock();
        }
        if (defense != null) {
            for (CPledge clan : offenses) broadcastEndWar(defense, clan);
        }
    }
}
