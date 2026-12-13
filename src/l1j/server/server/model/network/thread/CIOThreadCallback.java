// 입출력 스레드에 게임 작업과 완료 응답을 전달한다.
package l1j.server.server.model.network.thread;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import java.util.concurrent.locks.LockSupport;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.Account;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CClanJoin;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.action.CCreatureController;
import l1j.server.server.model.character.effect.poison.PoisonEffect;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.character.skill.CSkillEffectActivation;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.TomahawkBleedService;
import l1j.server.server.model.character.skill.aura.CSkillEffect_p_aura;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.inventory.CEquipmentTimer;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.execution.CIOShardContext;
import l1j.server.server.model.network.core.sc.packet.SC_AttackStatus;
import l1j.server.server.model.network.core.sc.packet.SC_GameTime;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.transport.selector.CSelectorTransport;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.npc.spawn.boss.BossTeleportInvites;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.shared.CObjectHash;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CCharacterSaveService;
import l1j.server.server.utils.GameUtils;

public final class CIOThreadCallback {

	private static final Logger LOGGER =
			Logger.getLogger(CIOThreadCallback.class.getName());

    static final boolean SHARED_PACKET_WORKERS = Boolean.getBoolean("rkern.network.sharedPacketWorkers");
    private static final int MAX_SHARDS = 8;
    private static final int SHARDS = logicalShardCount(Runtime.getRuntime().availableProcessors());

    private static int logicalShardCount(int cores) {
        int workers = resolveShardCount(cores);
        return SHARED_PACKET_WORKERS && workers > 1 ? workers * 2 : workers;
    }

	private static int resolveShardCount(int cores) {
		if (cores <= 1) {
			return 1;
		}

		return Math.min(
				Integer.highestOneBit(cores - 1) << 1,
				MAX_SHARDS);
	}

	private static final int HP_BAR_MS = 300;

	private static final long USER_TIMER_TICK_MS = 666L;
	private static final int USER_TIMER_JITTER_MS = 666;
	private static final long SKILL_EFFECT_HEARTBEAT_MS = 1000L;

	private static final int WHEEL_TICK_MS = 50;
	private static final int WHEEL_SIZE = 200;
	private static final long IDLE_PARK_NS = 200_000L;
	private static final long MAX_SLEEP_MS = 50L;
	private static final int GENERIC_COMPACT_TRIGGER = 16;
	private static final long CIO_WATCHDOG_PERIOD_MS = 1000L;
	private static final long CIO_STALL_WARN_MS = 5000L;

    private static final CIOThreadCallback INSTANCE = new CIOThreadCallback(SHARDS);
    public static CIOThreadCallback getInstance() { return INSTANCE; }

    public long GetSleepCount() {
        long total = 0;
        for (CIOThread shard : shards) if (shard != null) total += shard.sleepCount;
        return total;
    }

	private static final AtomicInteger ITEM_TIMER_TOKEN = new AtomicInteger(1);

	public static int nextItemTimerToken() {
		int token = ITEM_TIMER_TOKEN.incrementAndGet();
		if (token == 0) {
			token = ITEM_TIMER_TOKEN.incrementAndGet();
		}
		return token;
	}

	public interface Handle {
		boolean cancel();
		boolean isCancelled();
	}

	static final class TaskHandle implements Handle {
		private static final AtomicIntegerFieldUpdater<TaskHandle> RETIRED =
				AtomicIntegerFieldUpdater.newUpdater(TaskHandle.class, "retired");
		private volatile int retired;
		private Runnable onCancel;
		volatile CThreadLocalTimer distantWheel;
		int distantIndex = -1;
		TaskHandle() { this(null); }
		TaskHandle(Runnable onCancel) { this.onCancel = onCancel; }
		@Override public boolean cancel() { return retire(true); }
		void complete() { retire(false); }

		private boolean retire(boolean notifyCancellation) {
			if (!RETIRED.compareAndSet(this, 0, 1)) return false;
			final Runnable callback = onCancel;
			onCancel = null;
			final CThreadLocalTimer wheel = distantWheel;
			try {
				if (wheel != null) wheel.cancelDistant(this);
			} finally {
				if (notifyCancellation && callback != null) {
					try { callback.run(); }
					catch (Throwable failure) {
						LOGGER.log(Level.SEVERE, "CIO timer cancellation callback failed", failure);
					}
				}
			}
			return true;
		}
		@Override public boolean isCancelled() { return retired != 0; }
	}

	private final int shardCount;
	private final CIOThread[] shards;
	private final ThreadFactory ownerThreadFactory;
	private final Thread watchdogThread;
	private volatile boolean watchdogRunning = true;

	private volatile int networkShardCount;
	private volatile int networkIngressCapacity;
    private volatile CIOSharedPacketWorkers sharedPacketWorkers;

	private CIOThreadCallback(int shardCount) {
		this.shardCount = shardCount;
		this.shards = new CIOThread[shardCount];
		ThreadFactory tf = new ThreadFactory() {
			private final AtomicInteger seq = new AtomicInteger(1);
			@Override public Thread newThread(Runnable r) {
				Thread t = new Thread(r, "CIOThread-" + seq.getAndIncrement());
				t.setDaemon(false);
				return t;
			}
		};

		this.ownerThreadFactory = tf;

		for (int i = 0; i < shardCount; i++) {
			shards[i] = new CIOThread(i, tf);
			shards[i].start();
		}

		this.watchdogThread =
				new Thread(
						this::runWatchdog,
						"CIO-Watchdog");
		this.watchdogThread.setDaemon(true);
		this.watchdogThread.start();
	}

	private void runWatchdog() {
		while (watchdogRunning) {
			try {
				LockSupport.parkNanos(
						CIO_WATCHDOG_PERIOD_MS * 1_000_000L);

				if (!watchdogRunning) {
					break;
				}

				final long nowNs =
						System.nanoTime();

				for (int i = 0; i < shardCount; i++) {
					final CIOThread shard =
							shards[i];

					if (shard == null || !shard.running) {
						continue;
					}

					final Thread t =
							shard.thread;

					if (t == null || !t.isAlive()) {
						shard.restartIfDead();
						continue;
					}

					final long stalledMs =
							(nowNs - shard.lastProgressNs)
									/ 1_000_000L;

					if (stalledMs >= CIO_STALL_WARN_MS) {
						LOGGER.severe(
								"[CIO-WATCHDOG] owner stalled"
										+ " shard=" + i
										+ " stalledMs=" + stalledMs
										+ " progress=" + shard.lastProgressCounter);

						final Thread executor = shard.sharedTurnThread;
						LockSupport.unpark(executor == null ? t : executor);
					}
				}
			} catch (Throwable t) {
				LOGGER.log(
						Level.SEVERE,
						"[CIO-WATCHDOG] watchdog failure; continuing",
						t);
			}
		}
	}

	public int shardCount() {
		return shardCount;
	}

    public boolean completeSessionReply(CUserSocket client, Runnable reply) {
        if (client == null || reply == null || !client.isConnected()) return false;
        try {
            reply.run();
            return true;
        } catch (Throwable failure) {
            LOGGER.log(Level.SEVERE, "CacheD reply failed", failure);
            return false;
        }
    }

    public void completeWarehouseMove(User pc, int expectedSession,
            Runnable action, Consumer<Throwable> completion) {
        Objects.requireNonNull(completion, "completion");
        final AtomicBoolean resolved = new AtomicBoolean();
        final Consumer<Throwable> finish = failure -> {
            if (!resolved.compareAndSet(false, true)) return;
            completion.accept(failure);
        };
        if (pc == null || action == null || pc.getSessionStamp() != expectedSession) {
            finish.accept(new IllegalStateException("Stale warehouse completion"));
            return;
        }
        final CIOThread owner = shardOf(pc);
        if (owner == null || !owner.running) {
            finish.accept(new IllegalStateException("Warehouse game owner not available"));
            return;
        }
        final TaskHandle handle = new TaskHandle(() -> finish.accept(
                new IllegalStateException("Warehouse owner completion cancelled")));
        final WheelTask task = new WheelTask() {
            @Override public void run() {
                try {
                    if (handle.isCancelled() || pc.getSessionStamp() != expectedSession
                            || shardOf(pc) != owner)
                        throw new IllegalStateException("Stale warehouse owner completion");
                    action.run();
                    finish.accept(null);
                } catch (Throwable failure) {
                    finish.accept(failure);
                } finally {
                    handle.complete();
                }
            }
            @Override public boolean isCancelled() { return handle.isCancelled(); }
        };
        if (currentShardIndex() == owner.idx) {
            task.run();
        } else if (!enqueuePcWheelSchedule(owner, pc, 1L, task, handle, SlotKind.GENERIC)) {
            handle.cancel();
        }
    }

    public boolean completeOnShard(int shardIndex, Runnable action,
            Consumer<Throwable> completion) {
        return completeOnShard(shardIndex, 0L, action, completion);
    }

    public boolean completeOnShard(int shardIndex, long delayMs, Runnable action,
            Consumer<Throwable> completion) {
        Objects.requireNonNull(completion, "completion");
        final AtomicBoolean resolved = new AtomicBoolean();
        final Consumer<Throwable> finish = failure -> {
            if (!resolved.compareAndSet(false, true)) return;
            try { completion.accept(failure); }
            catch (Throwable callbackFailure) {
                LOGGER.log(Level.SEVERE, "CIO terminal callback failed", callbackFailure);
            }
        };
        if (action == null || delayMs < 0L || shardIndex < 0 || shardIndex >= shardCount) {
            finish.accept(new IllegalStateException("Invalid CIO completion owner"));
            return false;
        }
        final CIOThread owner = shards[shardIndex];
        if (owner == null || !owner.running) {
            finish.accept(new IllegalStateException("CIO completion owner unavailable"));
            return false;
        }
        final TaskHandle handle = new TaskHandle(() -> finish.accept(
                new IllegalStateException("CIO owner completion cancelled")));
        final WheelTask task = new WheelTask() {
            @Override public void run() {
                if (resolved.get()) return;
                try {
                    if (handle.isCancelled() || !owner.running || currentShardIndex() != owner.idx)
                        throw new IllegalStateException("Stale CIO owner completion");
                    action.run();
                    finish.accept(null);
                } catch (Throwable failure) { finish.accept(failure); }
                finally { handle.complete(); }
            }
            @Override public boolean isCancelled() { return handle.isCancelled(); }
        };
        if (delayMs == 0L && currentShardIndex() == owner.idx) {
            task.run();
            return true;
        }
        if (!owner.admitTimer(TimerOp.RAW_TIMER, 0, Math.max(1L, delayMs), task, handle, null)) {
            handle.cancel();
            return false;
        }
        return !handle.isCancelled();
    }

    public interface PacketTask extends Runnable {
        void cancel();
    }

    public boolean enqueuePacketImmediate(int shardIndex, PacketTask packetTask) {
        if (packetTask == null || shardIndex < 0 || shardIndex >= shardCount)
            return false;
        final CIOThread owner = shards[shardIndex];
        if (owner == null) return false;
        synchronized (owner) {
            if (!owner.running || !owner.packetIngress.offer(packetTask)) return false;
        }
        owner.signalWork(true);
        return true;
    }

    public void completeWorldMutation(CWorld expectedWorld, Runnable action,
            Consumer<Throwable> completion) {
        Objects.requireNonNull(completion, "completion");
        if (expectedWorld == null || expectedWorld != CWorld.getInstance() || action == null) {
            completion.accept(new IllegalStateException("Stale world completion"));
            return;
        }
        completeOnShard(0, () -> {
            if (expectedWorld != CWorld.getInstance())
                throw new IllegalStateException("World replaced before committed replay");
            action.run();
        }, completion);
    }

    public boolean completeSession(CUserSocket client, Runnable action) {
        return completeSession(client, action, failure -> {
            if (failure != null) LOGGER.log(Level.WARNING, "CIO session completion failed", failure);
        });
    }

    public boolean completeSession(CUserSocket client, Runnable action,
            Consumer<Throwable> completion) {
        return completeSession(client, 0L, action, completion);
    }

    public boolean completeSession(CUserSocket client, long delayMs, Runnable action,
            Consumer<Throwable> completion) {
        Objects.requireNonNull(completion, "completion");
        if (client == null || action == null || !client.isConnected()) {
            completion.accept(new IllegalStateException("Session completion unavailable"));
            return false;
        }
        final int shardIndex = client.affinityShard();
        final var account = client.getAccount();
        final var actor = client.getActiveChar();
        final int stamp = actor == null ? 0 : actor.getSessionStamp();
        final var state = client.getConnectionState();
        final CWorld world = CWorld.getInstance();
        return completeOnShard(shardIndex, delayMs, () -> {
            synchronized (client) {
                if (world != CWorld.getInstance() || !client.isConnected() || client.getAccount() != account
                        || client.getActiveChar() != actor || client.getConnectionState() != state
                        || (actor != null && (actor.getSessionStamp() != stamp || actor.getNetConnection() != client)))
                    throw new IllegalStateException("Stale session owner completion");
                action.run();
            }
        }, completion);
    }

	public static int currentShardIndex() {
		return CIOShardContext.currentShardIndex();
	}

    public boolean scheduleEquipmentTick(User pc, int expectedSession,
            CEquipmentTimer timer, long generation, long delayMs) {
        try {
            if (pc.getSessionStamp() != expectedSession) return false;
            final CIOThread owner = shardOf(pc);
            if (owner == null) return false;
            synchronized (owner) {
                return owner.running && pc.getSessionStamp() == expectedSession
                        && owner.threadLocalTimer.scheduleEquipmentTick(delayMs, timer, generation);
            }
        } catch (RuntimeException failure) {
            LOGGER.log(Level.SEVERE, "Timed equipment tick admission failed: pcId=" + pc.getId(), failure);
            return false;
        }
    }

    public boolean hasEquipmentTickOwner(User pc, int expectedSession) {
        final CIOThread owner = shardOf(pc);
        return owner != null && owner.running && pc.getSessionStamp() == expectedSession;
    }

    public boolean postPoisonOnOwner(PoisonEffect poison) {
        if (poison == null || poison.isCancelled()) return false;
        final CCreature target = poison.target();
        if (target instanceof User pc) {
            final CCreatureController controller = pc.getCreatureController();
            return controller != null && controller.actor() == pc
                    && controller.AddExecutableWheelTask(poison);
        }
        if (target instanceof CNPC npc) {
            if (npc.isDestroyed()) return false;
            final CNPCServer server = CNPCServer.getInstance();
            if (server.isOwnerThread(npc)) {
                poison.runOnNpc(npc);
                return true;
            }
            return server.postNpcWheelTask(npc, poison);
        }
        poison.onOwner();
        return true;
    }

    public boolean schedulePoisonTick(PoisonEffect poison, long delayMs) {
        if (poison == null || poison.isCancelled()) return false;
        final CCreature target = poison.target();
        final CIOThread owner = characterOwner(target);
        if (owner == null || !owner.running) return false;
        final long boundedDelay = Math.max(1L, delayMs);
        if (owner.isExecutionThread()) {
            owner.onRawSchedule(boundedDelay, poison, null);
            return true;
        }
        return owner.admitTimer(TimerOp.RAW_TIMER, 0, boundedDelay,
                poison, null, null);
    }

    public boolean postCharacterEffectOnOwner(CCreature target, WheelTask task) {
        if (target == null || task == null || task.isCancelled()) return false;
        if (target instanceof User pc) {
            final CCreatureController controller = pc.getCreatureController();
            return controller != null && controller.actor() == pc
                    && controller.AddExecutableWheelTask(task);
        }
        if (target instanceof CNPC npc) {
            if (npc.isDestroyed()) return false;
            final CNPCServer server = CNPCServer.getInstance();
            if (server.isOwnerThread(npc)) {
                task.runOnNpc(npc);
                return true;
            }
            return server.postNpcWheelTask(npc, task);
        }
        return false;
    }

    public boolean scheduleCharacterEffectTick(CCreature target, WheelTask task, long delayMs) {
        if (target == null || task == null || task.isCancelled()) return false;
        final CIOThread owner = characterOwner(target);
        if (owner == null || !owner.running) return false;
        final long boundedDelay = Math.max(1L, delayMs);
        if (owner.isExecutionThread()) {
            owner.onRawSchedule(boundedDelay, task, null);
            return true;
        }
        return owner.admitTimer(TimerOp.RAW_TIMER, 0, boundedDelay, task, null, null);
    }

    public boolean schedulePartyAura(User target, WheelTask task, long delayMs) {
        if (target == null || task == null || task.isCancelled() || delayMs <= 0L) return false;
        final CIOThread owner = shardOf(target);
        return owner != null && owner.threadLocalTimer.schedulePartyAura(delayMs, task);
    }

    public boolean scheduleServerTimer(WheelTask task, long delayMs) {
        return scheduleServerTimer(0, task, delayMs);
    }

    boolean scheduleServerTimer(int shardIndex, WheelTask task, long delayMs) {
        if (task == null || task.isCancelled() || delayMs <= 0L) return false;
        final CIOThread owner = shards[shardIndex];
        return owner.running && owner.admitTimer(TimerOp.RAW_TIMER, 0, delayMs,
                task, null, null);
    }

    public boolean scheduleVioletBoy(User pc, int session, int shard,
            long delayMs, long phaseDeadlineMs) {
        if (pc == null || pc.getSessionStamp() != session || delayMs <= 0L
                || shard < 0 || shard >= shardCount) return false;
        return shards[shard].threadLocalTimer.scheduleVioletBoy(delayMs, pc, session, phaseDeadlineMs);
    }

    public boolean scheduleObserver(User pc, int session, int generation, long delayMs) {
        final CIOThread owner = shardOf(pc);
        if (owner == null || delayMs <= 0L || !pc.ObserverTimerCurrent(session, generation)) return false;
        final long smartId = CWorld.getInstance().smartIdOf(pc);
        return smartId != 0L && owner.threadLocalTimer.scheduleObserver(delayMs, smartId, session, generation);
    }

    void cancelDistantServerTimer(int shardIndex, CServerTimer timer) {
        shards[shardIndex].threadLocalTimer.cancelDistant(timer);
    }

    public boolean scheduleNetworkTimeout(int shardIndex, WheelTask task, long delayMs) {
        if (task == null || delayMs <= 0L || shardIndex < 0
                || shardIndex >= networkShardCount || shardIndex >= shardCount) return false;
        return shards[shardIndex].admitTimer(TimerOp.RAW_TIMER, 0, delayMs,
                0, 0, 0, task, null, null);
    }

	public void wakeShard(int shardIndex) {
		if (shardIndex < 0 || shardIndex >= shardCount) {
			return;
		}
		shards[shardIndex].signalWork(false);
	}

	public synchronized int bindNetworkIngress(
			CIOConfig config) {

		if (config == null) {
			throw new NullPointerException("config");
		}

		final int requestedCount =
				resolveNetworkShardCount(
						Runtime.getRuntime().availableProcessors(),
						config.packetExecutorShardCount,
						config.packetExecutorMaxShards);

		final int count =
				Math.min(
						requestedCount,
						shardCount);

		if (requestedCount != count) {
			LOGGER.fine(
					"[CIOThreadCallback] network shard request capped by owner count: requested="
							+ requestedCount
							+ ", owners="
							+ shardCount
							+ ", actual="
							+ count);
		}

		final int capacity =
				normalizeIngressCapacity(
						config.packetExecutorRingSize);

		final int previousCount =
				networkShardCount;

		if (previousCount != 0) {
			if (previousCount != count
					|| networkIngressCapacity != capacity) {

				throw new IllegalStateException(
						"network ingress already bound: oldCount="
								+ previousCount
								+ ", newCount="
								+ count
								+ ", oldCapacity="
								+ networkIngressCapacity
								+ ", newCapacity="
								+ capacity);
			}

			return previousCount;
		}

		for (int i = 0; i < count; i++) {
			shards[i].bindInbound(
					capacity);
		}

		networkIngressCapacity =
				capacity;

		networkShardCount =
				count;

		LOGGER.fine(
				"[CIOThreadCallback] network ingress bound shards="
						+ count
						+ ", slots/shard="
						+ capacity);

		return count;
	}

    public synchronized void attachSelectors(List<CSelectorTransport.OwnerDriver> drivers) {
        drivers = List.copyOf(drivers);
        if (drivers.size() != networkShardCount || drivers.isEmpty())
            throw new IllegalArgumentException("Selector count must match the network shard count");
        for (int i = 0; i < drivers.size(); i++) {
            CIOThread shard = shards[i];
            CSelectorTransport.OwnerDriver existing = shard.selectorDriver;
            if (!shard.running || existing != null && existing.active())
                throw new IllegalStateException("Selector owner unavailable on shard " + i);
        }
        final int cores = Runtime.getRuntime().availableProcessors();
        final boolean useSharedTurns = SHARED_PACKET_WORKERS && cores > 1 && drivers.size() > 1;
        if (useSharedTurns) {
            for (CSelectorTransport.OwnerDriver driver : drivers) driver.enableSharedTurns();
            if (sharedPacketWorkers == null) {
                final int workerCount = Math.min(drivers.size(), resolveShardCount(cores));
                sharedPacketWorkers = new CIOSharedPacketWorkers(workerCount, drivers.size());
            }
        }
        for (int i = 0; i < drivers.size(); i++) {
            CIOThread shard = shards[i];
            shard.sharedWorkers = useSharedTurns ? sharedPacketWorkers : null;
            shard.selectorDriver = drivers.get(i);
            shard.signalWork(false);
        }
    }

    public int sharedPacketWorkerCount() {
        CIOSharedPacketWorkers workers = sharedPacketWorkers;
        return workers == null ? 0 : workers.size();
    }

	private static int resolveNetworkShardCount(
			int cores,
			int configuredShardCount,
			int maxShards) {

		if (maxShards <= 0) {
			throw new IllegalArgumentException(
					"packetExecutorMaxShards <= 0");
		}

		int count;

		if (configuredShardCount > 0) {
			count =
					Math.min(
							configuredShardCount,
							maxShards);

		} else {
			count = Math.min(logicalShardCount(cores), maxShards);
		}

		if (Integer.bitCount(count) != 1) {
			count =
					Integer.highestOneBit(
							Math.max(
									1,
									count - 1))
							<< 1;
		}

		return Math.min(
				Math.max(
						count,
						1),
				maxShards);
	}

	private static int normalizeIngressCapacity(
			int requested) {

		int capacity =
				Math.max(
						requested,
						CIOConfig.MAX_PACKETS_PER_COMPLETION);

		if (Integer.bitCount(capacity) == 1) {
			return capacity;
		}

		final int highest =
				Integer.highestOneBit(
						capacity - 1);

		if (highest >= (1 << 29)) {
			return 1 << 30;
		}

		return highest << 1;
	}

	private int affinityShardIndex(User pc) {
		if (pc == null) return -1;
		final CUserSocket client = pc.getNetConnection();
		if (client == null) return -1;
		final int shard = client.affinityShard();

		if (shard < 0 || shard >= shardCount) {
			throw new IllegalStateException(
					"CIOThread/network shard mismatch: affinity="
							+ shard
							+ ", CIOThreadCount="
							+ shardCount
							+ ", pcId="
							+ pc.getId());
		}

		return shard;
	}

	CIOThread shardOf(User pc) {
		final int shard = affinityShardIndex(pc);
		return shard < 0 ? null : shards[shard];
	}

	public int ownerShardIndex(User pc) {
		return affinityShardIndex(pc);
	}

	public boolean canStartReportReuse(int shard) {
		return shard >= 0 && shard < shardCount && shards[shard].running
				&& CServerTimer.ownerSignalAdmissionAvailable();
	}

	public boolean reportReuseReady(int shard, long deadlineNs) {
		final CIOThread owner = shards[shard];
		return !owner.running || owner.lastWheelAtMs * 1_000_000L - deadlineNs >= 0L;
	}

	public void registerPc(User pc) {
		if (pc == null) {
			return;
		}

		final CIOThread shard = shardOf(pc);
		if (shard == null) {
			return;
		}

		shard.admitTimer(
						TimerOp.TIMER_SESSION_BIND,
						pc.getId(),
						0L,
						pc.getSessionStamp(), 0, 0,
						pc, null, null);
	}

	public void unregisterPc(User pc) {
		if (pc == null) {
			return;
		}

		final int session = pc.getSessionStamp();
		if (pc.IsObserving()) pc.CancelObserverDeadline(session);
		final CIOThread shard = shardOf(pc);

		if (shard != null) {
			shard.admitTimer(
							TimerOp.TIMER_SESSION_UNBIND,
							pc.getId(),
							0L,
							session, 0, 0,
							pc, null, null);
			return;
		}

		for (int i = 0; i < shardCount; i++) {
			shards[i].admitTimer(
							TimerOp.TIMER_SESSION_UNBIND,
							pc.getId(),
							0L,
							session, 0, 0,
							pc, null, null);
		}
	}

    private boolean enqueuePcWheelSchedule(CIOThread owner, User pc,
            long delayMs, WheelTask task, TaskHandle handle, SlotKind kind) {
        if (owner == null || pc == null || handle == null || task == null || delayMs <= 0L) {
            if (handle != null) handle.cancel();
            return false;
        }
        final int session = pc.getSessionStamp();
        final long smartId = CWorld.getInstance().smartIdOf(pc);
        if (smartId == 0L || pc.getSessionStamp() != session
                || shardOf(pc) != owner
                || (task instanceof InvisDelayTask && ((InvisDelayTask) task).stamp != session)) {
            handle.cancel();
            return false;
        }
        if (!owner.admitTimer(TimerOp.SCHED, pc.getId(), delayMs,
                session, (int) (smartId >>> 32), (int) smartId,
                task, handle, kind)) {
            handle.cancel();
            return false;
        }
        return !handle.isCancelled();
    }

    private void stopPcWheelTask(CIOThread owner, User pc, int commandType) {
        if (owner == null || pc == null) return;
        owner.admitTimer(commandType, pc.getId(), 0L,
                pc.getSessionStamp(), 0, 0, pc, null, null);
    }

	public Handle scheduleInvisDelay(
			int pcObjId,
			int sessionStamp,
			long delayMs) {

		if (pcObjId <= 0 || delayMs <= 0L) {
			return null;
		}

		final Object current = CWorld.getInstance().findObject(pcObjId);
		if (!(current instanceof User)) {
			return null;
		}

		final User pc = (User) current;
        if (pc.getSessionStamp() != sessionStamp) return null;
		final long smartId = CWorld.getInstance().smartIdOf(pc);
		if (smartId == 0L) {
			return null;
		}

		final CIOThread shard = shardOf(pc);
		if (shard == null) {
			return null;
		}

		final TaskHandle h = new TaskHandle();

		if (!enqueuePcWheelSchedule(shard, pc, delayMs, new InvisDelayTask(
								pcObjId,
								smartId,
								sessionStamp,
								h), h, SlotKind.INVIS_DELAY)) {
			h.cancel();
			return null;
		}
		return h;
	}

	public Handle startFishing(User pc) {
		if (pc == null || pc.getId() <= 0 || !pc.isFishing()) {
			return null;
		}

		final CIOThread shard = shardOf(pc);
		if (shard == null) {
			return null;
		}

		final long delayMs =
				CFishingController.nextDelayMs(pc, CFishingController.nowMillis());

		if (delayMs <= 0L) {
			return null;
		}

		final TaskHandle h = new TaskHandle();
		final FishingTask task =
				new FishingTask(pc, h, shard);

        if (!enqueuePcWheelSchedule(shard, pc, delayMs, task, h, SlotKind.FISHING) || h.isCancelled()) return null;
        return h;
	}

	public void stopFishing(User pc) {
		if (pc == null) {
			return;
		}

		final CIOThread shard = shardOf(pc);
		if (shard == null) {
			return;
		}

        stopPcWheelTask(shard, pc, TimerOp.STOP_FISHING);
	}

	public Handle startHpBar(User pc) {
		if (pc == null || !pc.hasSkillEffect(CSkillId.GMSTATUS_HPBAR)) {
			return null;
		}

		final CIOThread shard = shardOf(pc);
		if (shard == null) {
			return null;
		}

		final long smartId = CWorld.getInstance().smartIdOf(pc);
		if (smartId == 0L) {
			return null;
		}

		final TaskHandle h = new TaskHandle();
		final HpBarTask task =
				new HpBarTask(
                        pc.getId(),
                        smartId,
                        pc.getSessionStamp(),
                        HP_BAR_MS,
						h,
						shard);

		if (!enqueuePcWheelSchedule(shard, pc, HP_BAR_MS, task, h, SlotKind.HP_BAR)) return null;

		return h;
	}

	public void stopHpBar(User pc) {
		if (pc == null) {
			return;
		}

		final CIOThread shard = shardOf(pc);
		if (shard == null) {
			return;
		}

		stopPcWheelTask(shard, pc, TimerOp.STOP_HP_BAR);
	}

	private static final class TimerOp {
		static final int TIMER_SESSION_BIND = 1;
		static final int TIMER_SESSION_UNBIND = 2;
		static final int SCHED = 3;
		static final int STOP_HP_BAR = 5;
		static final int RAW_TIMER = 6;
		static final int STOP_FISHING = 9;

		static final int ACTION_TIMER = 12;
		static final int ITEM_TIMER = 13;
		static final int NPC_MAKER_TIMER = 14;
		static final int CHARACTER_SKILL_HEARTBEAT = 16;
		static final int NPC_TIMER = 18;
		static final int PC_TELEPORT_TIMER = 20;
        static final int PC_TIMER_COMPLETE = 21;

		private TimerOp() {
		}
	}

	private static final byte SKILL_OP_SET = 1;
	private static final byte SKILL_OP_REMOVE_STOP = 2;
	private static final byte SKILL_OP_REMOVE_KILL = 3;
	private static final byte SKILL_OP_CLEAR = 4;
    private static final byte SKILL_OP_PUMP_START = 7;
    private static final byte SKILL_OP_SUPPORT_ADVANCE = 8;
    private static final byte SKILL_OP_ELEMENTAL_FALL_DOWN = 9;
    private static final byte SKILL_OP_NPC_BERSERKERS = 10;
    private static final byte SKILL_OP_COMA_REWARD = 11;
    private static final byte SKILL_OP_FINISH_WARD_CLAIM = 12;
    public static final byte SKILL_OP_DISPEL = 13;
    private static final byte SKILL_OP_REPLACE = 6;
	private static final byte SKILL_OP_ARM = 5;

	public interface WheelTask {
		void run();
		boolean isCancelled();
        default void runOnController(User pc) { run(); }
        default void runOnNpc(CNPC npc) { run(); }
	}

    public interface NetworkTimeoutTask extends WheelTask {}

    public interface RetainedWheelTask extends WheelTask {
        void retainWheelReference();
        void releaseWheelReference();
    }

    private static void finishPcWheelTask(CIOThread owner, WheelTask task,
            int mode, long delayMs) {
        owner.admitTimer(TimerOp.PC_TIMER_COMPLETE,
                0, delayMs, mode, 0, 0, task, null, null);
    }

	private static final class UserTimerTask implements WheelTask {
		private static final long GAME_TIME_SYNC_SECONDS = 300L;
		private static final long SAVE_RETRY_MIN_NS = TimeUnit.SECONDS.toNanos(2L);
		private static final long SAVE_RETRY_MAX_NS = TimeUnit.SECONDS.toNanos(60L);
		final User actor;
		final int pcId;
		final int sessionStamp;
		final TaskHandle h;
		final CIOThread owner;
		final long charSaveIntervalNs;
		final long invSaveIntervalNs;
		private final Runnable saveWork;
		volatile long nextCharSaveNs;
		volatile long nextInvSaveNs;
		private volatile boolean savePending;
		private long lastGameTimeBucket = Long.MIN_VALUE;
		private final long premiumRewardIntervalNs;
		private long nextPremiumRewardNs;
		private long nextTamCheckNs;
		private final long tamRewardIntervalNs = TimeUnit.MINUTES.toNanos(Math.max(30L, (long) Config.Tam_Time));
		int charSaveFailures;
		int invSaveFailures;

		UserTimerTask(User actor, TaskHandle h, CIOThread owner) {
			this.actor = actor;
			this.pcId = actor.getId();
			this.sessionStamp = actor.getSessionStamp();
			this.h = h;
			this.owner = owner;
			final int charSeconds = Config.AUTOSAVE_INTERVAL;
			final int invSeconds = Config.AUTOSAVE_INTERVAL_INVENTORY;
			charSaveIntervalNs = charSeconds > 0 ? TimeUnit.SECONDS.toNanos(charSeconds) : 0L;
			invSaveIntervalNs = invSeconds > 0 ? TimeUnit.SECONDS.toNanos(invSeconds) : 0L;
			final long now = System.nanoTime();
			premiumRewardIntervalNs = Config.깃털지급 && Config.FEATHERTIME > 0
					? TimeUnit.MINUTES.toNanos((long) Config.FEATHERTIME) : 0L;
			if (premiumRewardIntervalNs > 0L) nextPremiumRewardNs = now + premiumRewardIntervalNs;
			nextTamCheckNs = now;
			if (charSaveIntervalNs > 0L)
				nextCharSaveNs = now + charSaveIntervalNs + saveJitterNs(charSaveIntervalNs);
			if (invSaveIntervalNs > 0L)
				nextInvSaveNs = now + invSaveIntervalNs + saveJitterNs(invSaveIntervalNs);
			saveWork = this::saveOnWorker;
		}

		private static long saveJitterNs(long intervalNs) {
			return GameRandom.nextLong(
					Math.max(TimeUnit.SECONDS.toNanos(1L), intervalNs / 10L));
		}

		private static long saveRetryNs(int failures) {
			return Math.min(SAVE_RETRY_MAX_NS,
					SAVE_RETRY_MIN_NS << Math.min(10, Math.max(0, failures - 1)));
		}

		private boolean activeSession(User pc) {
			return !h.isCancelled() && pc.getSessionStamp() == sessionStamp
					&& !pc.isLogoutStarted();
		}

		private void requestSaveIfDue(User pc) {
			if (!activeSession(pc) || savePending) return;
			final long now = System.nanoTime();
			final boolean charDue = charSaveIntervalNs > 0L && now - nextCharSaveNs >= 0L;
			final boolean invDue = invSaveIntervalNs > 0L && now - nextInvSaveNs >= 0L;
			if (!charDue && !invDue) return;
			savePending = true;
			try {
				CCharacterSaveService.capture(saveWork);
			} catch (RuntimeException failure) {
				savePending = false;
				if (charDue) nextCharSaveNs = now + SAVE_RETRY_MIN_NS;
				if (invDue) nextInvSaveNs = now + SAVE_RETRY_MIN_NS;
				LOGGER.log(Level.WARNING, "User timer save admission failed: " + pc.getId(), failure);
			}
		}

		private void retryCharacterSave() {
			charSaveFailures = Math.min(31, charSaveFailures + 1);
			nextCharSaveNs = System.nanoTime() + saveRetryNs(charSaveFailures);
		}

		private void retryInventorySave() {
			invSaveFailures = Math.min(31, invSaveFailures + 1);
			nextInvSaveNs = System.nanoTime() + saveRetryNs(invSaveFailures);
		}

		private void saveOnWorker() {
			try {
				final User pc = actor;
				if (!activeSession(pc)) return;
				synchronized (pc.autoSaveLifecycleLock()) {
					if (!activeSession(pc)) return;
					if (charSaveIntervalNs > 0L && System.nanoTime() - nextCharSaveNs >= 0L) {
						try {
							if (pc.saveIfReady()) {
								charSaveFailures = 0;
								nextCharSaveNs = System.nanoTime() + charSaveIntervalNs
										+ saveJitterNs(charSaveIntervalNs);
							} else {
								retryCharacterSave();
							}
						} catch (Throwable failure) {
							retryCharacterSave();
							LOGGER.log(Level.WARNING, "Char save failed: " + pc.getName(), failure);
						}
					}
					if (!activeSession(pc)) return;
					if (invSaveIntervalNs > 0L && System.nanoTime() - nextInvSaveNs >= 0L) {
						try {
							if (pc.saveInventoryIfReady()) {
								invSaveFailures = 0;
								nextInvSaveNs = System.nanoTime() + invSaveIntervalNs
										+ saveJitterNs(invSaveIntervalNs);
							} else {
								retryInventorySave();
							}
						} catch (Throwable failure) {
							retryInventorySave();
							LOGGER.log(Level.WARNING, "Inv save failed: " + pc.getName(), failure);
						}
					}
				}
			} finally {
				savePending = false;
			}
		}

		@Override
		public void run() {
			try {
				owner.dispatchPcWheelTask(this, actor, h, sessionStamp);
			} finally {
				if (activeSession(actor)) actor.RetryOutstandingLevelGifts();
			}
		}

		private void syncGameTimeIfDue(User pc) {
			if (!activeSession(pc) || pc.is무인상점() || pc.getNetConnection() == null) return;
			try {
				final long serverTime = CGameTime.getTime();
				final long bucket = serverTime / GAME_TIME_SYNC_SECONDS;
				if (bucket != lastGameTimeBucket && SC_GameTime.send(pc, serverTime))
					lastGameTimeBucket = bucket;
			} catch (RuntimeException failure) {
				LOGGER.log(Level.WARNING, "User game-time sync failed: " + pc.getId(), failure);
			}
		}

		private void rewardPremiumIfDue(User pc) {
			if (premiumRewardIntervalNs <= 0L || !activeSession(pc)) return;
			final long now = System.nanoTime();
			if (now - nextPremiumRewardNs < 0L) return;
			nextPremiumRewardNs = now + premiumRewardIntervalNs;
			final CUserSocket session = pc.getNetConnection();
			if (session == null || pc.is무인상점() || pc.isDead() || pc.getCurrentHp() == 0
					|| pc.isPrivateShop() || pc.isNoPlayerCK() || pc.isNoPlayerck2()
					|| !pc.isItemTransferSession(session, sessionStamp)) return;
			final var inventory = pc.getInventory();
			if (inventory == null) return;
			if (!inventory.tryBeginEquipmentChange()) {
				nextPremiumRewardNs = now + Math.min(premiumRewardIntervalNs, TimeUnit.SECONDS.toNanos(1L));
				return;
			}
			try {
				if (!activeSession(pc) || pc.is무인상점() || pc.isPrivateShop()
						|| pc.isDead() || pc.getCurrentHp() == 0 || pc.isNoPlayerCK() || pc.isNoPlayerck2()
						|| !pc.isItemTransferSession(session, sessionStamp)) return;
				final int base = Config.FEATHER_NUM;
				int bonus = 0;
				final CPledge clan = CWorld.getInstance().getClan(pc.getClanid());
				if (clan != null) {
					if (clan.getCastleId() != 0) bonus = Config.FEATHER_NUM2;
					else if (pc.getClanid() != 0) bonus = Config.FEATHER_NUM1;
				}
				final long count = (long) base + bonus;
				final var template = CObjectDB.GetItem(Config.깃털번호);
				if (template == null || count <= 0L || count > Integer.MAX_VALUE
						|| (count != 1L && !template.isStackable())) return;
				final CItem stored = inventory.CreateOrAddItem(Config.깃털번호, (int) count);
				if (stored != null) {
					final String amount = clan == null || (clan.getCastleId() == 0 && pc.getClanid() == 0)
							? Integer.toString(base) : base + "+" + bonus;
					SC_SystemMessage.send(pc, stored.getName() + "(" + amount + ")개를 얻었습니다.");
				}
			} catch (RuntimeException failure) {
				LOGGER.log(Level.WARNING, "User premium reward failed: " + pc.getId(), failure);
			} finally {
				nextPremiumRewardNs = System.nanoTime() + premiumRewardIntervalNs;
				inventory.endEquipmentChange();
			}
		}

        private void rewardTamIfDue(User pc) {
            final long now = System.nanoTime();
            if (now - nextTamCheckNs < 0L) return;
            nextTamCheckNs = now + TimeUnit.MINUTES.toNanos(1L);
            if (!activeSession(pc) || pc.is무인상점() || pc.isDead() || pc.isPrivateShop()
                    || pc.isNoPlayerCK() || pc.isNoPlayerck2()) return;
            final CUserSocket session = pc.getNetConnection();
            if (!pc.isItemTransferSession(session, sessionStamp)) return;
            final Account account = session.getAccount();
            if (account == null || account.getAccountId() <= 0) return;
            try {
                final int rings = account.getTamActiveCountForTimer();
                if (rings <= 0) return;
                final long amount = (long) Config.탐갯수 * rings;
                if (amount <= 0L || amount > Integer.MAX_VALUE) return;
                synchronized (account) {
                    if (!activeSession(pc) || pc.is무인상점() || pc.isDead() || pc.isPrivateShop()
                            || pc.isNoPlayerCK() || pc.isNoPlayerck2()
                            || !pc.isItemTransferSession(session, sessionStamp)
                            || !account.AddTimedTamPoint((int) amount, now, tamRewardIntervalNs)) return;
                }
                SC_SystemMessage.send(pc, "[성장의 고리] " + rings + "단계 : Tam포인트(" + amount + ") 획득");
                SC_NewCreateItem.sendTamPoint(pc, session);
            } catch (RuntimeException failure) {
                LOGGER.log(Level.WARNING, "User TAM timer failed: " + pc.getId(), failure);
            }
        }

		private void TimerExpired(User pc) {
			BossTeleportInvites.expirePending(pc);
			try {
				try {
					pc.getRegenController().TimerExpired();
				} finally {
					pc.einhasadHeartbeatFromController();
				}
			} finally {
				try {
					syncGameTimeIfDue(pc);
					rewardPremiumIfDue(pc);
					rewardTamIfDue(pc);
                    final var monsterBook = pc.GetMonsterBook();
                    if (monsterBook != null) {
                        try {
                            monsterBook.MergeMonsterBook(pc);
                        } catch (RuntimeException failure) {
                            LOGGER.log(Level.WARNING, "Monster book merge failed: " + pc.getId(), failure);
                        }
                    }
				} finally {
					requestSaveIfDue(pc);
				}
			}
		}

		@Override public void runOnController(User pc) {
			if (h.isCancelled() || pc != actor || pc.getSessionStamp() != sessionStamp) return;
			try {
                pc.getEquipment().RefreshSetDefinitionsFromOwner();
                try {
                    TimerExpired(pc);
                } finally {
                    CSkillEffect_p_aura.AuraSkillBySkill(pc);
                }
                pc.RetryVitalPublication();
                pc.RetryBuilderParameterSave();
                pc.retryDungeonTime();
			} finally {
				finishPcWheelTask(owner, this, 1, USER_TIMER_TICK_MS);
			}
		}

		@Override public boolean isCancelled() {
			return h.isCancelled();
		}
	}

	private static final class InvisDelayTask implements WheelTask {
		final int pcId; final long smartId; final int stamp; final TaskHandle h;
		InvisDelayTask(int pcId, long smartId, int stamp, TaskHandle h) { this.pcId = pcId; this.smartId = smartId; this.stamp = stamp; this.h = h; }
		@Override public void run() {
            if (h.isCancelled()) return;
            final Object live = CWorld.getInstance().findObjectBySmartId(smartId);
            if (!(live instanceof User)) { h.cancel(); return; }
            final User pc = (User) live;
            final CIOThread owner = CIOThreadCallback.getInstance().shardOf(pc);
            if (owner != null) owner.dispatchPcWheelTask(this, pc, h, stamp);
            else h.cancel();
        }

        @Override public void runOnController(User pc) {
            if (!h.isCancelled() && pc.getId() == pcId && pc.getSessionStamp() == stamp
                    && CWorld.getInstance().findObjectBySmartId(smartId) == pc) {
                try { pc.clearInvisDelay() ; } catch (Throwable failure) {
                    LOGGER.log(Level.SEVERE, "PC one-shot timer failed", failure);
                }
            }
        }
		@Override public boolean isCancelled() { return h.isCancelled(); }
	}

	private static final class FishingTask implements WheelTask {
		final User actor;
		final int pcId;
        final int sessionStamp;
        final long generation;
		final TaskHandle h;
		final CIOThread owner;

		FishingTask(
				User actor,
				TaskHandle h,
				CIOThread owner) {

			this.actor = actor;
			this.pcId = actor.getId();
            this.sessionStamp = actor.getSessionStamp();
            this.generation = actor.getFishingGeneration();
			this.h = h;
			this.owner = owner;
		}

		@Override
		public void run() {
            owner.dispatchPcWheelTask(this, actor, h, sessionStamp);
        }

        @Override public void runOnController(User pc) {
            if (h.isCancelled() || pc != actor || pc.getSessionStamp() != sessionStamp
                    || !pc.isFishing() || pc.getFishingGeneration() != generation) {
                h.cancel(); finishPcWheelTask(owner, this, 5, 0L); return;
            }
            long nextDelay = -1L;
            try {
                nextDelay = CFishingController.getInstance().TimerExpired(pc, CFishingController.nowMillis());
            } catch (Throwable t) {
                LOGGER.log(Level.WARNING, "Fishing tick failed", t);
                if (pc.isFishing()) nextDelay = 1000L;
            } finally {
                if (!pc.isFishing() || pc.getFishingGeneration() != generation || nextDelay <= 0L) h.cancel();
                finishPcWheelTask(owner, this, 5, h.isCancelled() ? 0L : nextDelay);
            }
        }

		@Override
		public boolean isCancelled() {
			return h.isCancelled();
		}
	}

	private static final class HpBarTask implements WheelTask {
		final int pcId;
        final int sessionStamp;
		final long smartId;
		final long periodMs;
		final TaskHandle h;
		final CIOThread owner;

		HpBarTask(
				int pcId,
				            long smartId,
            int sessionStamp,
            long periodMs,
				TaskHandle h,
				CIOThread owner) {

			this.pcId = pcId;
            this.smartId = smartId;
            this.sessionStamp = sessionStamp;
			this.periodMs = periodMs;
			this.h = h;
			this.owner = owner;
		}

		@Override
		public void run() {
            final Object live = CWorld.getInstance().findObjectBySmartId(smartId);
            owner.dispatchPcWheelTask(this, live instanceof User ? (User) live : null,
                    h, sessionStamp);
        }

        @Override public void runOnController(User pc) {
            if (h.isCancelled() || pc.getSessionStamp() != sessionStamp
                    || CWorld.getInstance().findObjectBySmartId(smartId) != pc
                    || !pc.hasSkillEffect(CSkillId.GMSTATUS_HPBAR)) {
                h.cancel(); finishPcWheelTask(owner, this, 6, 0L); return;
            }
            try {
                pc.updateHpBar();
            } catch (Throwable t) {
                LOGGER.log(Level.WARNING, "HpBar tick failed", t);
            } finally {
                if (!pc.hasSkillEffect(CSkillId.GMSTATUS_HPBAR)) h.cancel();
                finishPcWheelTask(owner, this, 6, h.isCancelled() ? 0L : periodMs);
            }
        }

		@Override
		public boolean isCancelled() {
			return h.isCancelled();
		}
	}

	private enum SlotKind { INVIS_DELAY, FISHING, HP_BAR, GENERIC }

	static final class CIOThread implements Runnable {
        private static final int MAX_SHARED_PASSES = 4;
        private static final long MAX_SHARED_TURN_NANOS = 1_000_000L;

        private static final VarHandle WAKE_GATE, SELECTOR_DRIVER;
        static {
            try {
                final var lookup = MethodHandles.lookup();
                WAKE_GATE = lookup.findVarHandle(CIOThread.class, "wakeGate", int.class);
                SELECTOR_DRIVER = lookup.findVarHandle(CIOThread.class, "selectorDriver", CSelectorTransport.OwnerDriver.class);
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }
        private volatile int wakeGate;
        private volatile CSelectorTransport.OwnerDriver selectorDriver;
        private volatile CIOSharedPacketWorkers sharedWorkers;
        private volatile Thread sharedTurnThread;
        private final Object sharedTurnMonitor = new Object();
        private final Runnable sharedTurnBatch = this::runSharedBatch;
        private CSelectorTransport.OwnerDriver sharedTurnDriver;
        private CIOSharedPacketWorkers sharedTurnWorkers;
        private long turnSleepMs;
        private boolean turnBacklog;
        private boolean turnFailed;

        boolean isExecutionThread() {
            final Thread current = Thread.currentThread();
            return current == thread || current == sharedTurnThread;
        }

        void signalWork(boolean inbound) {
            final Thread target = thread;
            if (target == null) return;
            if (isExecutionThread()) {
                WAKE_GATE.setVolatile(this, 1);
                return;
            }
            if (wakeGate == 1) return;
            final int previous = (int) WAKE_GATE.getAndSet(this, 1);
            if (previous == 2) {
                CSelectorTransport.OwnerDriver driver = selectorDriver;
                if (driver != null && driver.active()) driver.wakeup();
                LockSupport.unpark(target);
            }
        }

        private boolean preparePark() {
            if (WAKE_GATE.compareAndSet(this, 0, 2)) return true;
            WAKE_GATE.compareAndSet(this, 1, 0);
            return false;
        }

        private void finishPark() {
            WAKE_GATE.compareAndSet(this, 2, 0);
        }

        private boolean executeSharedTurn(CIOSharedPacketWorkers workers,
                CSelectorTransport.OwnerDriver driver) {
            boolean interrupted = false;
            synchronized (sharedTurnMonitor) {
                sharedTurnDriver = driver;
                sharedTurnWorkers = workers;
                if (!workers.offer(this)) {
                    sharedTurnDriver = null;
                    sharedTurnWorkers = null;
                    return false;
                }
                while (sharedTurnDriver != null) {
                    try {
                        sharedTurnMonitor.wait();
                    } catch (InterruptedException e) {
                        interrupted = true;
                    }
                }
            }
            if (interrupted) Thread.currentThread().interrupt();
            return true;
        }

        void runSharedTurn() {
            final CSelectorTransport.OwnerDriver driver = sharedTurnDriver;
            final CIOSharedPacketWorkers workers = sharedTurnWorkers;
            try {
                CIOShardContext.enterShard(idx);
                sharedTurnThread = Thread.currentThread();
                driver.withOwner(sharedTurnBatch);
            } catch (Throwable failure) {
                recordTurnFailure(failure);
            } finally {
                sharedTurnThread = null;
                CIOShardContext.leaveSharedTurn();
                if (!running || turnFailed || !turnBacklog || driver != selectorDriver
                        || !driver.active() || !workers.offer(this)) {
                    synchronized (sharedTurnMonitor) {
                        sharedTurnDriver = null;
                        sharedTurnWorkers = null;
                        sharedTurnMonitor.notify();
                    }
                }
            }
        }

        private void runSharedBatch() {
            final CSelectorTransport.OwnerDriver driver = sharedTurnDriver;
            final CIOSharedPacketWorkers workers = sharedTurnWorkers;
            final long deadline = System.nanoTime() + MAX_SHARED_TURN_NANOS;
            for (int pass = 0; running && pass < MAX_SHARED_PASSES; pass++) {
                runOwnerPass(driver);
                if (turnFailed || !running) return;
                if (!turnBacklog && driver.active()) turnBacklog = driver.collectImmediateWork();
                if (!turnBacklog || workers.hasQueuedTurns()
                        || System.nanoTime() - deadline >= 0L) return;
            }
        }

        static final int PACKET_INGRESS_CAPACITY = 8192;
        static final int MAX_PACKET_BURST = 64;
        volatile ArrayBlockingQueue<PacketTask> packetIngress =
                new ArrayBlockingQueue<>(PACKET_INGRESS_CAPACITY);

		final int idx;
		final ThreadFactory threadFactory;
		volatile Thread thread;

        volatile int inboundLimit;

        volatile long lastProgressNs = System.nanoTime();
        volatile long lastProgressCounter;
        private volatile long sleepCount;
        volatile int restartCount;
		final PcStateTable states = new PcStateTable(2048);
		final CThreadLocalTimer threadLocalTimer = new CThreadLocalTimer(WHEEL_TICK_MS, WHEEL_SIZE, this);

		volatile long lastWheelAtMs;
		volatile boolean running = true;

		CIOThread(int idx, ThreadFactory tf) {
			this.idx = idx;
			this.threadFactory = tf;
			this.thread = null;
		}

		synchronized void start() {
			final Thread current = thread;
			if (current != null && current.isAlive()) {
				return;
			}

			final Thread next =
					threadFactory.newThread(this);
            WAKE_GATE.setVolatile(this, 0);
			thread = next;
			next.start();
		}

		synchronized boolean restartIfDead() {
			if (!running) {
				return false;
			}

			final Thread current = thread;
			if (current != null && current.isAlive()) {
				return false;
			}

			restartCount++;

			final Thread next =
					threadFactory.newThread(this);
            WAKE_GATE.setVolatile(this, 0);
			thread = next;

			LOGGER.severe(
					"[CIO-WATCHDOG] restarting dead owner"
							+ " shard=" + idx
							+ " restart=" + restartCount);

			next.start();
			return true;
		}

        synchronized void bindInbound(int capacity) {
            if (capacity <= 0)
                throw new IllegalArgumentException("invalid network ingress capacity: " + capacity);
            if (inboundLimit != 0) {
                if (inboundLimit != capacity)
                    throw new IllegalStateException("ingress already bound with different capacity");
                return;
            }
            if (!packetIngress.isEmpty())
                throw new IllegalStateException("cannot resize active packet ingress");
            packetIngress = new ArrayBlockingQueue<>(capacity);
            inboundLimit = capacity;
        }

        void applyTimerRequest(
				int type,
				int pcId,
				long delayMs,
				int p0,
				int p1,
				int p2,
				Object o0,
				Object o1,
				Object o2) {

			switch (type) {
			case TimerOp.TIMER_SESSION_BIND:
				onRegister(pcId, (User) o0, p0);
				break;

			case TimerOp.TIMER_SESSION_UNBIND:
				onUnregister(pcId, (User) o0, p0);
				break;

            case TimerOp.SCHED:
                onSchedule(pcId, delayMs, (WheelTask) o0, (TaskHandle) o1,
                        (SlotKind) o2, p0, ((long) p1 << 32) | (p2 & 0xffffffffL));
                break;

			case TimerOp.STOP_HP_BAR:
				if (isCurrentSessionCommand(pcId, (User) o0, p0)) onStopHpBar(pcId);
				break;

            case TimerOp.PC_TIMER_COMPLETE:
                onPcWheelCompletion((WheelTask) o0, p0, delayMs);
                break;

			case TimerOp.RAW_TIMER:
				onRawSchedule(
						delayMs,
						(WheelTask) o0,
						(TaskHandle) o1);
				break;

			case TimerOp.ACTION_TIMER: {
                final CCreatureController controller = (CCreatureController) o0;
                final User pc = controller == null ? null : controller.actor();
                if (pc != null && pc.getSessionStamp() == pcId
                        && controller.ownerShardIndex() == idx) {
                    onActionTimerSchedule(delayMs, controller, p0, p1, pcId);
                }
				break;
            }

			case TimerOp.PC_TELEPORT_TIMER: {
                final long smartId = ((long) p0 << 32) | (pcId & 0xffffffffL);
                final Object obj = CWorld.getInstance().findObjectBySmartId(smartId);
                if (obj instanceof User) {
                    final User pc = (User) obj;
                    if (pc.getSessionStamp() == p1 && pc.teleportTimerEpoch() == p2
                            && CIOThreadCallback.getInstance().shardOf(pc) == this) {
                        threadLocalTimer.scheduleTeleport(delayMs, smartId, p1, p2);
                    }
                }
                break;
            }

			case TimerOp.NPC_TIMER: {
				final long smartId =
						((long) p0 << 32)
								| (pcId & 0xffffffffL);

				onNpcTimerSchedule(
						delayMs,
						smartId,
						p1,
						p2);
				break;
			}

			case TimerOp.ITEM_TIMER: {
				final long smartId =
						((long) p0 << 32)
								| (pcId & 0xffffffffL);

				onItemTimerSchedule(
						delayMs,
						smartId,
						p1,
						p2);
				break;
			}

			case TimerOp.NPC_MAKER_TIMER:
				onNpcMakerTimerSchedule(
						delayMs,
						(CNpcMaker) o0,
						p0,
						p1);
				break;

			case TimerOp.CHARACTER_SKILL_HEARTBEAT:
				onCharacterSkillHeartbeatSchedule(
						delayMs,
						(CCreature) o0,
						p0);
				break;

			case TimerOp.STOP_FISHING:
				if (isCurrentSessionCommand(pcId, (User) o0, p0)) onStopFishing(pcId);
				break;

			default:
				break;
			}
		}

        boolean admitTimer(int type, int pcId, long delayMs,
                WheelTask task, TaskHandle handle, SlotKind kind) {
            return admitTimer(type, pcId, delayMs,
                    0, 0, 0, task, handle, kind);
        }

        boolean admitTimer(int type, int pcId, long delayMs,
                int p0, int p1, int p2, Object o0, Object o1, Object o2) {
            synchronized (this) {
                if (!running) {
                    if (o1 instanceof TaskHandle) ((TaskHandle) o1).cancel();
                    return false;
                }
                try {
                    applyTimerRequest(type, pcId, delayMs,
                            p0, p1, p2, o0, o1, o2);
                } catch (Throwable t) {
                    if (o1 instanceof TaskHandle) ((TaskHandle) o1).cancel();
                    LOGGER.log(Level.SEVERE,
                            "[CIOThread] direct timer admission failed shard="
                            + idx + " type=" + type + " pcId=" + pcId, t);
                    return false;
                }
            }
            return true;
        }

		void onRawSchedule(long delayMs, WheelTask task, TaskHandle handle) {
			if (task == null || delayMs <= 0L) {
				return;
			}
			threadLocalTimer.schedule(delayMs, task, handle);
		}

		void onActionTimerSchedule(
				long delayMs,
				CCreatureController controller,
				int timerId,
				int generation,
				int expectedSession) {

			if (controller == null || delayMs <= 0L) {
				return;
			}

			threadLocalTimer.scheduleAction(
					delayMs,
					controller,
					timerId,
					generation,
					expectedSession);
		}

		void onNpcTimerSchedule(
				long delayMs,
				long smartId,
				int timerId,
				int generation) {

			if (smartId == 0L
					|| timerId <= 0
					|| generation == 0
					|| delayMs <= 0L) {
				return;
			}

			threadLocalTimer.scheduleNpcTimer(
					delayMs,
					smartId,
					timerId,
					generation);
		}

		void onItemTimerSchedule(
				long delayMs,
				long smartId,
				int timerId,
				int generation) {

			if (smartId == 0L || delayMs <= 0L) {
				return;
			}

			threadLocalTimer.scheduleItem(
					delayMs,
					smartId,
					timerId,
					generation);
		}

		void onNpcMakerTimerSchedule(
				long delayMs,
				CNpcMaker maker,
				int timerId,
				int generation) {

			if (maker == null || delayMs <= 0L) {
				return;
			}

			threadLocalTimer.scheduleNpcMaker(
					delayMs,
					maker,
					timerId,
					generation);
		}

		void onCharacterSkillHeartbeatSchedule(
				long delayMs,
				CCreature actor,
				int generation) {

			if (actor == null || generation == 0 || delayMs <= 0L) {
				return;
			}

			threadLocalTimer.scheduleCharacterSkill(
					delayMs,
					actor,
					generation);
		}

		void onRegister(int pcId, User pc, int expectedSession) {
			if (pc == null || pc.getId() != pcId
					|| pc.getSessionStamp() != expectedSession
					|| pc.isLogoutStarted() || pc.is무인상점()) return;
			final Object liveActor = CWorld.getInstance().findObject(pcId);
			if (liveActor != null && liveActor != pc) return;

			CIOState st = states.get(pcId);
			if (st != null && st.sessionActor != null
					&& (st.sessionActor != pc || st.sessionStamp != expectedSession)) {
				onUnregister(pcId, st.sessionActor, st.sessionStamp);
				st = null;
			}
			if (st == null) st = states.getOrCreate(pcId);
			if (st == null) return;

			st.pcId = pcId;
			st.sessionActor = pc;
			st.sessionStamp = expectedSession;
			st.alive = true;

			if (liveActor == pc) {
				ensureUserTimer(pc, st);
				CIOThreadCallback.getInstance()
						.ensureCharacterSkillHeartbeatFromOwner(pc);
				if (pc.hasSkillEffect(CSkillId.GMSTATUS_HPBAR)) {
					ensureHpBarTask(pcId, st);
				}
			}
		}

		void onUnregister(int pcId, User pc, int expectedSession) {
			final CIOState st = states.get(pcId);
			if (st == null || st.sessionActor != pc
					|| st.sessionStamp != expectedSession) return;
            if (st.userTimerTask != null) {
                final User actor = st.userTimerTask.actor;
                final CCreatureController controller = actor.getCreatureController();
                if (controller != null && controller.actor() == actor) {
                    controller.AddExecutableRegenReset();
                }
            }
			st.alive = false;
			if (st.invisHandle != null) { st.invisHandle.cancel(); st.invisHandle = null; }
			if (st.fishingHandle != null) { st.fishingHandle.cancel(); st.fishingHandle = null; }
			if (st.hpBarHandle != null) { st.hpBarHandle.cancel(); st.hpBarHandle = null; }
			if (st.userTimerHandle != null) { st.userTimerHandle.cancel(); st.userTimerHandle = null; }
			st.userTimerTask = null;
			st.cancelAllGeneric();
			st.sessionActor = null;
			states.remove(pcId);
		}

		void onStopFishing(int pcId) {
			final CIOState st = states.get(pcId);
			if (st == null) {
				return;
			}

			final TaskHandle h = st.fishingHandle;
			if (h != null) {
				h.cancel();
				st.fishingHandle = null;
			}
		}

		void onStopHpBar(int pcId) {
			final CIOState st = states.get(pcId);
			if (st == null) {
				return;
			}

			final TaskHandle h = st.hpBarHandle;
			if (h != null) {
				h.cancel();
				st.hpBarHandle = null;
			}
		}

        synchronized void dispatchPcWheelTask(WheelTask task, User pc,
                TaskHandle handle, int sessionStamp) {
            if (task == null || handle == null || handle.isCancelled()) return;
            if (pc == null || pc.getId() <= 0 || pc.getSessionStamp() != sessionStamp
                    || pc.getNetConnection() == null || !pc.getNetConnection().isConnected()
                    || CWorld.getInstance().findObject(pc.getId()) != pc) {
                handle.cancel();
                return;
            }
            final CIOState st = states.get(pc.getId());
            if (st == null || !st.alive || st.sessionActor != pc
                    || st.sessionStamp != sessionStamp) {
                handle.cancel();
                return;
            }
            final CCreatureController controller = pc.getCreatureController();
            if (controller == null || controller.actor() != pc) {
                handle.cancel();
                return;
            }
            if (!controller.AddExecutableWheelTask(task)) {
                threadLocalTimer.schedule(WHEEL_TICK_MS, task, handle);
            }
        }

        boolean dispatchObserver(long smartId, int session, int generation) {
            if (!CServerTimer.ownerSignalsOpen()
                    || !(CWorld.getInstance().findObjectBySmartId(smartId) instanceof User pc)
                    || !pc.ObserverTimerCurrent(session, generation)) return false;
            final CUserSocket socket = pc.getNetConnection();
            if (socket == null || !socket.isCurrentCharacter(pc)
                    || CIOThreadCallback.getInstance().shardOf(pc) != this) return false;
            final CIOState state = states.get(pc.getId());
            if (state == null || !state.alive || state.sessionActor != pc || state.sessionStamp != session) return false;
            final CCreatureController controller = pc.getCreatureController();
            return controller != null && controller.actor() == pc
                    && !controller.AddExecutableObserver(pc, session, generation, smartId);
        }

        void onPcWheelCompletion(WheelTask task, int mode, long delayMs) {
            if (task == null) return;
            switch (mode) {
            case 1:
                if (task instanceof UserTimerTask) {
                    final UserTimerTask t = (UserTimerTask) task;
                    if (t.h.isCancelled()) clearUserTimer(t.pcId, t.h, t);
                    else rescheduleUserTimer(t);
                }
                break;
            case 5:
                if (task instanceof FishingTask) {
                    final FishingTask t = (FishingTask) task;
                    if (t.h.isCancelled() || delayMs <= 0L) clearFishingHandle(t.pcId, t.h);
                    else rescheduleFishing(t, delayMs);
                }
                break;
            case 6:
                if (task instanceof HpBarTask) {
                    final HpBarTask t = (HpBarTask) task;
                    if (t.h.isCancelled() || delayMs <= 0L) clearHpBarHandle(t.pcId, t.h);
                    else rescheduleHpBar(t);
                }
                break;
            case 7:
                if (task instanceof TomahawkTask) {
                    final TomahawkTask t = (TomahawkTask) task;
                    if (!t.handle.isCancelled() && delayMs > 0L
                            && t.target != null && t.target.isTomahawkState(t.token)) {
                        threadLocalTimer.schedule(delayMs, t, t.handle);
                    } else {
                        t.handle.cancel();
                    }
                }
                break;
            default:
                break;
            }
        }

		void ensureUserTimer(User pc, CIOState st) {
			if (st == null || pc == null || pc.getId() <= 0) {
				return;
			}

			final int pcId = pc.getId();

			final TaskHandle current = st.userTimerHandle;
			if (current != null
					&& !current.isCancelled()
					&& st.userTimerTask != null) {

				return;
			}

			final TaskHandle h = new TaskHandle();
			final UserTimerTask task =
					new UserTimerTask(pc, h, this);

			st.userTimerHandle = h;
			st.userTimerTask = task;

			threadLocalTimer.schedule(
					initialUserTimerDelay(pcId),
					task,
					h);
		}

		void clearUserTimer(
				int pcId,
				TaskHandle h,
				UserTimerTask task) {

			final CIOState st = states.get(pcId);
			if (st != null
					&& st.userTimerHandle == h
					&& st.userTimerTask == task) {

				st.userTimerHandle = null;
				st.userTimerTask = null;
			}
		}

		void rescheduleUserTimer(UserTimerTask task) {
			if (task == null
					|| task.owner != this
					|| task.h.isCancelled()) {

				return;
			}

			final CIOState st = states.get(task.pcId);
			if (st == null
					|| !st.alive
					|| st.userTimerHandle != task.h
					|| st.userTimerTask != task) {

				task.h.cancel();
				return;
			}

			threadLocalTimer.schedule(
					USER_TIMER_TICK_MS,
					task,
					task.h);
		}

		private static long initialUserTimerDelay(int pcId) {
			final int x = CObjectHash.mix32(pcId);

			final int phase =
					(int) ((x & 0x7fffffffL) % USER_TIMER_JITTER_MS);

			return USER_TIMER_TICK_MS + 1L + phase;
		}

		void ensureHpBarTask(int pcId, CIOState st) {
			if (st == null) {
				return;
			}

			final TaskHandle current = st.hpBarHandle;
			if (current != null && !current.isCancelled()) {
				return;
			}

			final long smartId = CWorld.getInstance().smartIdOf(pcId);
			if (smartId == 0L) {
				return;
			}

			final TaskHandle h = new TaskHandle();
			final HpBarTask task =
					new HpBarTask(
							pcId,
							smartId,
                            st.sessionStamp,
							HP_BAR_MS,
							h,
							this);

			st.hpBarHandle = h;
			threadLocalTimer.schedule(
					HP_BAR_MS,
					task,
					h);
		}

		void clearHpBarHandle(int pcId, TaskHandle h) {
			final CIOState st = states.get(pcId);
			if (st != null && st.hpBarHandle == h) {
				st.hpBarHandle = null;
			}
		}

		void rescheduleHpBar(HpBarTask task) {
			if (task == null
					|| task.owner != this
					|| task.h.isCancelled()) {

				return;
			}

			final CIOState st =
					states.get(task.pcId);

			if (st == null
					|| !st.alive
					|| st.hpBarHandle != task.h) {

				task.h.cancel();
				return;
			}

			threadLocalTimer.schedule(
					task.periodMs,
					task,
					task.h);
		}

		void clearFishingHandle(int pcId, TaskHandle h) {
			final CIOState st = states.get(pcId);
			if (st != null && st.fishingHandle == h) {
				st.fishingHandle = null;
			}
		}

		void rescheduleFishing(FishingTask task, long delayMs) {
			if (task == null
					|| task.owner != this
					|| task.h.isCancelled()
					|| delayMs <= 0L) {
				return;
			}

			final CIOState st = states.get(task.pcId);
			if (st == null
					|| !st.alive
					|| st.fishingHandle != task.h
					|| !task.actor.isFishing() || task.actor.getFishingGeneration() != task.generation) {

				task.h.cancel();
				return;
			}

			threadLocalTimer.schedule(delayMs, task, task.h);
		}

        private boolean isCurrentSessionCommand(int pcId, User expectedPc,
                int expectedSession) {
            final CIOState state = states.get(pcId);
            return expectedPc != null && state != null
                    && state.sessionActor == expectedPc
                    && state.sessionStamp == expectedSession
                    && expectedPc.getSessionStamp() == expectedSession;
        }

        void onSchedule(int pcId, long delayMs, WheelTask task, TaskHandle handle,
                SlotKind kind, int expectedSession, long expectedSmartId) {
            if (task == null || handle == null || kind == null || delayMs <= 0L || pcId <= 0) {
                if (handle != null) handle.cancel();
                return;
            }
            final Object live = CWorld.getInstance().findObjectBySmartId(expectedSmartId);
            if (!(live instanceof User)) { handle.cancel(); return; }
            final User pc = (User) live;
            if (pc.getId() != pcId || pc.getSessionStamp() != expectedSession
                    || CWorld.getInstance().findObject(pcId) != pc
                    || CIOThreadCallback.getInstance().shardOf(pc) != this) {
                handle.cancel();
                return;
            }
            CIOState st = states.get(pcId);
            if ((pc.isLogoutStarted() || pc.is무인상점())
                    && (st == null || st.sessionActor != pc || st.sessionStamp != expectedSession)) {
                handle.cancel();
                return;
            }
            if (st != null && st.sessionActor != null
                    && (st.sessionActor != pc || st.sessionStamp != expectedSession)) {
                onUnregister(pcId, st.sessionActor, st.sessionStamp);
                st = null;
            }
            if (st == null) st = states.getOrCreate(pcId);
            if (st == null) { handle.cancel(); return; }
            st.pcId = pcId;
            st.sessionActor = pc;
            st.sessionStamp = expectedSession;
            st.alive = true;

			switch (kind) {
			case INVIS_DELAY: if (st.invisHandle != null) st.invisHandle.cancel(); st.invisHandle = handle; break;
			case FISHING: if (st.fishingHandle != null && st.fishingHandle != handle) st.fishingHandle.cancel(); st.fishingHandle = handle; break;
			case HP_BAR: if (st.hpBarHandle != null && st.hpBarHandle != handle) st.hpBarHandle.cancel(); st.hpBarHandle = handle; break;
			case GENERIC: default: st.addGeneric(handle); break;
			}
			threadLocalTimer.schedule(delayMs, task, handle);
		}

        private void runOwnerPass(CSelectorTransport.OwnerDriver driver) {
            turnFailed = false;
            try {
                lastProgressNs = System.nanoTime();
                lastProgressCounter++;
                final long elapsed = nowMs() - lastWheelAtMs;
                if (elapsed >= WHEEL_TICK_MS) {
                    final int steps = (int) Math.min(100L, elapsed / WHEEL_TICK_MS);
                    for (int i = 0; i < steps; i++) {
                        lastWheelAtMs += WHEEL_TICK_MS;
                        threadLocalTimer.tick(this);
                    }
                }
                for (int drained = 0; drained < MAX_PACKET_BURST && running; drained++) {
                    PacketTask packet = packetIngress.poll();
                    if (packet == null) break;
                    try {
                        packet.run();
                    } catch (Throwable failure) {
                        LOGGER.log(Level.SEVERE, "[CIO-PACKET] shard handler failed idx=" + idx, failure);
                    }
                }
                turnSleepMs = lastWheelAtMs + WHEEL_TICK_MS - nowMs();
                turnBacklog = !packetIngress.isEmpty();
            } catch (Throwable failure) {
                recordTurnFailure(failure);
                return;
            }
            if (driver != null && driver.active()) driver.advance();
        }

        private void recordTurnFailure(Throwable failure) {
            LOGGER.log(Level.SEVERE, "[CIOThread] owner loop failure; shard survives idx=" + idx, failure);
            lastProgressNs = System.nanoTime();
            lastProgressCounter++;
            turnFailed = true;
            turnBacklog = true;
            turnSleepMs = 0L;
        }

		@Override
		public void run() {
            CIOShardContext.enterShard(idx);
            try {
                lastWheelAtMs = nowMs();
                while (running) {
                    if (Thread.interrupted() && !running) break;
                    CSelectorTransport.OwnerDriver driver = selectorDriver;
                    if (driver != null && !driver.active()) {
                        SELECTOR_DRIVER.compareAndSet(this, driver, null);
                        driver = null;
                    }
                    final CIOSharedPacketWorkers workers = sharedWorkers;
                    if (workers != null && driver != null && driver.active()) {
                        if (!executeSharedTurn(workers, driver)) {
                            if (!running) break;
                            recordTurnFailure(new IllegalStateException("CIO shard turn was rejected"));
                        }
                    } else {
                        runOwnerPass(driver);
                    }
                    if (!running) break;
                    if (turnFailed) {
                        LockSupport.parkNanos(1_000_000L);
                        continue;
                    }
                    if (turnBacklog) continue;
                    if (!preparePark()) continue;
                    sleepCount++;
                    try {
                        if (driver != null && driver.active()) {
                            driver.awaitWork(Math.min(MAX_SLEEP_MS, Math.max(1L, turnSleepMs)));
                        } else if (turnSleepMs <= 0L) {
                            LockSupport.parkNanos(IDLE_PARK_NS);
                        } else {
                            LockSupport.parkNanos(
                                    Math.min(MAX_SLEEP_MS, turnSleepMs) * 1_000_000L);
                        }
                    } finally {
                        finishPark();
                    }
                }
            } finally {
                try {
                    final CSelectorTransport.OwnerDriver driver = selectorDriver;
                    if (driver != null) {
                        if (driver.active()) driver.closeOnOwner();
                        if (!driver.active()) SELECTOR_DRIVER.compareAndSet(this, driver, null);
                    }
                    if (!running) {
                        PacketTask pending;
                        while ((pending = packetIngress.poll()) != null) {
                            try { pending.cancel(); }
                            catch (Throwable failure) {
                                LOGGER.log(Level.SEVERE,
                                        "[CIO-PACKET] shutdown cancellation failed idx=" + idx, failure);
                            }
                        }
                        threadLocalTimer.discardOnShutdown();
                        states.discardOnShutdown();
                    }
                } finally {
                    CIOShardContext.exitShard();
                }
            }
        }

		static long nowMs() { return System.nanoTime() / 1_000_000L; }
	}

	private static final class CIOState {
		int pcId;
		User sessionActor;
		int sessionStamp;
		boolean alive;
		TaskHandle invisHandle, fishingHandle, hpBarHandle, userTimerHandle, generic[];
		UserTimerTask userTimerTask;
		int genericSize;

		void addGeneric(TaskHandle h) {
			if (h == null) return;
			if (generic == null) generic = new TaskHandle[4];
			else {
				if (genericSize >= GENERIC_COMPACT_TRIGGER) compactGenericIfNeeded();
				if (genericSize >= generic.length) {
					TaskHandle[] n = new TaskHandle[generic.length << 1];
					System.arraycopy(generic, 0, n, 0, genericSize);
					generic = n;
				}
			}
			generic[genericSize++] = h;
		}

		void compactGenericIfNeeded() {
			if (generic == null || genericSize == 0) return;
			int live = 0;
			for (int i = 0; i < genericSize; i++) {
				TaskHandle h = generic[i];
				if (h != null && !h.isCancelled()) generic[live++] = h;
			}
			for (int i = live; i < genericSize; i++) generic[i] = null;
			genericSize = live;
		}

		void cancelAllGeneric() {
			if (generic == null || genericSize == 0) return;
			for (int i = 0; i < genericSize; i++) { if (generic[i] != null) generic[i].cancel(); generic[i] = null; }
			genericSize = 0;
		}

	}

	private static final class PcStateTable {
		private static final int EMPTY = 0, TOMBSTONE = Integer.MIN_VALUE;
		int[] keys; CIOState[] vals; int capMask, size, tombstones, resizeAt;

		PcStateTable(int initialCap) {
			int c = 1; while (c < initialCap) c <<= 1;
			init(c);
		}
		private void init(int c) { keys = new int[c]; vals = new CIOState[c]; capMask = c - 1; size = tombstones = 0; resizeAt = (int) (c * 0.70); }
		CIOState get(int key) { if (key <= 0) return null; int idx = findIndex(key); return (idx >= 0) ? vals[idx] : null; }
		CIOState getOrCreate(int key) {
			if (key <= 0) return null;
			if ((size + tombstones) >= resizeAt || tombstones > (keys.length >> 2)) rehash(keys.length << 1);
			int idx = findSlotForInsert(key); int k = keys[idx];
			if (k == key) { if (vals[idx] == null) vals[idx] = new CIOState(); return vals[idx]; }
			if (k == TOMBSTONE) tombstones--;
			keys[idx] = key; if (vals[idx] == null) vals[idx] = new CIOState(); size++; return vals[idx];
		}
		void remove(int key) {
			if (key <= 0) return;
			int idx = findIndex(key); if (idx < 0) return;
			keys[idx] = TOMBSTONE; vals[idx] = null; size--; tombstones++;
			if (tombstones > (keys.length >> 2)) rehash(keys.length);
		}
		private int findIndex(int key) { int idx = CObjectHash.mix32(key) & capMask; while (true) { int k = keys[idx]; if (k == EMPTY) return -1; if (k == key) return idx; idx = (idx + 1) & capMask; } }
		private int findSlotForInsert(int key) { int idx = CObjectHash.mix32(key) & capMask, firstTomb = -1; while (true) { int k = keys[idx]; if (k == key) return idx; if (k == EMPTY) return (firstTomb >= 0) ? firstTomb : idx; if (k == TOMBSTONE && firstTomb < 0) firstTomb = idx; idx = (idx + 1) & capMask; } }
        void discardOnShutdown() {
            for (int i = 0; i < vals.length; i++) {
                final CIOState st = vals[i];
                if (st == null) continue;
                if (st.invisHandle != null) st.invisHandle.cancel();
                if (st.fishingHandle != null) st.fishingHandle.cancel();
                if (st.hpBarHandle != null) st.hpBarHandle.cancel();
                if (st.userTimerHandle != null) st.userTimerHandle.cancel();
                st.cancelAllGeneric();
                st.sessionActor = null;
                st.userTimerTask = null;
                vals[i] = null;
                keys[i] = EMPTY;
            }
            size = 0;
            tombstones = 0;
        }

		private void rehash(int newCap) { int c = 1; while (c < newCap) c <<= 1; int[] oldK = keys; CIOState[] oldV = vals; init(c); for (int i = 0; i < oldK.length; i++) { int k = oldK[i]; if (k == EMPTY || k == TOMBSTONE) continue; CIOState v = oldV[i]; int idx = findSlotForInsert(k); keys[idx] = k; vals[idx] = v; size++; } }
	}

	public static int bapoLevelByLawful(int lawful) {
		if (lawful >= 10000) {
			if (lawful >= 30000) return 2;
			if (lawful >= 20000) return 1;
			return 0;
		}
		if (lawful >= -9999)  return 7;
		if (lawful >= -19999) return 3;
		if (lawful >= -29999) return 4;
		return 5;
	}

	public static void LawfulBonus(User pc) {
		final int bapo = bapoLevelByLawful(pc.getLawful());

		int ACvalue = 0, MRvalue = 0, SPvalue = 0, ATvalue = 0;
		switch (bapo) {
			case 2: ACvalue = -6; MRvalue = 9; break;
			case 1: ACvalue = -4; MRvalue = 6; break;
			case 0: ACvalue = -2; MRvalue = 3; break;
			case 7: break;
			case 3: SPvalue = 1; ATvalue = 1; break;
			case 4: SPvalue = 2; ATvalue = 3; break;
			case 5: SPvalue = 3; ATvalue = 5; break;
			default: break;
		}

		pc.setOBapoLevel(pc.getNBapoLevel());
		pc.setNBapoLevel(bapo);

		if (pc.getOBapoLevel() != pc.getNBapoLevel()) {
			SC_PacketBox.send(pc, SC_PacketBox.BAPO, pc.getOBapoLevel(), false);
			SC_PacketBox.send(pc, SC_PacketBox.BAPO, pc.getNBapoLevel(), true);
			pc.setOBapoLevel(pc.getNBapoLevel());
			SC_PacketBox.send(pc, SC_PacketBox.BAPO, 6, false);
		}

		if (ACvalue != pc.LawfulAC) {
			if (pc.LawfulAC != 0) pc.addAc(pc.LawfulAC * -1);
			pc.LawfulAC = ACvalue;
			if (ACvalue != 0) pc.addAc(ACvalue);
			SC_OwnCharStatus.send(pc);
		}
		if (MRvalue != pc.LawfulMR) {
			if (pc.LawfulMR != 0) pc.AddMDefend(pc.LawfulMR * -1);
			pc.LawfulMR = MRvalue;
			if (MRvalue != 0) pc.AddMDefend(MRvalue);
			SC_SPMR.send(pc);
		}
		if (SPvalue != pc.LawfulSP) {
			if (pc.LawfulSP != 0) pc.AddStatSp(pc.LawfulSP * -1);
			pc.LawfulSP = SPvalue;
			if (SPvalue != 0) pc.AddStatSp(SPvalue);
			SC_SPMR.send(pc);
		}
		if (ATvalue != pc.LawfulAT) {
			pc.LawfulAT = ATvalue;
			SC_OwnCharStatus.send(pc);
		}
	}

    public boolean schedulePcTeleport(User pc, long delayMs, int expectedEpoch) {
        if (pc == null || delayMs <= 0L) return false;
        final int expectedSession = pc.getSessionStamp();
        final CIOThread owner = shardOf(pc);
        if (owner == null || !owner.running) return false;
        final long smartId = CWorld.getInstance().smartIdOf(pc);
        if (smartId == 0L) return false;

        if (currentShardIndex() == owner.idx) {
            if (!owner.running || pc.getSessionStamp() != expectedSession
                    || pc.teleportTimerEpoch() != expectedEpoch || shardOf(pc) != owner
                    || CWorld.getInstance().smartIdOf(pc) != smartId) return false;
            owner.threadLocalTimer.scheduleTeleport(delayMs, smartId, expectedSession, expectedEpoch);
            return true;
        }
        if (!owner.running || pc.getSessionStamp() != expectedSession
                || pc.teleportTimerEpoch() != expectedEpoch || shardOf(pc) != owner
                || CWorld.getInstance().smartIdOf(pc) != smartId) return false;
        return owner.admitTimer(TimerOp.PC_TELEPORT_TIMER,
                (int) smartId, delayMs, (int) (smartId >>> 32),
                expectedSession, expectedEpoch, null, null, null);
    }

    public boolean scheduleActionTimer(
            CCreatureController controller, int timerId,
            int generation, long delayMs) {
        if (controller == null || delayMs <= 0L) return false;
        final User pc = controller.actor();
        if (pc == null) return false;
        final int expectedSession = pc.getSessionStamp();
        final CIOThread owner = shardOf(pc);
        if (owner == null || !owner.running || controller.actor() != pc) return false;

        if (currentShardIndex() == owner.idx) {
            if (!owner.running || controller.actor() != pc
                    || pc.getSessionStamp() != expectedSession) return false;
            owner.onActionTimerSchedule(delayMs, controller, timerId,
                    generation, expectedSession);
            return true;
        }
        if (!owner.running || controller.actor() != pc
                || pc.getSessionStamp() != expectedSession
                || shardOf(pc) != owner) return false;

        return owner.admitTimer(TimerOp.ACTION_TIMER,
                expectedSession, delayMs, timerId, generation, 0,
                controller, null, null);
    }

	public boolean submitSkillPumpStart(User pc, int skillId, int duration) {
		return submitPcSkillEffect(pc, SKILL_OP_PUMP_START, skillId, duration);
	}

    public boolean submitComaReward(User pc, boolean large) {
        return submitPcSkillEffect(pc, SKILL_OP_COMA_REWARD,
                large ? CSkillId.COMA_B : CSkillId.COMA_A, large ? 7200 : 3600);
    }

	public boolean submitSupportAdvance(User pc, int duration) {
		return submitPcSkillEffect(pc, SKILL_OP_SUPPORT_ADVANCE, 0, duration);
	}

    public boolean submitNpcBerserkers(CNPC npc, int durationMs) {
        return CNPCServer.getInstance().postNpcSkill(npc, SKILL_OP_NPC_BERSERKERS, CSkillId.MOB_BERSERKERS, durationMs);
    }

    public boolean submitNpcElementalFallDown(CNPC npc, int durationMs, int attribute) {
        return CNPCServer.getInstance().postNpcSkill(npc, SKILL_OP_ELEMENTAL_FALL_DOWN, attribute, durationMs);
    }

	private boolean submitPcSkillEffect(User pc, byte op, int skillId, int duration) {
		final CCreatureController controller = pc.getCreatureController();
		return controller != null && controller.actor() == pc
				&& controller.AddExecutableSkillEffect(op, skillId, duration);
	}

    public void submitCharacterDispel(CCreature target, int flags) {
        submitCharacterSkillCommand(target, SKILL_OP_DISPEL, flags, 0);
    }

	public void submitCharacterSkillSet(
			CCreature cha,
			int skillId,
			int timeMillis) {

		submitCharacterSkillCommand(
				cha,
				SKILL_OP_SET,
				skillId,
				timeMillis);
	}

	public void submitCharacterSkillRemove(
			CCreature cha,
			int skillId,
			boolean stop) {

		submitCharacterSkillCommand(
				cha,
				stop
						? SKILL_OP_REMOVE_STOP
						: SKILL_OP_REMOVE_KILL,
				skillId,
				0);
	}

	public void submitCharacterWardClaim(CCreature cha, int skillId, int generation) {
        if (cha instanceof User pc) {
            final CCreatureController controller = pc.getCreatureController();
            if (controller != null && controller.actor() == pc)
                controller.TryFinishWardClaim(SKILL_OP_FINISH_WARD_CLAIM, skillId, generation);
        } else if (cha instanceof CNPC npc) {
            CNPCServer.getInstance().postNpcSkill(npc, SKILL_OP_FINISH_WARD_CLAIM, skillId, generation);
        } else {
            cha.finishWardClaimFromOwner(skillId, generation);
        }
    }

    public void submitCharacterSkillClear(CCreature cha) {
		submitCharacterSkillCommand(
				cha,
				SKILL_OP_CLEAR,
				0,
				0);
	}

    public boolean trySubmitNpcSkillSet(CNPC npc, int skillId, int duration) {
        return npc != null && CNPCServer.getInstance().postNpcSkill(
                npc, SKILL_OP_SET, skillId, duration);
    }

    public boolean trySubmitNpcSkillRemove(CNPC npc, int skillId, boolean stop) {
        return npc != null && CNPCServer.getInstance().postNpcSkill(
                npc, stop ? SKILL_OP_REMOVE_STOP : SKILL_OP_REMOVE_KILL, skillId, 0);
    }

    public boolean trySubmitNpcSkillClear(CNPC npc) {
        return npc != null && CNPCServer.getInstance().postNpcSkill(
                npc, SKILL_OP_CLEAR, 0, 0);
    }

    public boolean trySubmitNpcSkillReplace(CNPC npc, int skillId, int duration) {
        return npc != null && CNPCServer.getInstance().postNpcSkill(
                npc, SKILL_OP_REPLACE, skillId, duration);
    }

	private void submitCharacterSkillCommand(
			CCreature cha,
			byte op,
			int skillId,
			int timeMillis) {

		if (cha == null) return;
        if (cha instanceof User) {
            final User pc = (User) cha;
            final CCreatureController controller = pc.getCreatureController();
            if (controller != null && controller.actor() == pc) {
                controller.AddExecutableSkillEffect(op, skillId, timeMillis);
            }
            return;
        }

        if (cha instanceof CNPC) {
            final CNPC npc = (CNPC) cha;
            if (npc.isDestroyed()) {
                if (op == SKILL_OP_CLEAR) {
                    CNPCServer.getInstance().clearDestroyedNpcSkills(npc);
                }
                return;
            }
            if (!CNPCServer.getInstance().postNpcSkill(npc, op,
                    skillId, timeMillis) && CNPCServer.getInstance().isRunning()
                    && !npc.isDestroyed()) {
                throw new RejectedExecutionException(
                        "NPC skill command admission exhausted");
            }
            return;
        }
        runCharacterSkillDirect(cha, op, skillId, timeMillis);
	}

    public void applyNpcCharacterSkill(CNPC npc, byte op,
            int skillId, int timeMillis) {
        if (npc != null && !npc.isDestroyed()) {
            runCharacterSkillDirect(npc, op, skillId, timeMillis);
        }
    }

    public void runNpcSkillHeartbeatFromOwner(CNPC npc, int generation) {
        if (npc == null || npc.isDestroyed() || !npc.skillEffectHeartbeatValid(generation)) return;
        long nextDelay = 0L;
        try {
            nextDelay = npc.skillEffectHeartbeatTick(generation);
        } catch (Throwable failure) {
            LOGGER.log(Level.SEVERE, "NPC skill heartbeat failed", failure);
        }
        if (nextDelay <= 0L || !npc.skillEffectHeartbeatValid(generation)
                || !scheduleSkillHeartbeat(npc, generation, nextDelay)) {
            npc.skillEffectHeartbeatRelease(generation);
        }
    }

    public void applyCharacterSkillFromController(User pc,
            byte op, int skillId, int timeMillis) {
        runCharacterSkillDirect(pc, op, skillId, timeMillis);
    }

	private void runCharacterSkillDirect(
			CCreature cha,
			byte op,
			int skillId,
			int timeMillis) {

		switch (op) {
		case SKILL_OP_SET:
			cha.skillEffectSetFromOwner(skillId, timeMillis);
			break;
		case SKILL_OP_REMOVE_STOP:
			cha.skillEffectRemoveFromOwner(skillId, true);
			break;
		case SKILL_OP_REMOVE_KILL:
			cha.skillEffectRemoveFromOwner(skillId, false);
			break;
        case SKILL_OP_DISPEL:
            CSkillEffectActivation.DispelByCategory(cha, skillId);
            break;
		case SKILL_OP_FINISH_WARD_CLAIM:
            cha.finishWardClaimFromOwner(skillId, timeMillis);
            break;
        case SKILL_OP_CLEAR:
			cha.skillEffectClearFromOwner();
			break;
        case SKILL_OP_REPLACE:
            cha.skillEffectRemoveFromOwner(skillId, false);
            cha.skillEffectSetFromOwner(skillId, timeMillis);
            break;
		case SKILL_OP_PUMP_START:
			CSkillInfo.pumpStartFromOwner((User) cha, skillId, timeMillis);
			break;
		case SKILL_OP_COMA_REWARD:
			CSkillEffectActivation.startComaRewardFromOwner((User) cha, skillId, timeMillis);
			break;
		case SKILL_OP_SUPPORT_ADVANCE:
			CSkillEffectActivation.startSupportAdvanceFromOwner((User) cha, timeMillis);
			break;

        case SKILL_OP_NPC_BERSERKERS:
            CSkillEffectActivation.startNpcBerserkersFromOwner((CNPC) cha, skillId, timeMillis);
            break;
        case SKILL_OP_ELEMENTAL_FALL_DOWN:
            CSkillEffectActivation.startNpcElementalFallDownFromOwner((CNPC) cha, timeMillis, skillId);
            break;
		case SKILL_OP_ARM:
            armCharacterSkillHeartbeatDirect(cha);
			break;
		default:
			break;
		}
	}

	public void ensureCharacterSkillHeartbeatFromOwner(CCreature cha) {
        if (cha == null || cha.getId() <= 0) return;
        if (cha instanceof User) {
            final User pc = (User) cha;
            final CCreatureController controller = pc.getCreatureController();
            if (controller != null && controller.actor() == pc) {
                controller.AddExecutableSkillEffect(SKILL_OP_ARM, 0, 0);
            }
            return;
        }
        if (cha instanceof CNPC) {
            if (!CNPCServer.getInstance().postNpcSkill((CNPC) cha, SKILL_OP_ARM, 0, 0)
                    && CNPCServer.getInstance().isRunning()) {
                throw new RejectedExecutionException(
                        "NPC skill heartbeat admission exhausted");
            }
            return;
        }
        armCharacterSkillHeartbeatDirect(cha);
    }

    private void armCharacterSkillHeartbeatDirect(CCreature cha) {
        final int generation = cha.skillEffectHeartbeatTryArm();
        if (generation != 0 && !scheduleSkillHeartbeat(cha, generation,
                SKILL_EFFECT_HEARTBEAT_MS)) {
            cha.skillEffectHeartbeatRelease(generation);
        }
    }

    public boolean tryScheduleTransformHeartbeat(CNPC npc, int generation) {
        return CNPCServer.getInstance().isOwnerThread(npc)
                && scheduleSkillHeartbeat(npc, generation, SKILL_EFFECT_HEARTBEAT_MS);
    }

    private boolean scheduleSkillHeartbeat(CCreature cha, int generation, long delayMs) {
        final CIOThread owner = characterOwner(cha);
        if (owner == null || !owner.running || generation == 0 || delayMs <= 0L) {
            return false;
        }
        if (owner.isExecutionThread()) {
            owner.onCharacterSkillHeartbeatSchedule(delayMs, cha, generation);
            return true;
        }
        return owner.admitTimer(TimerOp.CHARACTER_SKILL_HEARTBEAT,
                0, delayMs, generation, 0, 0, cha, null, null);
    }

    public void runSkillHeartbeatFromController(User pc, int generation) {
        if (!pc.skillEffectHeartbeatValid(generation)) return;
        long nextDelay = 0L;
        try {
            nextDelay = pc.skillEffectHeartbeatTick(generation);
        } catch (Throwable failure) {
            LOGGER.log(Level.SEVERE, "PC skill heartbeat failed", failure);
        }
        if (nextDelay <= 0L || !pc.skillEffectHeartbeatValid(generation)
                || !scheduleSkillHeartbeat(pc, generation, nextDelay)) {
            pc.skillEffectHeartbeatRelease(generation);
        }
    }

	public void submitNpcAction(CNPC npc, byte action, byte pendingAction) {
        if (npc == null) return;
        if (npc.getId() <= 0 || !npc.aiEngineIsRunning()) {
            npc.npcActionReleaseCadence();
            return;
        }
        CNPCServer.getInstance().submitAction(npc, action, pendingAction);
    }

    public void cancelNpcAction(CNPC npc) {
        if (npc != null && npc.getId() > 0) CNPCServer.getInstance().cancelAction(npc);
    }

    public void scheduleNpcActionTimer(CNPC npc, int generation, long delayMs) {
        CNPCServer.getInstance().armActionTimer(npc, generation, delayMs);
    }

	public void scheduleNpcTimer(CNPC npc, int timerId, int generation, long delayMs) {
		scheduleNpcTimer(npc, timerId, generation, delayMs, true);
	}

	public boolean tryScheduleNpcTimer(
			CNPC npc,
			int timerId,
			int generation,
			long delayMs) {
		return scheduleNpcTimer(npc, timerId, generation, delayMs, false);
	}

	private boolean scheduleNpcTimer(CNPC npc, int timerId, int generation, long delayMs,
			boolean recover) {
		if (npc == null
				|| npc.getId() <= 0
				|| timerId <= 0
				|| generation == 0
				|| delayMs <= 0L) {
			return false;
		}

		final long smartId =
				CWorld.getInstance()
						.smartIdOf(npc);

		if (smartId == 0L) {
			return false;
		}

		final long start = recover ? System.nanoTime() : 0L;
		final CIOThread owner = npcOwner(npc);
		if (owner != null && owner.running) {
			if (currentShardIndex() == owner.idx) {
				owner.onNpcTimerSchedule(delayMs, smartId, timerId, generation);
				return true;
			}
			if (owner.admitTimer(TimerOp.NPC_TIMER, (int) smartId, delayMs,
					(int) (smartId >>> 32), timerId, generation, null, null, null)) return true;
		}
		if (recover && watchdogRunning && npc.isPendingNpcTimer(timerId, generation)
				&& CNPCServer.getInstance().isRunning()) {
			final long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
			deferNpcTimer(smartId, timerId, generation, Math.max(1L, delayMs - elapsed));
		}
		return false;
	}

	private static void deferNpcTimer(long smartId, int timerId, int generation, long delayMs) {
		CWorldWork.scheduleActorTimer(smartId, delayMs, identity -> {
			if (!getInstance().watchdogRunning
					|| !(CWorld.getInstance().findObjectBySmartId(identity) instanceof CNPC npc)
					|| !npc.isPendingNpcTimer(timerId, generation)) return;
			final CNPCServer server = CNPCServer.getInstance();
			if (!server.postNpcTimer(npc, identity, timerId, generation) && server.isRunning()) {
				deferNpcTimer(identity, timerId, generation, 250L);
			}
		}, null);
	}

    public boolean scheduleItemTimer(int objectId, int timerId, int generation, long delayMs) {
        final CWorldObject object = CWorld.getInstance().findObject(objectId);
        return object instanceof CItem item
                && scheduleItemTimer(item, timerId, generation, delayMs);
    }

    public boolean scheduleItemTimer(CItem item, int timerId, int generation, long delayMs) {
        if (item == null || item.getId() <= 0 || timerId <= 0
                || generation == 0 || delayMs <= 0L) return false;
        final long smartId = CWorld.getInstance().smartIdOf(item);
        if (smartId == 0L) return false;
        int h = item.getId();
        h ^= (h >>> 16);
        final CIOThread owner = shards[(h & 0x7fffffff) % shardCount];
        return owner != null && owner.admitTimer(TimerOp.ITEM_TIMER, (int) smartId,
                delayMs, (int) (smartId >>> 32), timerId, generation, null, null, null);
    }

	public void wakeNpcMaker(CNpcMaker maker) {
		if (maker == null || !maker.npcMakerTryQueue()) {
			return;
		}

		scheduleNpcMakerTimer(
				maker,
				CNpcMaker.TIMER_NPC_MAKER_WAKE,
				0,
				1L);
	}

	public void activateNpcMaker(CNpcMaker maker) {
		wakeNpcMaker(maker);
	}

	public void scheduleNpcMakerTimer(
			CNpcMaker maker,
			int timerId,
			int generation,
			long delayMs) {

		if (maker == null
				|| timerId <= 0
				|| delayMs <= 0L) {
			return;
		}

		final CIOThread owner =
				npcMakerOwner(maker);

		if (owner == null) {
			if (timerId == CNpcMaker.TIMER_NPC_MAKER_WAKE) {
				maker.npcMakerClearQueued();
			}
			return;
		}

		if (!owner.running) {
			if (timerId == CNpcMaker.TIMER_NPC_MAKER_WAKE) maker.npcMakerClearQueued();
			return;
		}

		if (currentShardIndex() == owner.idx) {
			owner.onNpcMakerTimerSchedule(
					delayMs,
					maker,
					timerId,
					generation);
			return;
		}

		if (!owner.admitTimer(
						TimerOp.NPC_MAKER_TIMER,
						0,
						delayMs,
						timerId,
						generation,
						0,
						maker,
						null,
						null)
				&& timerId == CNpcMaker.TIMER_NPC_MAKER_WAKE) {
			maker.npcMakerClearQueued();
		}
	}

	private CIOThread characterOwner(CCreature cha) {
		if (cha == null || shardCount <= 0) {
			return null;
		}

		if (cha instanceof User) {
			return shardOf((User) cha);
		}

		if (cha instanceof CNPC) {
			return npcOwner((CNPC) cha);
		}

		int h = cha.getId();
		h ^= (h >>> 16);

		return shards[(h & 0x7fffffff) % shardCount];
	}

	private CIOThread npcOwner(CNPC npc) {
		if (npc == null || shardCount <= 0) {
			return null;
		}

		int h = npc.getId();
		h ^= (h >>> 16);

		return shards[(h & 0x7fffffff) % shardCount];
	}

	private CIOThread npcMakerOwner(CNpcMaker maker) {
		if (maker == null || shardCount <= 0) {
			return null;
		}

		int h = maker.getId();

		if (h <= 0) {
			h = maker.getNpcId();
		}

		h ^= (h >>> 16);

		return shards[
				(h & 0x7fffffff)
						% shardCount];
	}

	public void markSpellActive(
			User pc,
			int skillId,
			int tId,
			int tX,
			int tY,
			String msg) {
		if (pc != null && skillId > 0) {
			pc.getCreatureController().Skill(skillId, tId, tX, tY, msg);
		}
	}

	public void markWandActive(
			User pc,
			CItem item,
			int tId,
			int tX,
			int tY) {

		if (pc == null || item == null) {
			return;
		}

		int spriteId = 10;
		double damageRevision = 0.16D;

		switch (item.getItemId()) {
		case 40007:
		case 40412:
			break;
		case 40006:
		case 140006:
			spriteId = 11736;
			damageRevision = 0.5D;
			break;
		default:
			break;
		}

		pc.getCreatureController().GeneralWand(
				item, spriteId, damageRevision, tId, tX, tY);
	}

	private CIOThread actionThreadOf(CCreature target, int attackerId) {
		if (target instanceof User) {
			final CIOThread owner = shardOf((User) target);
			if (owner != null) {
				return owner;
			}
		}

		if (attackerId > 0) {
			final Object attacker = CWorld.getInstance().findObject(attackerId);
			if (attacker instanceof User) {
				final CIOThread owner = shardOf((User) attacker);
				if (owner != null) {
					return owner;
				}
			}
		}

		if (target == null) {
			return null;
		}

		int h = target.getId();
		h ^= (h >>> 16);
		return shards[(h & 0x7fffffff) % shardCount];
	}

	private static final class TomahawkTask implements WheelTask {
		final CCreature target;
		final int attackerId;
		final int mapId;
		final int totalTicks;
		final int baseDamage;
		final int remainder;
		final long token;
		final CIOThread owner;
		final TaskHandle handle;
		int tickIndex;

		TomahawkTask(
				CCreature target, int attackerId, int mapId,
				int totalTicks, int baseDamage, int remainder, long token,
				CIOThread owner, TaskHandle handle) {
			this.target = target;
			this.attackerId = attackerId;
			this.mapId = mapId;
			this.totalTicks = totalTicks;
			this.baseDamage = baseDamage;
			this.remainder = remainder;
			this.token = token;
			this.owner = owner;
			this.handle = handle;
		}

		@Override
		public void run() {
            if (handle.isCancelled() || target == null || !target.isTomahawkState(token)) {
                handle.cancel();
                return;
            }
            if (target instanceof User) {
                final User pc = (User) target;
                final CCreatureController controller = pc.getCreatureController();
                if (controller == null || controller.actor() != pc
                        || !controller.AddExecutableWheelTask(this)) {
                    owner.threadLocalTimer.schedule(WHEEL_TICK_MS, this, handle);
                }
            } else if (target instanceof CNPC) {
                if (!CNPCServer.getInstance().postNpcWheelTask((CNPC) target, this)) {
                    if (CNPCServer.getInstance().isRunning()) {
                        owner.threadLocalTimer.schedule(WHEEL_TICK_MS, this, handle);
                    } else {
                        handle.cancel();
                    }
                }
            } else {
                synchronized (target) {
                    executeTick();
                }
            }
        }

        @Override public void runOnController(User pc) {
            if (target == pc) executeTick();
        }

        @Override public void runOnNpc(CNPC npc) {
            if (target == npc) executeTick();
        }

        private void executeTick() {
            if (handle.isCancelled() || target == null || !target.isTomahawkState(token)) {
                handle.cancel();
                finishPcWheelTask(owner, this, 7, 0L);
                return;
            }
            final int index = ++tickIndex;
            boolean again = false;
            try {
                again = TomahawkBleedService.getInstance().processWheelTick(target,
                        attackerId, mapId, index, totalTicks, baseDamage, remainder, token);
            } catch (Throwable failure) {
                target.finishTomahawkState(token);
                LOGGER.log(Level.WARNING, "Tomahawk tick failed", failure);
            } finally {
                if (!again || !target.isTomahawkState(token)) handle.cancel();
                finishPcWheelTask(owner, this, 7, handle.isCancelled() ? 0L : 1000L);
            }
        }

		@Override
		public boolean isCancelled() {
			return handle.isCancelled();
		}
	}

	public void markTomahawkActive(
			CCreature target,
			int attackerId,
			int mapId,
			int totalTicks,
			int baseDamage,
			int remainder,
			long token) {

		if (target == null || totalTicks <= 0 || token == 0L) {
			return;
		}

		final CIOThread owner = actionThreadOf(target, attackerId);
		if (owner == null) {
			return;
		}

		final TaskHandle handle = new TaskHandle();
		final TomahawkTask task = new TomahawkTask(
				target, attackerId, mapId, totalTicks,
				baseDamage, remainder, token, owner, handle);

		if (currentShardIndex() == owner.idx) {
			owner.onRawSchedule(1000L, task, handle);
		} else {
			owner.admitTimer(
					TimerOp.RAW_TIMER, 0, 1000L, task, handle, null);
		}
	}

	public void clearPcState(User pc) {
        if (pc == null) return;
        final CCreatureController controller = pc.getCreatureController();
        if (controller != null && controller.actor() == pc) {
            controller.Reset();
        }
    }

	public static boolean isWorldTickWand(int itemId) {
		return itemId == 40007 || itemId == 40412 || itemId == 40006 || itemId == 140006;
	}

	public static void do_clanjoin(User pc, CClanJoin cj) {
		int tx = cj.getX();
		int ty = cj.getY();
		int ox = pc.getX();
		int oy = pc.getY();
		int cx = Math.abs(ox - tx);
		int cy = Math.abs(oy - ty);
		int r = pc.getAttackRang();
		if (cx > r || cy > r)
			return;

		int h = GameUtils.calcheading(ox, oy, tx, ty);
		if (!pc.getMap().isUserPassable(ox, oy, h))
			return;

		pc.setHeading(pc.targetDirection(tx, ty));
		SC_AttackStatus.sendAndBroadcast(pc, 0, pc.getCurrentWeapon() + 1, false);
	}

    public boolean awaitTermination(long timeout, TimeUnit unit) throws InterruptedException {
        if (unit == null) throw new NullPointerException("unit");
        if (timeout < 0L) throw new IllegalArgumentException("timeout");
        final CIOSharedPacketWorkers workers = sharedPacketWorkers;
        final Thread current = Thread.currentThread();
        if (watchdogRunning || current == watchdogThread || workers != null && workers.isCurrentWorker())
            return false;
        for (CIOThread shard : shards) {
            if (current == shard.thread) return false;
        }
        final long budget = unit.toNanos(timeout);
        final long started = System.nanoTime();
        for (CIOThread shard : shards) {
            final Thread worker = shard.thread;
            if (worker == null) continue;
            while (worker.isAlive()) {
                final long remaining = budget - (System.nanoTime() - started);
                if (remaining <= 0L) return false;
                worker.join(Math.max(1L, remaining / 1_000_000L));
            }
        }
        if (workers != null && !workers.awaitTermination(started, budget)) return false;
        while (watchdogThread.isAlive()) {
            final long remaining = budget - (System.nanoTime() - started);
            if (remaining <= 0L) return false;
            watchdogThread.join(Math.max(1L, remaining / 1_000_000L));
        }
        return true;
    }

	public synchronized void shutdown() {
		watchdogRunning = false;
		LockSupport.unpark(watchdogThread);

		for (int i = 0; i < shardCount; i++) {
            if (shards[i] != null) {
                final CIOThread owner = shards[i];
                synchronized (owner) {
                    owner.running = false;
                }
                CSelectorTransport.OwnerDriver driver = owner.selectorDriver;
                if (driver != null && driver.active()) driver.wakeup();
                final Thread t = owner.thread;
                if (t != null) LockSupport.unpark(t);
            }
		}
        final CIOSharedPacketWorkers workers = sharedPacketWorkers;
        if (workers != null) workers.requestStop();
	}
}
