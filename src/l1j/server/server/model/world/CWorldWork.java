// 월드 작업을 즉시 실행하거나 지정한 시각과 주기에 맞춰 예약한다.
package l1j.server.server.model.world;

import java.util.ArrayDeque;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.function.LongConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.task.COwnedWork;

public final class CWorldWork {
    private static final COwnedWork WORK = new COwnedWork("RKern-World-",
            Math.clamp(Runtime.getRuntime().availableProcessors(), 4, 16), 32_768, 65_536);

    private CWorldWork() {
    }

    public static void execute(Runnable action) { WORK.execute(action); }
    public static boolean tryExecute(Runnable action) { return WORK.tryExecute(action); }

    public static CServerTimer schedule(Runnable action, long delayMs) {
        return WORK.schedule(action, delayMs);
    }

    public static CServerTimer schedule(Runnable action, long delayMs, Runnable onDiscard) {
        return CServerTimer.onceOnShard(WORK, Math.max(0, CIOThreadCallback.currentShardIndex()),
                action, delayMs, onDiscard);
    }

    public static CServerTimer scheduleRequired(Runnable action, long delayMs) {
        return WORK.scheduleRequired(action, delayMs);
    }

    private static CServerTimer scheduleOnWorldClock(Runnable action, long delayMs) {
        return CServerTimer.onceOnShard(WORK, 0, action, delayMs);
    }

    public static CServerTimer scheduleRequiredOnWorldClock(Runnable action, long delayMs) {
        final CServerTimer timer = scheduleOnWorldClock(action, delayMs);
        if (timer == null) throw new RejectedExecutionException("World timer unavailable");
        return timer;
    }

    public static CServerTimer scheduleAtFixedRate(Runnable action, long delayMs, long intervalMs) {
        return CServerTimer.fixedRateOnShard(WORK, 0, action, delayMs, intervalMs);
    }

    public static CServerTimer scheduleWithFixedDelay(Runnable action, long delayMs, long intervalMs) {
        return CServerTimer.fixedDelayOnShard(WORK, 0, action, delayMs, intervalMs);
    }

    public static void scheduleActorTimer(long identity, long delayMs, LongConsumer action,
            LongConsumer onAbandon) {
        if (identity == 0L || delayMs <= 0L || action == null) throw new IllegalArgumentException();
        new ActorTimer(identity, delayMs, action, onAbandon).arm();
    }

    public static void retryActorTimers() {
        int budget;
        synchronized (ActorTimer.PENDING) {
            budget = Math.min(ActorTimer.PENDING.size(), ActorTimer.BATCH);
        }
        while (budget-- > 0) {
            final ActorTimer timer;
            synchronized (ActorTimer.PENDING) {
                timer = ActorTimer.PENDING.pollFirst();
            }
            if (timer == null) return;
            if (timer.current() != null) timer.arm();
            else timer.releaseSlot();
        }
    }

    private static final class ActorTimer implements Runnable {
        private static final int LIMIT = 8192;
        private static final int BATCH = 64;
        private static final ArrayDeque<ActorTimer> PENDING = new ArrayDeque<>();
        private static final Logger LOG = Logger.getLogger(ActorTimer.class.getName());

        private final long identity;
        private final long deadlineNs;
        private final LongConsumer action;
        private final LongConsumer onAbandon;
        private static int reserved;
        private boolean hasSlot;
        private boolean deferred;

        ActorTimer(long identity, long delayMs, LongConsumer action, LongConsumer onAbandon) {
            this.identity = identity;
            this.action = action;
            this.onAbandon = onAbandon;
            deadlineNs = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delayMs);
        }

        private CNPC current() {
            return CWorld.getInstance().findObjectBySmartId(identity) instanceof CNPC npc
                    && !npc.isDestroyed() ? npc : null;
        }

        @Override public void run() {
            if (current() != null) action.accept(identity);
        }

        private synchronized void arm() {
            deferred = false;
            final long remaining = deadlineNs - System.nanoTime();
            final long delay = remaining <= 0 ? 1 : 1 + TimeUnit.NANOSECONDS.toMillis(remaining - 1);
            try {
                if (CServerTimer.onceOnShard(WORK, 0, this, delay, this::defer) == null) defer();
                else if (!deferred) releaseSlot();
            } catch (RuntimeException failure) {
                defer();
                LOG.log(Level.WARNING, "Actor timer registration failure id=" + identity, failure);
            }
        }

        private synchronized void defer() {
            if (deferred) return;
            deferred = true;
            synchronized (PENDING) {
                if (!WORK.isClosed() && (hasSlot || reserved < LIMIT)) {
                    if (!hasSlot) {
                        reserved++;
                        hasSlot = true;
                    }
                    PENDING.addLast(this);
                    return;
                }
            }
            abandon();
        }

        private void releaseSlot() {
            synchronized (PENDING) {
                if (hasSlot) {
                    reserved--;
                    hasSlot = false;
                }
            }
        }

        private void abandon() {
            releaseSlot();
            if (onAbandon != null) onAbandon.accept(identity);
            if (!WORK.isClosed())
                LOG.warning("Actor timer retry capacity exhausted id=" + identity);
        }

        static void stop() {
            while (true) {
                final ActorTimer timer;
                synchronized (PENDING) {
                    timer = PENDING.pollFirst();
                }
                if (timer == null) return;
                timer.abandon();
            }
        }
    }

    public static void stopAccepting() {
        WORK.stopAccepting();
        ActorTimer.stop();
    }

    public static boolean awaitDrained(long timeout, TimeUnit unit) throws InterruptedException {
        return WORK.awaitDrained(timeout, unit);
    }
}
