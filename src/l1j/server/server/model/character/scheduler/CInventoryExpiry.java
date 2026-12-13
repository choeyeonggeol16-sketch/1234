// 인벤토리의 기간제 아이템을 등록하고 만료를 처리한다.
package l1j.server.server.model.character.scheduler;

import java.sql.PreparedStatement;
import java.util.ArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CIOThreadCallback.WheelTask;

public final class CInventoryExpiry {

	private static final Logger LOG = Logger.getLogger(CInventoryExpiry.class.getName());
	private static volatile CInventoryExpiry INSTANCE;

	public static CInventoryExpiry getInstance() {
		if (INSTANCE == null) {
			synchronized (CInventoryExpiry.class) {
				if (INSTANCE == null) INSTANCE = new CInventoryExpiry();
			}
		}
		return INSTANCE;
	}

	private final IndexedExpiryHeap queue = new IndexedExpiryHeap();
    private final ConcurrentHashMap<User, ConcurrentHashMap<Integer, ExpiryTask>> byPc =
            new ConcurrentHashMap<>();
    private final ConcurrentHashMap<Integer, ExpiryTask> scheduled = new ConcurrentHashMap<>();
	private final AtomicBoolean running = new AtomicBoolean(false);
    private volatile boolean accepting = true;
    private final AtomicInteger activeRegistrations = new AtomicInteger();

    private boolean beginRegistration() {
        if (!accepting) return false;
        activeRegistrations.incrementAndGet();
        if (accepting) return true;
        activeRegistrations.decrementAndGet();
        return false;
    }

    private void endRegistration() { activeRegistrations.decrementAndGet(); }
    private static final int MAX_EXPIRY_PER_TICK = 32;
    private static final long TIMER_IDLE_MS = 250L;
    private volatile ExpiryTimer timer;

    private CInventoryExpiry() {}

    public synchronized void start() {
        if (!running.compareAndSet(false, true)) return;
        accepting = true;
        final ExpiryTimer next = new ExpiryTimer();
        timer = next;
        if (!CIOThreadCallback.getInstance().scheduleServerTimer(next, TIMER_IDLE_MS)) {
            timer = null;
            running.set(false);
            accepting = false;
            throw new IllegalStateException("Inventory expiry timer admission failed");
        }
    }

    public synchronized void stop() {
        accepting = false;
        running.set(false);
        timer = null;
        boolean interrupted = false;
        while (activeRegistrations.get() != 0) {
            LockSupport.parkNanos(1_000_000L);
            if (Thread.interrupted()) interrupted = true;
        }
        if (interrupted) Thread.currentThread().interrupt();
        queue.clear();
        scheduled.clear();
        byPc.clear();
    }

    private final class ExpiryTimer implements WheelTask {
        @Override public boolean isCancelled() { return timer != this || !running.get(); }
        @Override public void run() {
            if (isCancelled()) return;
            try {
                TimerExpired(this);
            } finally {
                if (!isCancelled() && !CIOThreadCallback.getInstance().scheduleServerTimer(
                        this, queue.nextDelayMs(TIMER_IDLE_MS))) {
                    if (!isCancelled()) LOG.severe("Inventory expiry timer rearm rejected");
                }
            }
        }
    }

	public void register(User pc) {
		if (pc == null || pc.isLogoutStarted() || pc.getInventory() == null) return;

		for (CItem item : pc.getInventory().getItems()) {
			if (item != null && item.HasEndTime()) {
				scheduleItem(pc, item);
			}
		}
	}

    private void indexTask(ExpiryTask task) {
        byPc.compute(task.pc, (pc, index) -> {
            if (index == null) index = new ConcurrentHashMap<>();
            index.put(task.item.getId(), task);
            return index;
        });
    }

    private void unindexTask(ExpiryTask task) {
        byPc.computeIfPresent(task.pc, (pc, index) -> {
            index.remove(task.item.getId(), task);
            return index.isEmpty() ? null : index;
        });
    }

    private void removeTask(ExpiryTask task) {
        if (scheduled.remove(task.item.getId(), task)) {
            queue.remove(task);
            unindexTask(task);
        }
    }

    public void scheduleItem(User pc, CItem item) {
        if (!accepting || pc == null || item == null || !item.HasEndTime()) return;
        synchronized (pc) {
            final ItemTime expiry = item.GetEndTimeValue();
            if (!accepting || pc.isLogoutStarted() || pc.is무인상점() || expiry == null) return;
            if (!beginRegistration()) return;
            try {
                final int itemId = item.getId();
                final long end = expiry.epochMillis();
                final int session = pc.getSessionStamp();
                final ExpiryTask published = scheduled.compute(itemId, (key, previous) -> {
                    if (previous != null && previous.pc == pc && previous.item == item
                            && previous.endTime == end && previous.sessionStamp == session) return previous;
                    if (previous != null) {
                        queue.remove(previous);
                        unindexTask(previous);
                    }
                    if (!accepting || pc.isLogoutStarted() || pc.is무인상점() || pc.getSessionStamp() != session)
                        return null;
                    final ExpiryTask task = new ExpiryTask(pc, item, end,
                            Math.max(1000L, end - System.currentTimeMillis()), session);
                    indexTask(task);
                    return task;
                });
                if (published != null && published.pendingPublication) publish(published);
            } finally {
                endRegistration();
            }
        }
    }

    private void publish(ExpiryTask task) {
        task.pendingPublication = false;
        queue.offer(task);
        if (scheduled.get(task.item.getId()) != task) queue.remove(task);
    }

    public void cancelItem(User pc, CItem item) {
        if (pc == null || item == null) return;
        synchronized (pc) {
            final ExpiryTask old = scheduled.get(item.getId());
            if (old != null && old.pc == pc && old.item == item) removeTask(old);
        }
    }

    public void unregister(User pc) {
        if (pc == null) return;
        synchronized (pc) {
            final ConcurrentHashMap<Integer, ExpiryTask> index = byPc.remove(pc);
            if (index == null) return;
            for (ExpiryTask task : index.values()) {
                if (scheduled.remove(task.item.getId(), task)) queue.remove(task);
            }
            index.clear();
        }
    }

    private void retryExpiry(ExpiryTask task, long delayMs) {
        synchronized (task.pc) {
            if (!accepting || task.pc.isLogoutStarted() || task.pc.is무인상점()
                    || task.pc.getSessionStamp() != task.sessionStamp) {
                removeTask(task);
                return;
            }
            if (!beginRegistration()) {
                removeTask(task);
                return;
            }
            try {
                final ExpiryTask published = scheduled.computeIfPresent(task.item.getId(), (key, current) -> {
                    if (current != task) return current;
                    if (!accepting || task.pc.isLogoutStarted() || task.pc.is무인상점()
                            || task.pc.getSessionStamp() != task.sessionStamp) {
                        unindexTask(task);
                        return null;
                    }
                    final ExpiryTask retry = new ExpiryTask(task.pc, task.item, task.endTime,
                            delayMs, task.sessionStamp);
                    indexTask(retry);
                    return retry;
                });
                if (published != null && published != task && published.pc == task.pc
                        && published.item == task.item && published.pendingPublication) publish(published);
            } finally {
                endRegistration();
            }
        }
    }

    private void TimerExpired(ExpiryTimer current) {
        for (int i = 0; i < MAX_EXPIRY_PER_TICK && !current.isCancelled(); i++) {
            final ExpiryTask task = queue.poll();
            if (task == null) break;
            if (scheduled.get(task.item.getId()) != task) continue;
            try {
                CIOThreadCallback.getInstance().completeWarehouseMove(
                        task.pc, task.sessionStamp,
                        () -> processExpiry(task),
                        failure -> {
                            if (failure != null) {
                                if (running.get()) LOG.log(Level.WARNING, "Expiry owner admission failed: " + task.item.getId(), failure);
                                retryExpiry(task, 2000L);
                            }
                        });
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Expiry owner dispatch rejected: " + task.item.getId(), failure);
                retryExpiry(task, 2000L);
            }
        }
    }

    private void processExpiry(ExpiryTask task) {
        final User pc = task.pc;
        final CItem item = task.item;
        if (!running.get() || scheduled.get(item.getId()) != task) return;
        if (pc.getSessionStamp() != task.sessionStamp) {
            removeTask(task);
            return;
        }
        if (pc.isLogoutStarted() || pc.getNetConnection() == null
                || !pc.getNetConnection().isConnected()
                || pc.getInventory().GetByServerID(item.getId()) != item) {
            removeTask(task);
            return;
        }
        final long now = System.currentTimeMillis();
        final ItemTime expiry = item.GetEndTimeValue();
        if (expiry == null) {
            removeTask(task);
            return;
        }
        if (expiry.epochMillis() > now) {
            rescheduleChangedDeadline(task, now);
            return;
        }
        if (item.getItemId() == CItemId.MERIN_CONTRACT
                || item.getItemId() == CItemId.KILLTON_CONTRACT
                || item.getItemId() == 80500) {
            processAtomicSpecialExpiry(task);
            return;
        }
        final var inventory = pc.getInventory();
        if (!inventory.tryBeginEquipmentChange()) {
            retryExpiry(task, 2000L);
            return;
        }
        try {
            if (!validateExpiryUnderReservation(task)) return;
            if (inventory.DeleteItemAmount(item) <= 0) {
                throw new IllegalStateException("Expiry debit was not accepted: " + item.getId());
            }
            handleSpecialItems(pc, item);
            SC_SystemMessage.send(pc, item.getName() + "의 사용시간이 만료 되어 소멸되었습니다.");
            LOG.info("[만료삭제] 캐릭터:" + pc.getName() + ", 아이템:" + item.getName());
            removeTask(task);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Expiry processing failed: " + item.getId(), failure);
            if (pc.getInventory().GetByServerID(item.getId()) == item) {
                retryExpiry(task, 5000L);
            } else {
                removeTask(task);
            }
        } finally {
            inventory.endEquipmentChange();
        }
    }

    private void rescheduleChangedDeadline(ExpiryTask task, long now) {
        final ItemTime expiry = task.item.GetEndTimeValue();
        if (expiry == null) { removeTask(task); return; }
        if (expiry.epochMillis() == task.endTime)
            retryExpiry(task, Math.max(1000L, expiry.epochMillis() - now));
        else scheduleItem(task.pc, task.item);
    }

    private boolean validateExpiryUnderReservation(ExpiryTask task) {
        final User pc = task.pc;
        final CItem item = task.item;
        if (scheduled.get(item.getId()) != task) return false;
        final var session = pc.getNetConnection();
        final ItemTime expiry = item.GetEndTimeValue();
        if (!pc.isItemTransferSession(session, task.sessionStamp)
                || pc.getInventory().GetByServerID(item.getId()) != item
                || expiry == null) {
            removeTask(task);
            return false;
        }
        final long now = System.currentTimeMillis();
        if (expiry.epochMillis() > now) {
            rescheduleChangedDeadline(task, now);
            return false;
        }
        return true;
    }

    private void processAtomicSpecialExpiry(ExpiryTask task) {
        final User pc = task.pc;
        final CItem item = task.item;
        final int template = item.getItemId();
        try (CInventoryTransaction tx = CInventoryTransaction.begin(pc, item.getId())) {
            if (!validateExpiryUnderReservation(task)) return;
            if (!tx.debit(item, item.getCount()))
                throw new IllegalStateException("Expired special item cannot be debited: " + item.getId());
            if (template == CItemId.MERIN_CONTRACT || template == CItemId.KILLTON_CONTRACT) {
                final int reward = template == CItemId.MERIN_CONTRACT
                        ? CItemId.MERIN_PIPE : CItemId.KILLTON_PIPE;
                if (tx.grant(reward, 1) == null)
                    throw new IllegalStateException("Expired contract reward unavailable: " + reward);
            } else {
                final int keyId = item.getKeyId();
                tx.requireTables("item_key_boss");
                tx.sql(con -> {
                    try (PreparedStatement ps = con.prepareStatement(
                            "DELETE FROM item_key_boss WHERE key_id=?")) {
                        ps.setInt(1, keyId);
                        ps.executeUpdate();
                    }
                });
            }
            tx.onFailure(() -> retryExpiry(task, 5000L));
            tx.commit(() -> {
                removeTask(task);
                if (template != 80500) SC_ServerMessage.send(pc, 1823);
                SC_SystemMessage.send(pc, item.getName() + "의 사용시간이 만료 되어 소멸되었습니다.");
                LOG.info("[만료삭제] 캐릭터:" + pc.getName() + ", 아이템:" + item.getName());
            });
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Expired special item transaction rejected: " + item.getId(), failure);
            retryExpiry(task, 5000L);
        }
    }

	private void handleSpecialItems(User pc, CItem item) {
		int itemId = item.getItemId();

		switch (itemId) {
        case 3000048:
            SC_ServerMessage.send(pc, 1823);
            break;
		default:
			cleanupExpiredDoll(pc, item);
			break;
		}
	}

	private void cleanupExpiredDoll(User pc, CItem item) {
		if (item.getItemId() >= 30022 && item.getItemId() <= 30025) {
			for (CMagicDoll doll : pc.getDollList().values()) {
				if (doll != null && item.getId() == doll.getItemObjId()) {
					doll.deleteDoll(false);
					SC_SkillIconGFX.send(pc, 56, 0);
				}
			}
		}
	}

    private static final class IndexedExpiryHeap {
        private final ArrayList<ExpiryTask> heap = new ArrayList<>();

        synchronized void offer(ExpiryTask task) {
            task.heapIndex = heap.size();
            heap.add(task);
            siftUp(task.heapIndex);
        }

        synchronized boolean remove(ExpiryTask task) {
            final int index = task.heapIndex;
            if (index < 0 || index >= heap.size() || heap.get(index) != task)
                return false;
            removeAt(index);
            return true;
        }

        synchronized int size() { return heap.size(); }

        synchronized ExpiryTask poll() {
            if (heap.isEmpty() || heap.get(0).expiryTime > System.currentTimeMillis()) return null;
            final ExpiryTask first = heap.get(0);
            removeAt(0);
            return first;
        }

        synchronized long nextDelayMs(long idleMs) {
            if (heap.isEmpty()) return idleMs;
            return Math.max(1L, Math.min(idleMs, heap.get(0).expiryTime - System.currentTimeMillis()));
        }

        synchronized void clear() {
            for (int i = 0; i < heap.size(); i++) heap.get(i).heapIndex = -1;
            heap.clear();
        }

        private void removeAt(int index) {
            final int lastIndex = heap.size() - 1;
            final ExpiryTask removed = heap.get(index);
            final ExpiryTask last = heap.remove(lastIndex);
            removed.heapIndex = -1;
            if (index == lastIndex) return;
            heap.set(index, last);
            last.heapIndex = index;
            if (index > 0 && heap.get((index - 1) >>> 1).expiryTime > last.expiryTime)
                siftUp(index);
            else siftDown(index);
        }

        private void siftUp(int index) {
            final ExpiryTask entry = heap.get(index);
            while (index > 0) {
                final int parent = (index - 1) >>> 1;
                final ExpiryTask p = heap.get(parent);
                if (p.expiryTime <= entry.expiryTime) break;
                heap.set(index, p);
                p.heapIndex = index;
                index = parent;
            }
            heap.set(index, entry);
            entry.heapIndex = index;
        }

        private void siftDown(int index) {
            final int size = heap.size();
            final ExpiryTask entry = heap.get(index);
            final int half = size >>> 1;
            while (index < half) {
                int child = (index << 1) + 1;
                ExpiryTask c = heap.get(child);
                if (child + 1 < size && heap.get(child + 1).expiryTime < c.expiryTime)
                    c = heap.get(++child);
                if (entry.expiryTime <= c.expiryTime) break;
                heap.set(index, c);
                c.heapIndex = index;
                index = child;
            }
            heap.set(index, entry);
            entry.heapIndex = index;
        }
    }

	private static final class ExpiryTask {
		final User pc;
		final CItem item;
        final long expiryTime;
        final long endTime;
        final int sessionStamp;
        int heapIndex = -1;
        boolean pendingPublication = true;

        ExpiryTask(User pc, CItem item, long endTime, long delayMs) {
            this(pc, item, endTime, delayMs, pc.getSessionStamp());
        }

        ExpiryTask(User pc, CItem item, long endTime,
                   long delayMs, int sessionStamp) {
            this.pc = pc;
            this.item = item;
            this.endTime = endTime;
            this.sessionStamp = sessionStamp;
            final long now = System.currentTimeMillis();
            this.expiryTime = delayMs > Long.MAX_VALUE - now
                    ? Long.MAX_VALUE : now + delayMs;
        }

	}
}
