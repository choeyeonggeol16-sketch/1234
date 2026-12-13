package l1j.server.server.model.npc.ai;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.Logger;

import org.jctools.queues.MpmcArrayQueue;
import org.jctools.queues.MpscUnboundedArrayQueue;
import org.jctools.queues.MpscArrayQueue;

import l1j.server.diagnostics.CProfile;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.character.combat.attack.CWeaponProcSpecial;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.npc.ai.action.CNpcController;
import l1j.server.server.model.network.thread.CIOThreadCallback;


public final class CNPCServer {

    private static final Logger _log = Logger.getLogger(CNPCServer.class.getName());

    public static final int WORKERS = 4;

    public static final long TIMER_RESOLUTION_MS = 20L;
    private static final long ACTION_FAILURE_RETRY_MS = 1000L;
    private static final long ACTION_FAILURE_LOG_INTERVAL_NS = TimeUnit.SECONDS.toNanos(5L);

    private static final int WHEEL_SIZE = 1 << 12;
    private static final int WHEEL_MASK = WHEEL_SIZE - 1;
    private static final long WHEEL_WALL_CHECK_TICKS = 1_000L / TIMER_RESOLUTION_MS;

    private static final int COMMAND_CHUNK = 1024;
    // Bound each pass on the existing NPC owner. Backlogged commands remain
    // queued and are drained in subsequent passes without a new worker/queue.
    private static final int COMMAND_DRAIN_BUDGET = 256;
    // Timer catch-up must yield to queued cancel/register/wake work.
    // Resume from _cursorTick next pass: no timer bucket is skipped.
    private static final int WHEEL_CATCHUP_BUDGET = 64;
    // A single expiry bucket may hold thousands of NPCs. Yield between
    // batches so an unregister/cancel can overtake the remaining expiries.
    private static final int WHEEL_NPC_BUDGET = 128;
    private static final int CORPSE_POOL_CAPACITY = 4096;
    // Fixed reserve for skill mutations when retryable timer events exhaust
    // the common pool. Never grow an owner queue in the submission path.
    private static final int SKILL_RESERVE_CAPACITY = 512;
    // Every queued NPC event owns exactly one preallocated lease, including
    // the skill reserve. A single shard can therefore never hold more than
    // 4096 + 512 events. The next power of two keeps the MPSC ring fixed
    // without allocations as the owner catches up.
    private static final int EVENT_QUEUE_CAPACITY = 8192;
    private static final int CORPSE_DRAIN_BUDGET = 64;

    private static final VarHandle SHARD_WAKE_GATE;
    static {
        try {
            SHARD_WAKE_GATE = MethodHandles.lookup().findVarHandle(
                    Shard.class, "_wakeGate", int.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    private static final VarHandle SCHEDULED_COUNT;
    static {
        try {
            SCHEDULED_COUNT = MethodHandles.lookup().findVarHandle(Shard.class, "_scheduledCount", int.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }
    private static final CNPCServer INSTANCE = new CNPCServer();

    /** Approximate number of NPCs waiting on the AI wheels. No traversal of NPC references. */
    public static int GetScheduledCount() {
        int total = 0;
        for (Shard shard : INSTANCE._shards) total += (int) SCHEDULED_COUNT.getOpaque(shard);
        return total;
    }

    public static CNPCServer getInstance() {
        return INSTANCE;
    }

    private static final class CorpseEvent {
        boolean skillReserved;
        CNPC npc;
        int generation;
        long smartId;
        int timerId;
        CNpcMaker maker;
        byte skillOp;
        int skillId;
        int skillDuration;
        byte kind;
        CIOThreadCallback.WheelTask wheelTask;
        byte action;
        byte pendingAction;
        long delayMs;

        // Successful weapon status admission snapshot. The existing npc and
        // smartId fields carry the target and target smart ID.
        User statusAttacker;
        CItem statusWeapon;
        Definition statusDefinition;
        CMap statusTerrain;
        long statusAttackerId;
        long statusAttackerLife;
        long statusTargetLife;
        int statusEnchant;
        int statusSession;
        int statusAttackerTerrain;
        int statusTargetTerrain;
        int statusWeaponGeneration;

        void clearWeaponStatus() {
            statusAttacker = null;
            statusWeapon = null;
            statusDefinition = null;
            statusTerrain = null;
            statusAttackerId = 0L;
            statusAttackerLife = 0L;
            statusTargetLife = 0L;
            statusEnchant = 0;
            statusSession = 0;
            statusAttackerTerrain = 0;
            statusTargetTerrain = 0;
            statusWeaponGeneration = 0;
        }
    }

    private static final byte EVENT_CORPSE = 0;
    private static final byte EVENT_TIMER = 1;
    private static final byte EVENT_MAKER = 2;
    private static final byte EVENT_SKILL = 3;
    private static final byte EVENT_CANCEL = 5;
    private static final byte EVENT_WHEEL_NPC = 6;
    private static final byte EVENT_ACTION = 7;
    private static final byte EVENT_ARM_ACTION = 8;
    private static final byte EVENT_WEAPON_STATUS = 9;

    private final MpmcArrayQueue<CorpseEvent> _corpseFree =
            new MpmcArrayQueue<>(CORPSE_POOL_CAPACITY);
    private final MpmcArrayQueue<CorpseEvent> _skillReserveFree =
            new MpmcArrayQueue<>(SKILL_RESERVE_CAPACITY);
    private final Shard[] _shards = new Shard[WORKERS];
    private boolean started;
    private volatile boolean _running = true;
    // A producer that was admitted before shutdown must finish publishing
    // before an owner drains/clears its queues. The counter avoids a monitor,
    // lock or allocation on the hot producer path.
    private Shard beginPost() {
        if (!_running) return null;
        final Shard producer = _shards[(int) Thread.currentThread().threadId() & (WORKERS - 1)];
        producer._activePosts.incrementAndGet();
        if (_running) return producer;
        producer._activePosts.decrementAndGet();
        return null;
    }

    private void endPost(Shard producer) { producer._activePosts.decrementAndGet(); }

    /** Only shutdown scans stripes; all owners must await every admitted producer. */
    private boolean hasActivePosts() {
        for (Shard shard : _shards) if (shard._activePosts.get() != 0) return true;
        return false;
    }


    private CNPCServer() {
        for (int i = 0; i < CORPSE_POOL_CAPACITY + SKILL_RESERVE_CAPACITY; i++) {
            final CorpseEvent event = new CorpseEvent();
            if (i < CORPSE_POOL_CAPACITY) {
                _corpseFree.offer(event);
            } else {
                event.skillReserved = true;
                _skillReserveFree.offer(event);
            }
        }
        for (int i = 0; i < WORKERS; i++) {
            _shards[i] = new Shard(i);
        }
    }

    /** Initial spawn registrations can queue before the world is ready to run AI. */
    public synchronized void start() {
        if (!_running) throw new IllegalStateException("NPC server is stopped");
        if (started) return;
        try {
            for (Shard shard : _shards) shard.start();
            started = true;
        } catch (RuntimeException | Error failure) {
            shutdown();
            throw failure;
        }
    }

    private static int shardIndex(CNPC npc) {
        return (npc.getId() & 0x7fffffff) & (WORKERS - 1);
    }

    /** AI가 시작될 때 최초 deadline을 owner timer에 등록한다. */
    public void register(CNPC npc) {
        final Shard producer = beginPost();
        if (producer == null) return;
        try {
        if (npc == null || !_running) {
            return;
        }
        if (npc.isDestroyed()) {
            postUnregister(npc);
            return;
        }
        if (!npc.aiEngineTryQueueRegister()) return;
        final Shard shard = _shards[shardIndex(npc)];
        shard._register.offer(npc);
        shard.signalWork();
    
        } finally {
            endPost(producer);
        }
    }

    /** AI가 sleep/종료/삭제될 때 wheel에서 제거한다. */
    public void unregister(CNPC npc) {
        final Shard producer = beginPost();
        if (producer == null) return;
        try {
        if (npc == null || !_running) {
            return;
        }
        postUnregister(npc);
    
        } finally {
            endPost(producer);
        }
    }

    /** Already admitted producer; share the existing high-priority removal ticket. */
    private void postUnregister(CNPC npc) {
        if (!npc.aiEngineTryQueueUnregister()) return;
        final Shard shard = _shards[shardIndex(npc)];
        shard._unregister.offer(npc);
        shard.signalWork();
    }

    /**
     * damage/hate/perceive/cast-complete 같은 외부 사건으로 owner를 즉시 깨운다.
     * 동일 NPC에 wake가 폭주해도 CAS 하나로 한 번만 queue에 들어간다.
     */
    /** Accept a lease and publish through the existing coalesced wake.
     * Never execute arbitrary AI callbacks on an external producer.
     */
    public void HandleEvent(CNPC npc, CNPCEvent event) {
        final Shard producer = beginPost();
        if (producer == null) {
            CNPCEvent.Release(event);
            return;
        }
        try {
            if (npc == null) {
                CNPCEvent.Release(event);
                return;
            }
            if (npc.PostNpcEvent(event) && npc.aiEngineIsRunning()) {
                signalDeferred(npc);
            }
        } finally {
            endPost(producer);
        }
    }

    public void wake(CNPC npc) {
        final Shard producer = beginPost();
        if (producer == null) return;
        try {
        if (npc == null || !_running || !npc.aiEngineIsRunning()) {
            return;
        }
        if (!npc.aiEngineTryQueueWake()) {
            return;
        }

        final Shard shard = _shards[shardIndex(npc)];
        shard._wake.offer(npc);
        shard.signalWork();
    
        } finally {
            endPost(producer);
        }
    }

    public void scheduleDelete(CNPC npc, int delayMs) {
        final Shard producer = beginPost();
        if (producer == null) return;
        try {
        if (npc == null || delayMs <= 0 || !_running || npc.isDestroyed()) {
            return;
        }
        npc.npcDeleteDeadlineMs(System.currentTimeMillis() + (long) delayMs);
        if (!npc.aiEngineTryQueueRegister()) return;
        final Shard shard = _shards[shardIndex(npc)];
        shard._register.offer(npc);
        shard.signalWork();
    
        } finally {
            endPost(producer);
        }
    }

    public boolean enqueueCorpse(CNPC npc, int generation, long smartId) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
        if (!_running || npc == null || smartId == 0L || generation == 0) {
            return false;
        }
        final CorpseEvent event = _corpseFree.poll();
        if (event == null) {
            return false;
        }
        event.npc = npc;
        event.generation = generation;
        event.smartId = smartId;
        final Shard shard = _shards[shardIndex(npc)];
        if (!shard._corpse.offer(event)) {
            recycleEvent(event);
            return false;
        }
        shard.signalWork();
        return true;
    
        } finally {
            endPost(producer);
        }
    }

    /** Work admission remains open while loaders queue initial registrations. */
    public boolean isRunning() { return _running; }

    public boolean isOwnerThread(CNPC npc) {
        return npc != null && Thread.currentThread() == _shards[shardIndex(npc)]._thread;
    }

    /** CNpcAI normally calls this inline on its existing NPC owner. */
    public void submitAction(CNPC npc, byte action, byte pending) {
        final Shard producer = beginPost();
        if (producer == null) {
            // CCreatureController.submit claimed cadence before reaching here.
            // Shutdown must not leave that NPC action permanently claimed.
            if (npc != null) npc.npcActionReleaseCadence();
            return;
        }
        try {
        if (npc == null || !_running) {
            if (npc != null) npc.npcActionReleaseCadence();
            return;
        }
        if (isOwnerThread(npc)) {
            if (action == CNpcController.ACTION_NONE) CNpcController.cancelFromAi(npc);
            else CNpcController.acceptFromAi(npc, action, pending);
        } else {
            // Preserve exact action and pending intent across the owner boundary.
            final int admissionEpoch = npc.npcActionAdmissionEpoch();
            final CorpseEvent e = obtainEvent();
            if (e == null) {
                // No command was admitted. Release the AI's claimed cadence
                // and ask the existing coalesced wake path to re-evaluate.
                npc.npcActionReleaseCadence();
                signalDeferred(npc);
                return;
            }
            e.generation = admissionEpoch;
            e.kind = EVENT_ACTION;
            e.npc = npc;
            e.action = action;
            e.pendingAction = pending;
            publish(npc.getId(), e);
        }
    
        } finally {
            endPost(producer);
        }
    }

    public void cancelAction(CNPC npc) {
        final Shard producer = beginPost();
        if (producer == null) {
            if (npc != null) {
                npc.npcActionInvalidateGeneration();
                npc.npcActionReleaseCadence();
            }
            return;
        }
        try {
            if (npc == null) return;
            if (isOwnerThread(npc)) {
                synchronized (npc) {
                    CNpcController.cancelFromAi(npc);
                    npc.npcControllerDisarm();
                }
                // Disarming from outside the expiry bucket must remove the
                // old wheel deadline, not leave a canceled timer linked.
                _shards[shardIndex(npc)].scheduleNext(npc);
                return;
            }
            if (!_running) {
                npc.npcActionInvalidateGeneration();
                npc.npcActionReleaseCadence();
                return;
            }
            // Cancel must invalidate the old tick BEFORE it can run again,
            // even if thousands of pooled commands are ahead of it. Use the
            // existing per-NPC coalesced wake as the owner handoff: no pool
            // lease is needed, and the owner processes cancel before timers.
            synchronized (npc) {
                npc.npcActionRequestDeferredCancel();
                npc.npcActionInvalidateGeneration();
                npc.npcActionReleaseCadence();
            }
            signalDeferred(npc);
        } finally {
            endPost(producer);
        }
    }

    public void armActionTimer(CNPC npc, int generation, long delayMs) {
        final Shard producer = beginPost();
        if (producer == null) return;
        try {
        if (npc == null || generation == 0 || delayMs <= 0L || !_running
                || generation != npc.npcActionGeneration()) return;
        if (!isOwnerThread(npc)) {
            final CorpseEvent e = obtainEvent();
            if (e == null) {
                // A deadline is replaceable by a newer generation. Preserve
                // its latest exact due-time in the NPC itself, not a heap event.
                npc.npcActionDeferArm(generation, System.currentTimeMillis() + delayMs);
                signalDeferred(npc);
                return;
            }
            e.kind = EVENT_ARM_ACTION;
            e.npc = npc;
            e.generation = generation;
            // Capture the due time at admission, not when the NPC owner
            // eventually drains a backlogged event queue.
            e.delayMs = System.currentTimeMillis() + delayMs;
            publish(npc.getId(), e);
            return;
        }
        npc.npcControllerArm(System.currentTimeMillis() + delayMs, generation);
        // The caller's processBucket() will scheduleNext() after the action.
        // If called by an AI wake outside processBucket, also register it now.
        _shards[shardIndex(npc)].scheduleNext(npc);
    
        } finally {
            endPost(producer);
        }
    }

    /** Keep the owner cadence after either action setup or a due callback fails. */
    public void recoverActionFailure(CNPC npc, int generation, int admissionEpoch, Throwable failure) {
        final Shard shard = _shards[shardIndex(npc)];
        if (Thread.currentThread() != shard._thread) {
            _log.log(Level.WARNING, "[NPC-ACTION] failed outside owner npc=" + safeNpcId(npc), failure);
            return;
        }

        try {
            // Cancellation and death already use the NPC monitor. A fault in the
            // previous action must never replace a new deadline or cadence claim.
            synchronized (npc) {
                if (!_running || generation != npc.npcActionGeneration()
                        || admissionEpoch != npc.npcActionAdmissionEpoch() || npc.npcActionHasDeferredCancel()) return;
                if (!npc.aiEngineIsRunning()) {
                    npc.npcControllerDisarm();
                    npc.npcActionReleaseCadence();
                } else if (npc.npcControllerDeadlineMs() <= 0L || npc.npcControllerDueGeneration() != generation) {
                    final long retryAt = Math.max(System.currentTimeMillis() + ACTION_FAILURE_RETRY_MS,
                            npc._nextAllowedTickMs);
                    npc._nextAllowedTickMs = retryAt;
                    if (generation == 0) {
                        npc.npcActionReleaseCadence();
                        npc.aiEngineDeadlineMs(retryAt);
                    } else {
                        npc.npcActionClaimCadence();
                        npc.npcControllerArm(retryAt, generation);
                    }
                }
                shard.scheduleNext(npc);
            }
        } finally {
            shard.logActionFailure(npc, failure);
        }
    }

    /** Reuse the existing NPC owner completion transport for wheel expirations. */
    public boolean postNpcTimer(CNPC npc, long smartId, int timerId, int generation) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
        if (npc == null || !_running || smartId == 0L) return false;
        // A wheel owner retries the SAME timer node if this fixed pool is
        // exhausted. Do not allocate one new event per expired timer.
        final CorpseEvent e = _corpseFree.poll();
        if (e == null) return false;
        e.kind = EVENT_TIMER;
        e.npc = npc;
        e.smartId = smartId;
        e.timerId = timerId;
        e.generation = generation;
        publish(npc.getId(), e);
        return true;
    
        } finally {
            endPost(producer);
        }
    }

    public boolean postMakerTimer(CNpcMaker maker, int timerId, int generation) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
        if (maker == null || !_running) return false;
        final CorpseEvent e = _corpseFree.poll();
        if (e == null) return false;
        e.kind = EVENT_MAKER;
        e.maker = maker;
        e.timerId = timerId;
        e.generation = generation;
        final int id = maker.getId() > 0 ? maker.getId() : maker.getNpcId();
        publish(id, e);
        return true;
    
        } finally {
            endPost(producer);
        }
    }

    /** Retired-NPC teardown is never rejected by the bounded skill-event pool.
     * The existing per-NPC wake ticket serializes the clear on its NPC shard,
     * even when deletion originates in an event/controller thread.
     */
    public void clearDestroyedNpcSkills(CNPC npc) {
        if (npc == null || !npc.isDestroyed()) return;
        final Shard producer = beginPost();
        if (producer == null) return;
        try {
            if (isOwnerThread(npc)) {
                npc.skillEffectClearFromOwner();
                npc.npcSkillHeartbeatClearDeferredArm();
                npc.npcSkillHeartbeatClearDeferredTick();
            } else {
                npc.npcSkillRequestDestroyClear();
                signalDeferred(npc);
            }
        } finally {
            endPost(producer);
        }
    }

    public boolean postNpcSkill(CNPC npc, byte op, int skillId, int duration) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
        if (npc == null || npc.isDestroyed() || !_running) return false;
        if (isOwnerThread(npc)) {
            CIOThreadCallback.getInstance().applyNpcCharacterSkill(npc, op, skillId, duration);
            return true;
        }
        // ARM is idempotent and the actual mutation already runs on the
        // NPC owner. Coalesce this heartbeat request through the existing
        // per-NPC wake ticket rather than consuming a scarce skill lease.
        if (op == 5) {
            npc.npcSkillHeartbeatRequestDeferredArm();
            signalDeferred(npc);
            return true;
        }
        final int life = npc.npcEventEpoch();
        CorpseEvent e = _corpseFree.poll();
        if (e == null) e = _skillReserveFree.poll();
        if (e == null) return false;
        e.kind = EVENT_SKILL;
        e.npc = npc;
        e.generation = life;
        e.skillOp = op;
        e.skillId = skillId;
        e.skillDuration = duration;
        publish(npc.getId(), e);
        return true;
    
        } finally {
            endPost(producer);
        }
    }

    public boolean postNpcSkillHeartbeat(CNPC npc, int generation) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
            if (npc == null || !_running || generation == 0) return false;
            // The CIO timer owns only the deadline; the NPC owner owns the
            // effect mutation. A stale wheel callback is consumed normally.
            if (!npc.skillEffectHeartbeatValid(generation)) return true;
            // At most one live expiration is outstanding per NPC. The
            // per-NPC wake ticket is already bounded by the NPC population;
            // unrelated timer traffic cannot starve this expiration.
            npc.npcSkillHeartbeatRequestDeferredTick(generation);
            signalDeferred(npc);
            return true;
        } finally {
            endPost(producer);
        }
    }

    /** A successful weapon status roll crosses to the NPC owner in one existing lease.
     * The caller captures and validates the snapshot before admission.
     * Preserve the old WheelTask common-pool rejection policy (no skill reserve).
     */
    public boolean postNpcWeaponStatus(CMonster npc, User attacker,
            CItem weapon, Definition definition, int enchant, long attackerId, long targetId,
            long attackerLife, long targetLife, int session, int attackerTerrain, int targetTerrain,
            int weaponGeneration, CMap terrain) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
            if (npc == null || !_running || npc.isDestroyed()) return false;
            final CorpseEvent e = _corpseFree.poll();
            if (e == null) return false;
            e.kind = EVENT_WEAPON_STATUS;
            e.npc = npc;
            e.smartId = targetId;
            e.statusAttacker = attacker;
            e.statusWeapon = weapon;
            e.statusDefinition = definition;
            e.statusTerrain = terrain;
            e.statusAttackerId = attackerId;
            e.statusAttackerLife = attackerLife;
            e.statusTargetLife = targetLife;
            e.statusEnchant = enchant;
            e.statusSession = session;
            e.statusAttackerTerrain = attackerTerrain;
            e.statusTargetTerrain = targetTerrain;
            e.statusWeaponGeneration = weaponGeneration;
            publish(npc.getId(), e);
            return true;
        } finally {
            endPost(producer);
        }
    }

    /** Existing pooled NPC completion transport also delivers rare effect ticks. */
    public boolean postNpcWheelTask(CNPC npc, CIOThreadCallback.WheelTask task) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
        if (npc == null || task == null || !_running) return false;
        final CorpseEvent e = _corpseFree.poll();
        if (e == null) return false;
        try {
            if (task instanceof CIOThreadCallback.RetainedWheelTask retained)
                retained.retainWheelReference();
        } catch (RuntimeException | Error failure) {
            _corpseFree.offer(e);
            throw failure;
        }
        e.kind = EVENT_WHEEL_NPC;
        e.npc = npc;
        e.wheelTask = task;
        publish(npc.getId(), e);
        return true;
    
        } finally {
            endPost(producer);
        }
    }

    /** Death settlement uses the existing coalesced wake, even with AI stopped. */
    public boolean postNpcDeath(CNPC npc, Runnable task) {
        final Shard producer = beginPost();
        if (producer == null) return false;
        try {
            if (npc == null || !npc.PublishDeathSettlement(task)) return false;
            signalDeferred(npc);
            return true;
        } finally {
            endPost(producer);
        }
    }

    // Used only after a producer has been admitted by beginPost(). Unlike
    // ordinary AI wake, cancellation must reach the owner even if AI stopped.
    private void signalDeferred(CNPC npc) {
        if (!npc.aiEngineTryQueueWake()) return;
        final Shard shard = _shards[shardIndex(npc)];
        shard._wake.offer(npc);
        shard.signalWork();
    }

    private CorpseEvent obtainEvent() {
        final CorpseEvent event = _corpseFree.poll();
        // All successful posts own one of the preallocated 4,096 leases.
        // No allocation is permitted under owner/backpressure saturation.
        return event;
    }

    // Only queued grants belong to the life in which they were accepted.
    // Cleanup and ward receipts must finish. CPet also consumes an already
    // paid buff handoff in skillEffectSetFromOwner, including after revival.
    private static boolean currentSkill(CorpseEvent event) {
        final CNPC npc = event.npc;
        if (npc == null || npc.isDestroyed()) return false;
        if (event.generation == npc.npcEventEpoch()) return true;
        return switch (event.skillOp) {
            case 1 -> npc instanceof CPet;  // SET
            case 6, 9, 10 -> false;         // REPLACE, ELEMENTAL_FALL_DOWN, NPC_BERSERKERS
            default -> true;
        };
    }

    // A broken task's release must not consume a transport lease permanently
    // or interrupt the remaining shutdown drain. Detach before calling out.
    private void recycleEvent(CorpseEvent event) {
        final CIOThreadCallback.WheelTask task = event.wheelTask;
        event.wheelTask = null;
        event.npc = null;
        event.maker = null;
        if (event.kind == EVENT_WEAPON_STATUS) event.clearWeaponStatus();
        event.action = 0;
        event.pendingAction = 0;
        event.delayMs = 0L;
        event.generation = 0;
        event.smartId = 0L;
        event.timerId = 0;
        event.skillOp = 0;
        event.skillId = 0;
        event.skillDuration = 0;
        event.kind = EVENT_CORPSE;
        try {
            if (task instanceof CIOThreadCallback.RetainedWheelTask retained)
                retained.releaseWheelReference();
        } catch (Throwable failure) {
            _log.log(Level.SEVERE, "[NPC-OWNER] wheel task release failed", failure);
        } finally {
            if (event.skillReserved) _skillReserveFree.offer(event);
            else _corpseFree.offer(event);
        }
    }

    private void publish(int objectId, CorpseEvent e) {
        final int index = objectId & (WORKERS - 1);
        final Shard shard = _shards[index];
        if (!shard._corpse.offer(e)) {
            // Cannot happen for correctly leased events: across ALL shards
            // at most 4,608 leases exist. Do not silently drop an accepted
            // operation if the invariant is violated by a future producer.
            recycleEvent(e);
            throw new IllegalStateException("NPC event queue exceeded preallocated leases");
        }
        shard.signalWork();
    }

    public synchronized void shutdown() {
        if (!_running) return;
        _running = false;
        // The only wait is on the shutdown thread, not a CIO/NPC producer.
        // A post admitted just before close must finish before the owner
        // clears its final pending queue, otherwise NPC refs can be retained.
        while (hasActivePosts()) {
            LockSupport.parkNanos(this, 100_000L);
        }
        for (Shard shard : _shards) {
            final Thread owner = shard._thread;
            if (owner == null) {
                shard.clearOwnerState();
            } else {
                LockSupport.unpark(owner);
            }
        }
    }

    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        if (_running) return false;
        final long budget = unit.toNanos(timeout);
        final long startedAt = System.nanoTime();
        for (Shard shard : _shards) {
            final Thread owner = shard._thread;
            if (owner == null) continue;
            if (owner == Thread.currentThread()) return false;
            while (owner.isAlive()) {
                final long remaining = budget - (System.nanoTime() - startedAt);
                if (remaining <= 0L) return false;
                TimeUnit.NANOSECONDS.timedJoin(owner, remaining);
            }
        }
        return true;
    }

    private final class Shard implements Runnable {

        private final int _id;
        private final AtomicInteger _activePosts = new AtomicInteger();

        /** 다중 producer -> 단일 NPC owner. queue item은 NPC reference뿐이며 command object를 만들지 않는다. */
        private final MpscUnboundedArrayQueue<CNPC> _register = new MpscUnboundedArrayQueue<>(COMMAND_CHUNK);
        private final MpscUnboundedArrayQueue<CNPC> _unregister = new MpscUnboundedArrayQueue<>(COMMAND_CHUNK);
        private final MpscUnboundedArrayQueue<CNPC> _wake = new MpscUnboundedArrayQueue<>(COMMAND_CHUNK);
        private final MpscArrayQueue<CorpseEvent> _corpse = new MpscArrayQueue<>(EVENT_QUEUE_CAPACITY);

        private final CNPC[] _wheelHeads = new CNPC[WHEEL_SIZE];
        // Conservative lower bound per existing bucket. Far-future daily work
        // can share the wheel without being visited on every revolution.
        private final long[] _wheelEarliestTick = new long[WHEEL_SIZE];

        private volatile Thread _thread;
        // 0: running, 1: work posted, 2: parked or about to park.
        // Queue publication always happens before signalWork().
        private volatile int _wakeGate;
        private long _cursorTick;
        private int _scheduledCount;
        private long _lastActionFailureLogNanos;
        private int _suppressedActionFailures;
        // Owner-only detached expiry chain. The bucket index remains on each
        // waiting NPC so unregister/scheduleNext can unlink it in O(1).
        private CNPC _pendingBucketHead;
        private int _pendingBucketIndex = -1;

        private Shard(int id) {
            _id = id;
            _cursorTick = System.currentTimeMillis() / TIMER_RESOLUTION_MS;
        }

        private void logActionFailure(CNPC npc, Throwable failure) {
            final long now = System.nanoTime();
            if (_lastActionFailureLogNanos != 0L
                    && now - _lastActionFailureLogNanos < ACTION_FAILURE_LOG_INTERVAL_NS) {
                if (_suppressedActionFailures < Integer.MAX_VALUE) _suppressedActionFailures++;
                return;
            }
            _lastActionFailureLogNanos = now;
            final int suppressed = _suppressedActionFailures;
            _suppressedActionFailures = 0;
            _log.log(Level.WARNING, "[NPC-ACTION] failed shard=" + _id + " npc=" + safeNpcId(npc)
                    + " suppressed=" + suppressed, failure);
        }

        private void start() {
            final Thread t = new Thread(this, "NpcAiOwner-" + _id);
            t.setDaemon(true);
            _thread = t;
            try {
                t.start();
            } catch (RuntimeException | Error failure) {
                _thread = null;
                throw failure;
            }
        }

        private void signalWork() {
            final Thread target = _thread;
            if (target == null) return;
            if (_wakeGate == 1) return;
            final int previous = (int) SHARD_WAKE_GATE.getAndSet(this, 1);
            if (previous == 2) LockSupport.unpark(target);
        }

        private boolean preparePark() {
            if (SHARD_WAKE_GATE.compareAndSet(this, 0, 2)) return true;
            // A producer posted work while the owner was processing commands.
            SHARD_WAKE_GATE.compareAndSet(this, 1, 0);
            return false;
        }

        private void finishPark() {
            // Leave 2->1 intact: a producer may have woken us during park.
            SHARD_WAKE_GATE.compareAndSet(this, 2, 0);
        }

        @Override
        public void run() {
            // Shutdown may race with a producer already past its running
            // check. Keep the owner alive until all admitted posts finish.
            while (_running || hasActivePosts()) {
                try {
                    if (_pendingBucketIndex < 0) {
                        final long currentTick = System.currentTimeMillis() / TIMER_RESOLUTION_MS;
                        if (_scheduledCount == 0 || _cursorTick > currentTick + 1) {
                            _cursorTick = currentTick;
                        } else if (currentTick - _cursorTick >= WHEEL_SIZE) {
                            // Each bucket is still examined once after a long wall-clock jump.
                            _cursorTick = currentTick - WHEEL_SIZE + 1;
                        }
                    }

                    drainCommands();
                    // Commands may have removed every NPC left in a detached
                    // expiry batch. Advance that completed tick before parking
                    // or inspecting a newly scheduled future wheel entry.
                    if (_pendingBucketIndex >= 0 && _pendingBucketHead == null) {
                        _pendingBucketIndex = -1;
                        _cursorTick++;
                    }

                    if (_scheduledCount == 0) {
                        if (hasQueuedCommands()) {
                            continue;
                        }
                        if (preparePark()) {
                            try {
                                LockSupport.park(this);
                            } finally {
                                finishPark();
                            }
                        }
                        continue;
                    }

                    final long nowMs = System.currentTimeMillis();
                    final long targetTick = nowMs / TIMER_RESOLUTION_MS;

                    int processedBuckets = 0;
                    while ((_pendingBucketIndex >= 0 || _cursorTick <= targetTick)
                            && processedBuckets < WHEEL_CATCHUP_BUDGET) {
                        if (!processBucket((int) (_cursorTick & WHEEL_MASK), nowMs)) {
                            // An expiry bucket still contains NPCs. Process
                            // commands before resuming the SAME tick.
                            break;
                        }
                        _cursorTick++;
                        processedBuckets++;
                    }

                    // command가 처리 중 들어왔을 수 있으므로 owner-local state를 다시 확인한다.
                    drainCommands();

                    if (_scheduledCount == 0 || hasQueuedCommands() || _cursorTick <= targetTick
                            || _cursorTick > targetTick + 1) {
                        // Do not park while catching up. Drain commands first
                        // on the next pass even under a very large timer backlog.
                        continue;
                    }

                    final long nextBoundaryMs = nextWheelWakeTick() * TIMER_RESOLUTION_MS;
                    final long sleepMs = nextBoundaryMs - System.currentTimeMillis();
                    if (sleepMs > 0L && preparePark()) {
                        try {
                            LockSupport.parkNanos(this, sleepMs * 1_000_000L);
                        } finally {
                            finishPark();
                        }
                    }
                } catch (Throwable t) {
                    _log.log(Level.WARNING, "[NpcAiEngine] owner exception shard=" + _id, t);
                    LockSupport.parkNanos(this, 1_000_000L);
                }
            }

            clearOwnerState();
        }

        private boolean hasQueuedCommands() {
            return _unregister.peek() != null || _register.peek() != null
                    || _wake.peek() != null || _corpse.peek() != null;
        }

        private long nextWheelWakeTick() {
            // Posts wake parked owners immediately. The cap also observes clock
            // adjustments when the next absolute deadline is hours away.
            final long wallCheck = _cursorTick + WHEEL_WALL_CHECK_TICKS;
            for (long tick = _cursorTick; tick < wallCheck; tick++) {
                final int bucket = (int) (tick & WHEEL_MASK);
                if (_wheelHeads[bucket] != null && _wheelEarliestTick[bucket] <= tick) return tick;
            }
            return wallCheck;
        }

        private void clearRetiredSkills(CNPC npc) {
            if (!npc.npcSkillConsumeDestroyClear()) return;
            try {
                npc.skillEffectClearFromOwner();
            } catch (Throwable failure) {
                _log.log(Level.SEVERE, "[NPC-SKILL] destroy clear failed shard=" + _id, failure);
            } finally {
                npc.npcSkillHeartbeatClearDeferredArm();
                npc.npcSkillHeartbeatClearDeferredTick();
            }
        }

        private void drainCommands() {
            CNPC npc;
            int count;

            // stop/cancel을 가장 먼저 반영한다.
            count = 0;
            while (count++ < COMMAND_DRAIN_BUDGET
                    && (npc = _unregister.poll()) != null) {
                npc.aiEngineClearQueuedUnregister();
                synchronized (npc) {
                    if (npc.aiEngineIsRunning()) {
                        // An unregister from a prior life/stop must not disarm
                        // a restarted NPC or overwrite its new AI deadline.
                        scheduleNext(npc);
                        continue;
                    }
                    unlink(npc);
                    npc.npcControllerDisarm();
                // The wake ticket is still in _wake. Releasing its CAS here
                // allows another producer to enqueue the same NPC again
                // before the owner drains the first wake, defeating bounded
                // per-NPC coalescing under repeated stop/start races.
                // Only the _wake consumer releases its own queued ticket.
                    npc.aiEngineDeadlineMs(0L);
                    scheduleNext(npc);
                }
            }

            count = 0;
            while (count++ < COMMAND_DRAIN_BUDGET
                    && (npc = _register.poll()) != null) {
                npc.aiEngineClearQueuedRegister();
                if (npc.isDestroyed()) {
                    unlink(npc);
                    continue;
                }
                npc.refreshTimedChatFromOwner(System.currentTimeMillis());
                if (npc.aiEngineIsRunning() && npc.aiEngineDeadlineMs() <= 0L) {
                    npc.aiEngineDeadlineMs(System.currentTimeMillis() + 1L);
                }
                scheduleNext(npc);
            }

            count = 0;
            while (count++ < COMMAND_DRAIN_BUDGET
                    && (npc = _wake.poll()) != null) {
                npc.aiEngineClearQueuedWake();
                clearRetiredSkills(npc);
                if (npc.npcSkillHeartbeatConsumeDeferredArm() && !npc.isDestroyed()) {
                    try {
                        CIOThreadCallback.getInstance().applyNpcCharacterSkill(npc,
                                (byte) 5, 0, 0);
                    } catch (Throwable failure) {
                        _log.log(Level.SEVERE, "[NPC-SKILL] arm failure shard=" + _id,
                                failure);
                    }
                }
                final int skillExpiryGeneration = npc.npcSkillHeartbeatConsumeDeferredTick();
                if (skillExpiryGeneration != 0 && !npc.isDestroyed()) {
                    try {
                        CIOThreadCallback.getInstance().runNpcSkillHeartbeatFromOwner(npc,
                                skillExpiryGeneration);
                    } catch (Throwable failure) {
                        // A broken effect callback must not strand later
                        // cancels, registrations or other NPC owner commands.
                        _log.log(Level.SEVERE, "[NPC-SKILL] expiry failure shard=" + _id,
                                failure);
                    }
                }
                try {
                    if (npc.npcActionHasDeferredCancel()) {
                        synchronized (npc) {
                            // Resurrection may have retired the pending request.
                            if (npc.npcActionConsumeDeferredCancel()) {
                                CNpcController.cancelFromAi(npc);
                                npc.npcControllerDisarm();
                            }
                        }
                    }
                    npc.npcActionApplyDeferredArm();
                } catch (RuntimeException | LinkageError failure) {
                    // An action cleanup failure must not consume the only
                    // wake carrying a mandatory death settlement.
                    _log.log(Level.SEVERE, "[NPC-ACTION] deferred command failure shard=" + _id, failure);
                }
                try {
                    npc.DispatchDeathSettlement();
                } catch (Throwable failure) {
                    _log.log(Level.SEVERE, "[NPC-DEATH] settlement dispatch failed", failure);
                }
                if (npc.aiEngineIsRunning()) {
                    schedule(npc, System.currentTimeMillis());
                } else {
                    scheduleNext(npc);
                }
            }

            for (int i = 0; i < CORPSE_DRAIN_BUDGET; i++) {
                final CorpseEvent event = _corpse.poll();
                if (event == null) break;
                try {
                    switch (event.kind) {
                    case EVENT_CORPSE:
                        event.npc.processCorpseDelete(event.generation, event.smartId);
                        break;
                    case EVENT_TIMER:
                        if (CWorld.getInstance().findObjectBySmartId(event.smartId) == event.npc
                                && !event.npc.handleCorpseDeleteTimer(event.timerId, event.generation)
                                && !event.npc.handleDigestTimer(event.timerId, event.generation)) {
                            event.npc.TimerExpired(event.timerId, event.generation);
                        }
                        break;
                    case EVENT_MAKER:
                        event.maker.TimerExpired(event.timerId, event.generation);
                        break;
                    case EVENT_SKILL:
                        if (currentSkill(event)) {
                            CIOThreadCallback.getInstance().applyNpcCharacterSkill(event.npc,
                                    event.skillOp, event.skillId, event.skillDuration);
                        }
                        break;
                    case EVENT_WEAPON_STATUS:
                        if (event.npc instanceof CMonster monster) {
                            CWeaponProcSpecial.applyNpcStatusFromOwner(event.statusAttacker, monster,
                                    event.statusWeapon, event.statusDefinition, event.statusEnchant,
                                    event.statusAttackerId, event.smartId, event.statusAttackerLife,
                                    event.statusTargetLife, event.statusSession, event.statusAttackerTerrain,
                                    event.statusTargetTerrain, event.statusWeaponGeneration, event.statusTerrain);
                        }
                        break;
                    case EVENT_WHEEL_NPC:
                        if (event.npc != null && event.wheelTask != null) {
                            event.wheelTask.runOnNpc(event.npc);
                        }
                        break;
                    case EVENT_ACTION:
                        if (event.npc != null && event.npc.aiEngineIsRunning()
                                && event.generation == event.npc.npcActionAdmissionEpoch()) {
                            if (event.action == CNpcController.ACTION_NONE) {
                                synchronized (event.npc) {
                                    if (event.npc.aiEngineIsRunning()
                                            && event.generation == event.npc.npcActionAdmissionEpoch()) {
                                        CNpcController.cancelFromAi(event.npc);
                                    }
                                }
                            } else {
                                CNpcController.acceptFromAi(event.npc, event.action, event.pendingAction,
                                        event.generation);
                            }
                        }
                        break;
                    case EVENT_ARM_ACTION:
                        if (event.npc != null && event.npc.aiEngineIsRunning()
                                && event.generation != 0 && event.delayMs > 0L
                                && event.generation == event.npc.npcActionGeneration()) {
                            // A canceled/replaced action cannot resurrect its
                            // old timer. Preserve the original admission deadline.
                            event.npc.npcControllerArm(event.delayMs, event.generation);
                            scheduleNext(event.npc);
                        }
                        break;
                    case EVENT_CANCEL:
                        if (event.npc != null) {
                            synchronized (event.npc) {
                                if (event.generation == event.npc.npcActionAdmissionEpoch()) {
                                    CNpcController.cancelFromAi(event.npc);
                                    event.npc.npcControllerDisarm();
                                }
                            }
                            scheduleNext(event.npc);
                        }
                        break;
                    default:
                        break;
                    }
                } catch (Throwable t) {
                    _log.log(Level.SEVERE, "[NPC-OWNER] event failure shard=" + _id, t);
                } finally {
                    recycleEvent(event);
                }
            }

        }

        private boolean processBucket(int bucket, long nowMs) {
            if (_pendingBucketIndex < 0) {
                if (_wheelHeads[bucket] == null || _wheelEarliestTick[bucket] > _cursorTick) return true;
                _pendingBucketHead = _wheelHeads[bucket];
                _wheelHeads[bucket] = null;
                _pendingBucketIndex = bucket;
            }
            int processed = 0;
            while (_pendingBucketHead != null && processed++ < WHEEL_NPC_BUDGET) {
                final CNPC npc = _pendingBucketHead;
                final CNPC next = npc.aiEngineWheelNext();
                _pendingBucketHead = next;
                if (next != null) next.aiEngineWheelPrev(null);

                npc.aiEngineWheelPrev(null);
                npc.aiEngineWheelNext(null);
                npc.aiEngineWheelBucket(-1);
                _scheduledCount--;

                if (npc.isDestroyed()) {
                    continue;
                }

                final long deleteAt = npc.npcDeleteDeadlineMs();
                if (deleteAt > 0L && deleteAt <= nowMs) {
                    try {
                        npc.TimerExpired(CNPC.TIMER_TIMED_DELETE,
                                npc.npcDeleteGeneration());
                    } catch (Throwable t) {
                        _log.log(Level.SEVERE,
                                "[NPC-DELETE] failed shard=" + _id + " npc=" + safeNpcId(npc), t);
                    }
                    scheduleNext(npc);
                    continue;
                }

                final long regenDue = npc.npcRegenerationDeadlineMs();
                if (regenDue > 0L && regenDue <= nowMs) {
                    try {
                        npc.tickRegeneration(nowMs);
                    } catch (Throwable failure) {
                        _log.log(Level.SEVERE, "[NPC-REGEN] failed npc=" + safeNpcId(npc), failure);
                    }
                }

                // Dialogue is independent of combat AI, including corpses.
                final long chatDue = npc.npcChatDeadlineMs();
                if (chatDue > 0L && chatDue <= nowMs) {
                    try {
                        npc.tickNpcChat(nowMs);
                    } catch (Throwable t) {
                        _log.log(Level.WARNING, "[NPC-CHAT] failed shard=" + _id
                                + " npc=" + safeNpcId(npc), t);
                    }
                }

                if (!npc.aiEngineIsRunning()) {
                    scheduleNext(npc);
                    continue;
                }

                final long actionDue = npc.npcControllerDeadlineMs();
                if (actionDue > 0L && actionDue <= nowMs) {
                    final int generation = npc.npcControllerDueGeneration();
                    npc.npcControllerDisarm();
                    try {
                        CNpcController.TimerExpired(npc, generation);
                    } catch (Throwable t) {
                        _log.log(Level.SEVERE, "[NPC-ACTION] tick failed npc=" + safeNpcId(npc), t);
                    }
                }

                final long aiDeadline = npc.aiEngineDeadlineMs();
                if (aiDeadline <= 0L || aiDeadline > nowMs) {
                    scheduleNext(npc);
                    continue;
                }

                try {
                    final long nextDeadline = DispatchAITick(npc, nowMs, aiDeadline);
                    npc.aiEngineDeadlineMs(nextDeadline > 0L
                            && npc.aiEngineIsRunning() ? nextDeadline : 0L);
                } catch (Throwable t) {
                    _log.log(Level.WARNING,
                            "[NpcAiEngine] AI exception shard=" + _id + " npc=" + safeNpcId(npc), t);
                    if (npc.aiEngineIsRunning()) {
                        npc.aiEngineDeadlineMs(nowMs + 1000L);
                    }
                }

                scheduleNext(npc);
            }
            if (_pendingBucketHead != null) return false;
            _pendingBucketIndex = -1;
            return true;
        }

        private void schedule(CNPC npc, long deadlineMs) {
            npc.aiEngineDeadlineMs(deadlineMs);
            scheduleNext(npc);
        }

        private void scheduleNext(CNPC npc) {
            unlink(npc);

            if (npc.isDestroyed()) {
                return;
            }

            long deadlineMs = 0L;
            if (npc.aiEngineIsRunning()) {
                deadlineMs = npc.aiEngineDeadlineMs();
            }

            final long regenDue = npc.npcRegenerationDeadlineMs();
            if (regenDue > 0L && (deadlineMs <= 0L || regenDue < deadlineMs)) {
                deadlineMs = regenDue;
            }
            final long chatDue = npc.npcChatDeadlineMs();
            if (chatDue > 0L && (deadlineMs <= 0L || chatDue < deadlineMs)) {
                deadlineMs = chatDue;
            }
            final long deleteAt = npc.npcDeleteDeadlineMs();
            if (deleteAt > 0L && (deadlineMs <= 0L || deleteAt < deadlineMs)) {
                deadlineMs = deleteAt;
            }
            if (npc.aiEngineIsRunning()) {
                final long actionDue = npc.npcControllerDeadlineMs();
                if (actionDue > 0L && (deadlineMs <= 0L || actionDue < deadlineMs)) {
                    deadlineMs = actionDue;
                }
            }

            if (deadlineMs <= 0L) {
                return;
            }

            long deadlineTick = (deadlineMs + TIMER_RESOLUTION_MS - 1L) / TIMER_RESOLUTION_MS;
            if (deadlineTick <= _cursorTick) {
                deadlineTick = _cursorTick + 1L;
            }

            final int bucket = (int) (deadlineTick & WHEEL_MASK);
            final CNPC oldHead = _wheelHeads[bucket];
            _wheelEarliestTick[bucket] = oldHead == null ? deadlineTick
                    : Math.min(_wheelEarliestTick[bucket], deadlineTick);

            npc.aiEngineWheelBucket(bucket);
            npc.aiEngineWheelPrev(null);
            npc.aiEngineWheelNext(oldHead);

            if (oldHead != null) {
                oldHead.aiEngineWheelPrev(npc);
            }
            _wheelHeads[bucket] = npc;
            _scheduledCount++;
        }

        private void unlink(CNPC npc) {
            final int bucket = npc.aiEngineWheelBucket();
            if (bucket < 0) {
                return;
            }

            final CNPC prev = npc.aiEngineWheelPrev();
            final CNPC next = npc.aiEngineWheelNext();

            if (prev != null) {
                prev.aiEngineWheelNext(next);
            } else if (_pendingBucketIndex == bucket && _pendingBucketHead == npc) {
                _pendingBucketHead = next;
            } else if (_wheelHeads[bucket] == npc) {
                _wheelHeads[bucket] = next;
            }

            if (next != null) {
                next.aiEngineWheelPrev(prev);
            }

            npc.aiEngineWheelPrev(null);
            npc.aiEngineWheelNext(null);
            npc.aiEngineWheelBucket(-1);
            if (_scheduledCount > 0) {
                _scheduledCount--;
            }
        }

        private void clearOwnerState() {
            // CNPCServer is a static singleton. Stop paths must not retain NPCs
            // and timer payloads in its queues after the owner exits.
            CNPC queued;
            while ((queued = _unregister.poll()) != null) {
                queued.aiEngineClearQueuedUnregister();
                queued.aiEngineClearQueuedWake();
            }
            while ((queued = _register.poll()) != null) {
                queued.aiEngineClearQueuedRegister();
                queued.aiEngineClearQueuedWake();
            }
            while ((queued = _wake.poll()) != null) {
                queued.aiEngineClearQueuedWake();
                clearRetiredSkills(queued);
                queued.npcSkillHeartbeatClearDeferredArm();
                queued.npcSkillHeartbeatClearDeferredTick();
                queued.npcActionClearDeferredCommands();
                try {
                    queued.DispatchDeathSettlement();
                } catch (Throwable failure) {
                    _log.log(Level.SEVERE, "[NPC-DEATH] shutdown settlement dispatch failed", failure);
                }
            }
            CorpseEvent event;
            while ((event = _corpse.poll()) != null) {
                recycleEvent(event);
            }
            CNPC pending = _pendingBucketHead;
            _pendingBucketHead = null;
            _pendingBucketIndex = -1;
            while (pending != null) {
                final CNPC next = pending.aiEngineWheelNext();
                pending.aiEngineWheelPrev(null);
                pending.aiEngineWheelNext(null);
                pending.aiEngineWheelBucket(-1);
                pending.aiEngineClearQueuedWake();
                pending = next;
            }
            for (int i = 0; i < _wheelHeads.length; i++) {
                CNPC npc = _wheelHeads[i];
                _wheelHeads[i] = null;
                while (npc != null) {
                    final CNPC next = npc.aiEngineWheelNext();
                    npc.aiEngineWheelPrev(null);
                    npc.aiEngineWheelNext(null);
                    npc.aiEngineWheelBucket(-1);
                    npc.aiEngineClearQueuedWake();
                    npc = next;
                }
            }
            _scheduledCount = 0;
        }
    }

    private static long DispatchAITick(CNPC npc, long nowMs, long deadlineMs) {
        final long profile = CProfile.Begin(CProfile.AI);
        if (profile == 0L) return npc.aiEngineStep(nowMs);
        // The owner reuses nowMs for a whole batch. Take a fresh clock reading
        // only for sampled dispatches, never changing the game clock of a tick.
        final long delay = Math.max(0L, System.currentTimeMillis() - deadlineMs);
        final int templateId = safeNpcId(npc);
        try {
            return npc.aiEngineStep(nowMs);
        } finally {
            CProfile.End(CProfile.AI, templateId, profile, (int) Math.min(delay, Integer.MAX_VALUE));
        }
    }

    private static int safeNpcId(CNPC npc) {
        try {
            return npc.getNpcTemplate().get_npcId();
        } catch (Throwable t) {
            return -1;
        }
    }
}
