package l1j.server.server.model.world.event;

import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.CWorldWork;

/** Registry and deadline dispatch using the existing CIO wheel and world work admission. */
public final class CEventManager {
    private static final Logger LOG = Logger.getLogger(CEventManager.class.getName());
    private static final long RETRY_MS = 1_000L;
    private static final CEventManager INSTANCE = new CEventManager();

    private final Set<Registration> refused = ConcurrentHashMap.newKeySet();
    private volatile Map<String, Registration> events = Map.of();
    private volatile boolean running;
    private boolean stopped;

    private CEventManager() {}

    public static CEventManager getInstance() { return INSTANCE; }

    public synchronized void Init() {
        if (running || stopped) return;
        running = true;
        for (Registration registration : events.values()) registration.start();
    }

    public CEvent GetEvent(String id) {
        final Registration registration = events.get(id);
        return registration == null ? null : registration.event;
    }

    public List<CEvent> GetEvents(CEvent.Type type) {
        return events.values().stream().map(registration -> registration.event)
                .filter(event -> event.GetEventType() == type).toList();
    }

    boolean IsFieldOpen(int mapId) {
        for (Registration registration : events.values()) {
            if (registration.event instanceof CFieldCycle field && field.IsOpenOn(mapId)) return true;
        }
        return false;
    }

    public synchronized boolean SetEventEnable(String id, boolean enabled) {
        final Registration registration = events.get(id);
        if (registration == null || stopped) return false;
        registration.setEnabled(enabled);
        return true;
    }

    public synchronized boolean Reload(CEvent event) {
        return ReloadAll(event.GetEventId(), List.of(event), () -> {});
    }

    /**
     * Replace one source's complete validated definition set. The loader publishes
     * its corresponding immutable NPC/config view before any replacement timer runs.
     */
    public synchronized boolean ReloadAll(String source, Collection<? extends CEvent> definitions,
            Runnable publish) {
        if (stopped) return false;
        final Map<String, Registration> old = new HashMap<>();
        final Map<String, Registration> next = new LinkedHashMap<>();
        events.forEach((id, existing) -> {
            if (existing.source.equals(source)) old.put(id, existing);
            else next.put(id, existing);
        });
        for (CEvent definition : definitions) {
            final String id = definition.GetEventId();
            if (next.putIfAbsent(id, new Registration(source, definition)) != null)
                throw new IllegalArgumentException("Duplicate event id " + id);
        }
        // Quiesce the old generation before taking its state. If staging or
        // publication fails, restore its existing deadlines without reinitializing it.
        final Map<String, Registration> staged = Collections.unmodifiableMap(next);
        boolean published = false;
        try {
            for (Registration previous : old.values()) previous.suspend();
            for (Registration previous : old.values()) {
                previous.copyTo(next.get(previous.event.GetEventId()));
            }
            publish.run();
            events = staged;
            published = true;
        } finally {
            if (!published) {
                for (Registration previous : old.values()) previous.resume();
            }
        }
        for (Registration previous : old.values()) {
            previous.retire(next.get(previous.event.GetEventId()));
        }
        if (running) {
            for (Registration registration : next.values()) {
                if (registration.source.equals(source)) registration.start();
            }
        }
        return true;
    }

    public synchronized void Stop() {
        if (stopped) return;
        stopped = true;
        running = false;
        CFieldReturn.Stop();
        for (Registration registration : events.values()) registration.shutdown();
        events = Map.of();
        refused.clear();
    }

    /** Called by the existing wall clock only on a real clock adjustment. */
    public void OnWallClockAdjusted() {
        if (!running) return;
        for (Registration registration : events.values()) {
            if (registration.event.usesWallClock()) registration.clockAdjusted();
        }
    }

    /** The existing clock retries rejected wheel admission only while a slot needs it. */
    public void RetryTimers() {
        if (!running) return;
        for (Registration registration : refused) registration.retry();
        CFieldReturn.Retry();
    }

    private final class Registration {
        private final String source;
        private final CEvent event;
        private boolean enabled;
        private boolean initialized;
        private boolean suspended;
        private boolean retired;
        private long deadline = CEvent.DONE;
        private volatile long generation;
        private CServerTimer timer;

        Registration(String source, CEvent event) {
            this.source = source;
            this.event = event;
            this.enabled = event.ShouldBeRegistered();
        }

        synchronized void start() {
            if (!running || !enabled || suspended || retired || initialized) return;
            final long first;
            try {
                first = event.Init(event.now());
            } catch (RuntimeException | LinkageError failure) {
                LOG.log(Level.WARNING, "Event initialization failed: " + event.GetEventId(), failure);
                arm(event.now() + RETRY_MS);
                return;
            }
            initialized = true;
            arm(first);
        }

        synchronized void setEnabled(boolean value) {
            if (enabled == value) return;
            enabled = value;
            if (value) start();
            else {
                cancel();
                initialized = false;
                stopDomain(false);
            }
        }

        synchronized void suspend() {
            suspended = true;
            cancel();
        }

        synchronized void resume() {
            if (!suspended) return;
            suspended = false;
            arm(deadline);
        }

        synchronized void copyTo(Registration replacement) {
            if (compatible(replacement)) {
                if (replacement.event == event) throw new IllegalArgumentException("Event definition reused: "
                        + event.GetEventId());
                replacement.enabled = enabled && replacement.enabled;
                replacement.event.Reload(event);
            }
        }

        synchronized void retire(Registration replacement) {
            retired = true;
            if (!compatible(replacement)) stopDomain(false);
            else {
                try {
                    event.ReplacedBy(replacement.event);
                } catch (RuntimeException | LinkageError failure) {
                    LOG.log(Level.WARNING, "Event replacement cleanup failed: " + event.GetEventId(), failure);
                }
            }
        }

        synchronized void shutdown() {
            enabled = false;
            cancel();
            stopDomain(true);
        }

        private boolean compatible(Registration replacement) {
            return replacement != null && replacement.event.getClass() == event.getClass();
        }

        synchronized void clockAdjusted() {
            if (!running || !enabled || suspended || retired || !initialized || deadline == CEvent.DONE) return;
            cancel();
            arm(event.now());
        }

        synchronized void retry() {
            if (!refused.remove(this) || !running || !enabled || suspended || retired
                    || (timer != null && !timer.isCancelled())) return;
            arm(deadline);
        }

        private void arm(long target) {
            deadline = target;
            if (!running || !enabled || suspended || retired || event.IsAllDone(target)) return;
            final long token = ++generation;
            final long delay = Math.max(1L, target - event.now());
            timer = CWorldWork.schedule(() -> TimerExpired(token), delay, () -> {
                // The wheel can discard a previously admitted timer when a
                // worker retry cannot get back onto the wheel.
                if (running && generation == token) refused.add(this);
            });
            if (timer == null) refused.add(this);
        }

        private synchronized void TimerExpired(long token) {
            if (!running || !enabled || suspended || retired || generation != token) return;
            timer = null;
            final long now = event.now();
            if (!event.InMyTick(now, deadline)) {
                arm(deadline);
                return;
            }
            if (!initialized) {
                start();
                return;
            }
            try {
                arm(event.DoTickAction(now));
            } catch (RuntimeException | LinkageError failure) {
                LOG.log(Level.WARNING, "Event failed: " + event.GetEventId(), failure);
                arm(event.now() + RETRY_MS);
            }
        }

        private void cancel() {
            ++generation;
            if (timer != null) timer.cancel();
            timer = null;
            refused.remove(this);
        }

        private void stopDomain(boolean shutdown) {
            try {
                if (shutdown) event.Stop();
                else event.Deactivate();
            } catch (RuntimeException | LinkageError failure) {
                LOG.log(Level.WARNING, "Event shutdown failed: " + event.GetEventId(), failure);
            }
        }
    }
}
