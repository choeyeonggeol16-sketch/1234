package l1j.server.server.model.world.event;

import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.TimeUnit;

/** The next open/close boundary for the union of a world's operating windows. */
public abstract class CEvent_World extends CEvent {
    private static final ZoneOffset KST = ZoneOffset.ofHours(9);
    private static final long WEEK_MS = TimeUnit.DAYS.toMillis(7L);
    private final List<TimePeriodInfo> periods;

    protected CEvent_World(String id, Type type, List<TimePeriodInfo> periods) {
        super(id, type, true);
        this.periods = List.copyOf(periods);
        if (periods.isEmpty()) throw new IllegalArgumentException("No event windows for " + id);
    }

    protected record State(long next, long openUntil, long lastOpening, TimePeriodInfo period) {
        boolean open() { return period != null; }
    }

    protected final State InEventTime(long now) {
        long next = DONE;
        long openUntil = 0L;
        long lastOpening = Long.MIN_VALUE;
        TimePeriodInfo active = null;
        for (TimePeriodInfo period : periods) {
            final var window = period.windowAt(now, KST);
            next = Math.min(next, window.nextOpening());
            if (!window.contains(now)) continue;
            next = Math.min(next, window.closesAt());
            openUntil = Math.max(openUntil, window.closesAt());
            if (window.openedAt() > lastOpening) {
                active = period;
                lastOpening = window.openedAt();
            }
        }
        return new State(next, openUntil, lastOpening, active);
    }

    /** Walk only when a callback arrived past its last confirmed close. A
     * whole continuous KST week repeats for the remainder of the interval. */
    protected final boolean IsContinuous(long fromClose, long now) {
        final long limit = Math.min(now, fromClose + WEEK_MS);
        while (fromClose <= limit) {
            final State next = InEventTime(fromClose);
            if (!next.open()) return false;
            fromClose = next.openUntil();
        }
        return true;
    }
}
