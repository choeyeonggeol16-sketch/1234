package l1j.server.server.model.network.thread;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.jctools.queues.MpmcArrayQueue;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.CNpcMaker;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CEquipmentTimer;
import l1j.server.server.model.character.action.CCreatureController;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback.CIOThread;
import l1j.server.server.model.network.thread.CIOThreadCallback.NetworkTimeoutTask;
import l1j.server.server.model.network.thread.CIOThreadCallback.TaskHandle;
import l1j.server.server.model.network.thread.CIOThreadCallback.WheelTask;
import l1j.server.server.model.network.thread.CIOThreadCallback.RetainedWheelTask;

public final class CThreadLocalTimer {
    private static final Logger LOGGER = Logger.getLogger(CIOThreadCallback.class.getName());
    private static final MpmcArrayQueue<Node> NODE_POOL = new MpmcArrayQueue<>(32768);
    private static final MpmcArrayQueue<CSlot> SLOT_POOL = new MpmcArrayQueue<>(4096);
    private static final int SMALL_POOLED_SLOT_CAPACITY = 256;
    private static final int MAX_LARGE_POOLED_SLOTS = 64;
    private static final AtomicInteger LARGE_POOLED_SLOTS = new AtomicInteger();
    private static final int INITIAL_DISTANT_CAPACITY = 32;
    private static final int STALE_SCAN_BUDGET = 256;

	private static final byte KIND_GENERIC = 0;
	private static final byte KIND_ACTION = 1;
	private static final byte KIND_ITEM = 2;
	private static final byte KIND_NPC_MAKER = 3;
	private static final byte KIND_CHARACTER_SKILL = 5;
	private static final byte KIND_NPC_TIMER = 7;
    private static final byte KIND_PC_TELEPORT = 8;
    private static final byte KIND_EQUIPMENT = 9;
    private static final byte KIND_PC_VIOLET = 10;
    private static final byte KIND_PC_OBSERVER = 11;

    final int tickMs;
    final CSlot[] buckets;
    final CIOThread owner;
    private final int size;
    private int cursor;
    private long tickAtMs;
    
    private boolean closed;
    
    private Node[] distant = new Node[INITIAL_DISTANT_CAPACITY];
    private int distantSize;
    private int distantScanIndex;

    CThreadLocalTimer(int tickMs, int size, CIOThread owner) {
        if (tickMs <= 0 || size < 2) throw new IllegalArgumentException();
        this.tickMs = tickMs;
        this.size = size;
        this.owner = owner;
        this.buckets = new CSlot[size];
        this.tickAtMs = CIOThread.nowMs();
    }

    /** No publication until kind, identity, generation and payload are set. */
    private Node obtainNode(long delayMs) {
        Node node = NODE_POOL.poll();
        if (node == null) node = new Node();
        final long now = CIOThread.nowMs();
        final long delay = Math.max(1L, delayMs);
        node.dueMs = now > Long.MAX_VALUE - delay ? Long.MAX_VALUE : now + delay;
        return node;
    }

    /** Must be called with wheel monitor held after full node initialization. */
    private void publish(Node node) {
        if (closed || (node.handle != null && node.handle.isCancelled())
                || (node.payload instanceof CServerTimer timer && timer.isCancelled())) {
            if (node.handle != null) node.handle.cancel();
            recycleNode(node);
            return;
        }
        long remaining = node.dueMs - tickAtMs;
        if (remaining <= 0L) remaining = 1L;
        long ticks = 1L + (remaining - 1L) / tickMs;
        if (ticks >= size) {
            pushDistant(node);
            return;
        }
        final int slot = (cursor + (int) ticks) % size;
        CSlot head = buckets[slot];
        if (head == null || head.count == 1000) {
            CSlot next = SLOT_POOL.poll();
            if (next == null) next = new CSlot();
            else if (next.entries.length > SMALL_POOLED_SLOT_CAPACITY) LARGE_POOLED_SLOTS.decrementAndGet();
            next.next = head;
            buckets[slot] = next;
            head = next;
        }
        head.add(node);
    }

    private void pushDistant(Node node) {
        int i = distantSize;
        if (i == distant.length) {
            Node[] extended = new Node[i << 1];
            System.arraycopy(distant, 0, extended, 0, i);
            distant = extended;
        }
        distantSize = i + 1;
        siftDistantUp(i, node);
        // Cancellation may have run just before this node published its wheel.
        final TaskHandle handle = node.handle;
        if (handle != null) {
            handle.distantWheel = this;
            if (handle.isCancelled()) recycleNode(removeDistant(handle.distantIndex));
        }
    }

    private void setDistant(int index, Node node) {
        distant[index] = node;
        if (node.payload instanceof CServerTimer timer) timer.distantIndex = index;
        if (node.handle != null) node.handle.distantIndex = index;
    }

    private void siftDistantUp(int i, Node node) {
        while (i != 0) {
            final int parent = (i - 1) >>> 1;
            Node other = distant[parent];
            if (other.dueMs <= node.dueMs) break;
            setDistant(i, other);
            i = parent;
        }
        setDistant(i, node);
    }

    private Node removeDistant(int index) {
        final Node removed = distant[index];
        if (removed.payload instanceof CServerTimer timer) timer.distantIndex = -1;
        if (removed.handle != null) {
            removed.handle.distantIndex = -1;
            removed.handle.distantWheel = null;
        }
        final Node last = distant[--distantSize];
        distant[distantSize] = null;
        if (index == distantSize) return removed;
        if (index > 0 && last.dueMs < distant[(index - 1) >>> 1].dueMs) {
            siftDistantUp(index, last);
            return removed;
        }
        int i = index;
        while (true) {
            final int left = (i << 1) + 1;
            if (left >= distantSize) break;
            final int right = left + 1;
            final int child = right < distantSize && distant[right].dueMs < distant[left].dueMs
                    ? right : left;
            if (last.dueMs <= distant[child].dueMs) break;
            setDistant(i, distant[child]);
            i = child;
        }
        setDistant(i, last);
        return removed;
    }

    synchronized void cancelDistant(CServerTimer timer) {
        final int index = timer.distantIndex;
        if (index >= 0) recycleNode(removeDistant(index));
    }

    synchronized void cancelDistant(TaskHandle handle) {
        if (handle.distantWheel == this) recycleNode(removeDistant(handle.distantIndex));
    }

    /** Scan beyond the next deadline so live timers do not pin cancelled work behind them. */
    private void removeStaleDistant() {
        int remaining = Math.min(distantSize, STALE_SCAN_BUDGET);
        while (remaining-- > 0 && distantSize != 0) {
            if (distantScanIndex >= distantSize) distantScanIndex = 0;
            if (isStaleDistantTimer(distant[distantScanIndex])) {
                final Node stale = removeDistant(distantScanIndex);
                // Bulk cancellations should release the nodes as well as their payloads.
                if (stale.kind == KIND_GENERIC) recycleNode(stale);
            } else {
                distantScanIndex++;
            }
        }
    }

    private static boolean isStaleDistantTimer(Node node) {
        if (node.kind == KIND_ITEM) {
            final Object object = CWorld.getInstance().findObjectBySmartId(node.l0);
            return !(object instanceof L1ItemInstance item) || !item.isItemTimerCurrent(node.p0, node.p1);
        }
        if (node.kind == KIND_NPC_MAKER) {
            return !((CNpcMaker) node.payload).isNpcMakerTimerCurrent(node.p0, node.p1);
        }
        if (node.kind == KIND_NPC_TIMER) {
            return !(CWorld.getInstance().findObjectBySmartId(node.l0) instanceof L1NpcInstance);
        }
        return node.kind == KIND_GENERIC && node.payload instanceof NetworkTimeoutTask timeout
                && timeout.isCancelled();
    }

    private void shrinkDistantIfSparse() {
        final int capacity = distant.length;
        if (capacity <= INITIAL_DISTANT_CAPACITY || distantSize > (capacity >>> 2)) return;
        int reduced = capacity >>> 1;
        while (reduced > INITIAL_DISTANT_CAPACITY && distantSize <= (reduced >>> 2)) reduced >>>= 1;
        distant = Arrays.copyOf(distant, reduced);
    }

    /** Long-timer -> near wheel promotion during this shard's tick. */
    private void promoteDistant() {
        final long window = (long) (size - 1) * tickMs;
        final long threshold = tickAtMs > Long.MAX_VALUE - window
                ? Long.MAX_VALUE : tickAtMs + window;
        while (distantSize != 0 && distant[0].dueMs <= threshold) {
            final Node node = removeDistant(0);
            if (isStaleDistantTimer(node)) {
                if (node.kind == KIND_GENERIC) recycleNode(node);
            } else if (node.handle != null && node.handle.isCancelled()) {
                recycleNode(node);
            } else {
                publish(node);
            }
        }
    }

	synchronized void schedule(
			long delayMs,
			WheelTask task,
			TaskHandle handle) {

		if (task == null || delayMs <= 0L) {
			return;
		}

		final Node node =
				obtainNode(delayMs);

		node.kind = KIND_GENERIC;
        if (task instanceof RetainedWheelTask retained) retained.retainWheelReference();
		node.payload = task;
		node.handle = handle;
        publish(node);
    }

    /** Aura deliveries carry their own session identity and use only the wheel lock. */
    synchronized boolean schedulePartyAura(long delayMs, WheelTask task) {
        if (closed || !owner.running) return false;
        schedule(delayMs, task, null);
        return true;
    }

    synchronized boolean scheduleEquipmentTick(long delayMs, CEquipmentTimer timer, long generation) {
        if (closed) return false;
        final Node node = obtainNode(delayMs);
        node.kind = KIND_EQUIPMENT;
        node.payload = timer;
        node.l0 = generation;
        publish(node);
        return true;
    }

    synchronized boolean scheduleVioletBoy(long delayMs, L1PcInstance pc, int session, long phaseDeadlineMs) {
        if (closed || !owner.running || !CServerTimer.ownerSignalsOpen()) return false;
        final Node node = obtainNode(delayMs);
        node.kind = KIND_PC_VIOLET;
        node.payload = pc;
        node.p0 = session;
        // The wheel can retry delivery at a new dueMs without moving the old one-second phase.
        node.l0 = phaseDeadlineMs;
        publish(node);
        return true;
    }

    synchronized boolean scheduleObserver(long delayMs, long smartId, int session, int generation) {
        if (closed || !owner.running || !CServerTimer.ownerSignalsOpen()) return false;
        final Node node = obtainNode(delayMs);
        node.kind = KIND_PC_OBSERVER;
        node.l0 = smartId;
        node.p0 = session;
        node.p1 = generation;
        publish(node);
        return true;
    }

	synchronized void scheduleAction(
			long delayMs,
			CCreatureController controller,
			int timerId,
			int generation,
			int expectedSession) {

		final Node node =
				obtainNode(delayMs);

		node.kind = KIND_ACTION;
		node.payload = controller;
		node.p0 = timerId;
		node.p1 = generation;
		node.l0 = expectedSession;
        publish(node);
    }

    synchronized void scheduleTeleport(long delayMs, long smartId,
            int expectedSession, int expectedEpoch) {
        final Node node = obtainNode(delayMs);
        node.kind = KIND_PC_TELEPORT;
        node.l0 = smartId;
        node.p0 = expectedSession;
        node.p1 = expectedEpoch;
        publish(node);
    }

	synchronized void scheduleNpcTimer(
			long delayMs,
			long smartId,
			int timerId,
			int generation) {

		final Node node =
				obtainNode(delayMs);

		node.kind = KIND_NPC_TIMER;
		node.l0 = smartId;
		node.p0 = timerId;
		node.p1 = generation;
        publish(node);
    }

	synchronized void scheduleItem(
			long delayMs,
			long smartId,
			int timerId,
			int generation) {

        if (closed || !owner.running)
            throw new java.util.concurrent.RejectedExecutionException("Item timer wheel stopped");
		final Node node =
				obtainNode(delayMs);

		node.kind = KIND_ITEM;
		node.l0 = smartId;
		node.p0 = timerId;
		node.p1 = generation;
        publish(node);
    }

	synchronized void scheduleNpcMaker(
			long delayMs,
			CNpcMaker maker,
			int timerId,
			int generation) {
        if (maker == null || maker.isRetired()) return;

		final Node node =
				obtainNode(delayMs);

		node.kind = KIND_NPC_MAKER;
		node.payload = maker;
		node.p0 = timerId;
		node.p1 = generation;
        publish(node);
    }


	synchronized void scheduleCharacterSkill(
			long delayMs,
			L1Character actor,
			int generation) {

		final Node node =
				obtainNode(delayMs);

		node.kind = KIND_CHARACTER_SKILL;
		node.payload = actor;
		node.p0 = generation;
		if (actor instanceof L1PcInstance pc) node.p1 = pc.getSessionStamp();
        publish(node);
    }

    void tick(CIOThread owner) {
        final CSlot first;
        synchronized (this) {
            cursor = cursor + 1 == size ? 0 : cursor + 1;
            tickAtMs = owner.lastWheelAtMs;
            first = buckets[cursor];
            buckets[cursor] = null;
            removeStaleDistant();
            promoteDistant();
            shrinkDistantIfSparse();
        }
        CSlot slot = first;
        while (slot != null) {
            final CSlot nextSlot = slot.next;
            for (int i = 0, count = slot.count; i < count; i++) {
                final Node cur = slot.entries[i];
                slot.entries[i] = null;
            if (!owner.running) {
                discardStoppedNode(cur);
                continue;
            }
			if (cur.kind == KIND_GENERIC
					&& cur.handle != null
					&& cur.handle.isCancelled()) {

				recycleNode(cur);
                continue;
			}

            if (cur.dueMs > owner.lastWheelAtMs) {
                synchronized (this) {
                    publish(cur);
                }
                continue;
            }

			boolean retryAction = false; // serializer capacity: retry without losing timer
			CUserSocket.beginSendBurst();
			try {
				if (cur.kind == KIND_ACTION) {
					final CCreatureController controller = (CCreatureController) cur.payload;
					final L1PcInstance pc = controller == null ? null : controller.actor();
					if (pc != null && pc.getSessionStamp() == (int) cur.l0
							&& controller.actor() == pc
							&& controller.ownerShardIndex() == owner.idx) {
						retryAction = !controller.AddExecutableTimer(cur.p0, cur.p1);
					}
                } else if (cur.kind == KIND_ITEM) {
                    final Object item = CWorld.getInstance().findObjectBySmartId(cur.l0);
                    if (item instanceof L1ItemInstance live
                            && live.isItemTimerCurrent(cur.p0, cur.p1)) {
                        // Saturation: keep the same timer node for next tick.
                        // CWorld rechecks identity and the tile rechecks generation.
                        retryAction = !CWorld.getInstance().AsyncItemTimer(live, cur.p0, cur.p1);
                    }
				} else {
                    retryAction = dispatch(owner, cur);
				}
			} catch (Throwable t) {
				LOGGER.log(
						Level.SEVERE,
						"[CIOThread] wheel task failure; owner survives"
								+ " kind=" + cur.kind,
						t);
			} finally {
				CUserSocket.endSendBurst();
			}

            if (retryAction) {
                synchronized (this) {
                    final long base = Math.max(tickAtMs, CIOThread.nowMs());
                    cur.dueMs = base > Long.MAX_VALUE - tickMs
                            ? Long.MAX_VALUE : base + tickMs;
                    publish(cur);
                }
            } else {
                recycleNode(cur);
            }
            }
            recycleSlot(slot);
            slot = nextSlot;
        }
    }

	private boolean dispatch(
			CIOThread owner,
			Node node) {

		switch (node.kind) {
		case KIND_GENERIC: {
			final WheelTask task =
					(WheelTask) node.payload;

			if (task != null && !task.isCancelled()) {
				task.run();
			}
			return false;
		}

        case KIND_EQUIPMENT: {
            ((CEquipmentTimer) node.payload).timerExpired(node.l0);
            return false;
        }

        case KIND_PC_VIOLET: {
            final L1PcInstance pc = (L1PcInstance) node.payload;
            if (!CServerTimer.ownerSignalsOpen() || !pc.VioletBoyTimerCurrent(node.p0, node.l0)) return false;
            final CCreatureController controller = pc.getCreatureController();
            return controller != null && controller.actor() == pc
                    && !controller.AddExecutableVioletBoy(pc, node.p0, owner.idx, node.l0);
        }

        case KIND_PC_OBSERVER:
            return owner.dispatchObserver(node.l0, node.p0, node.p1);

        case KIND_PC_TELEPORT: {
            final Object obj = CWorld.getInstance().findObjectBySmartId(node.l0);
            if (obj instanceof L1PcInstance pc && pc.getSessionStamp() == node.p0
                    && pc.teleportTimerEpoch() == node.p1
                    && CIOThreadCallback.getInstance().shardOf(pc) == owner) {
                final CCreatureController controller = pc.getCreatureController();
                return controller != null && controller.actor() == pc
                        && !controller.AddExecutableTeleport(pc, node.p0, node.p1);
            }
            return false;
        }

		case KIND_NPC_TIMER: {
			final Object obj =
					CWorld.getInstance()
							.findObjectBySmartId(
									node.l0);

            if (obj instanceof L1NpcInstance) {
                final CNPCServer npcServer = CNPCServer.getInstance();
                return npcServer.isRunning() && !npcServer.postNpcTimer((L1NpcInstance) obj,
                        node.l0, node.p0, node.p1);
            }
            return false;
		}


		case KIND_NPC_MAKER: {
			final CNpcMaker maker =
					(CNpcMaker) node.payload;

            if (maker != null && maker.isNpcMakerTimerCurrent(node.p0, node.p1)) {
                final CNPCServer npcServer = CNPCServer.getInstance();
                return npcServer.isRunning() && !npcServer.postMakerTimer(maker, node.p0, node.p1);
            }
            return false;
		}


		case KIND_CHARACTER_SKILL: {
			final L1Character actor =
					(L1Character) node.payload;

			final int generation =
					node.p0;

            if (actor == null || owner == null
                    || !actor.skillEffectHeartbeatValid(generation)) return false;
            if (actor instanceof L1PcInstance pc) {
                if (pc.getSessionStamp() != node.p1
                        || CIOThreadCallback.getInstance().shardOf(pc) != owner) return false;
                final CCreatureController controller = pc.getCreatureController();
                return controller != null && controller.actor() == pc
                        && !controller.AddExecutableSkillHeartbeat(pc, node.p1, generation);
            }

            if (actor instanceof L1NpcInstance) {
                // Do not release the heartbeat generation merely because
                // the NPC event pool is saturated: retry this SAME wheel node.
                final CNPCServer npcServer = CNPCServer.getInstance();
                if (npcServer.postNpcSkillHeartbeat((L1NpcInstance) actor, generation)) return false;
                if (npcServer.isRunning()) return true;
                actor.skillEffectHeartbeatRelease(generation);
                return false;
            }

			long nextDelay = 0L;

			try {
				nextDelay =
						actor.skillEffectHeartbeatTick(
								generation);
			} catch (Throwable t) {
				LOGGER.log(
						Level.SEVERE,
						"Uncaught exception in character skill heartbeat",
						t);
			}

			if (nextDelay <= 0L
					|| !actor.skillEffectHeartbeatValid(generation)) {

				actor.skillEffectHeartbeatRelease(
						generation);
				return false;
			}

			owner.onCharacterSkillHeartbeatSchedule(
					nextDelay,
					actor,
					generation);
			return false;
		}

		default:
			return false;
		}
	}

    // On stop, a scheduled callback must not retain PCs/NPCs/Spawn and
    // active timer handles. Reuse the same pooled nodes, no new executor.
    void discardOnShutdown() {
        final CSlot[] pending;
        synchronized (this) {
            closed = true;
            pending = buckets.clone();
            java.util.Arrays.fill(buckets, null);
        }
        for (CSlot bucket : pending) {
            CSlot slot = bucket;
            while (slot != null) {
                final CSlot next = slot.next;
                for (int j = 0; j < slot.count; j++) {
                    final Node node = slot.entries[j];
                    slot.entries[j] = null;
                    discardStoppedNode(node);
                }
                recycleSlot(slot);
                slot = next;
            }
        }
        for (;;) {
            final Node node;
            synchronized (this) {
                if (distantSize == 0) {
                    shrinkDistantIfSparse();
                    break;
                }
                node = removeDistant(0);
            }
            discardStoppedNode(node);
        }
    }

    // One failing callback must not strand other deadlines, their permits or the
    // owner's actor states. Call outside the wheel monitor, including on stop mid-tick.
    private void discardStoppedNode(Node node) {
        try {
            try {
                if (node.handle != null) node.handle.cancel();
                if (node.payload instanceof CServerTimer timer) timer.discard();
            } finally {
                recycleNode(node);
            }
        } catch (Throwable failure) {
            LOGGER.log(Level.SEVERE, "[CIO-TIMER] shutdown cleanup failed", failure);
        }
    }

	private void recycleNode(Node node) {
        final Object task = node.kind == KIND_GENERIC ? node.payload : null;
		node.clear();
        if (task instanceof RetainedWheelTask retained) retained.releaseWheelReference();
		NODE_POOL.offer(node);
	}

    private static void recycleSlot(CSlot slot) {
        slot.clear();
        if (slot.entries.length <= SMALL_POOLED_SLOT_CAPACITY) {
            SLOT_POOL.offer(slot);
        } else if (LARGE_POOLED_SLOTS.getAndIncrement() >= MAX_LARGE_POOLED_SLOTS || !SLOT_POOL.offer(slot)) {
            LARGE_POOLED_SLOTS.decrementAndGet();
        }
    }

	static final class Node {
		byte kind;
		Object payload;
		TaskHandle handle;
		long l0;
		int p0;
		int p1;
		long dueMs;

		void clear() {
			kind = KIND_GENERIC;
			payload = null;
			handle = null;
			l0 = 0L;
			p0 = 0;
			p1 = 0;
			dueMs = 0L;
		}
	}

    // Each slot stores up to 1,000 callbacks.
    // Allocate backing references lazily, preserving memory at low load.
    static final class CSlot {
        CThreadLocalTimer.Node[] entries = new CThreadLocalTimer.Node[16];
        int count;
        CSlot next;

        void add(CThreadLocalTimer.Node node) {
            if (count == entries.length) {
                final int capacity = Math.min(1000, entries.length << 1);
                final CThreadLocalTimer.Node[] expanded = new CThreadLocalTimer.Node[capacity];
                System.arraycopy(entries, 0, expanded, 0, count);
                entries = expanded;
            }
            entries[count++] = node;
        }

        void clear() {
            next = null;
            count = 0;
        }
    }
}
