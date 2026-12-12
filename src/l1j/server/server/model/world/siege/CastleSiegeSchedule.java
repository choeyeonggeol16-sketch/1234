package l1j.server.server.model.world.siege;

import java.util.Calendar;

import l1j.server.Config;

/** Immutable siege timetable. war_time is a DATETIME(0), deadlines retain milliseconds. */
final class CastleSiegeSchedule {
    private final Calendar start;
    final long startMillis;
    final long readyMillis;
    final long endMillis;
    final long limitMillis;
    final boolean tracked;

    CastleSiegeSchedule(Calendar start) {
        this(start, 0, 0, true);
    }

    private CastleSiegeSchedule(Calendar start, long end, long limit, boolean tracked) {
        this.start = (Calendar) start.clone();
        this.start.set(Calendar.MILLISECOND, 0);
        startMillis = this.start.getTimeInMillis();
        readyMillis = startMillis - 300_000L;
        this.tracked = tracked;
        if (limit == 0) {
            Calendar boundary = copyStart();
            boundary.add(Config.ALT_WAR_TIME_UNIT, Config.ALT_WAR_TIME);
            endMillis = limitMillis = boundary.getTimeInMillis();
        } else {
            endMillis = end;
            limitMillis = limit;
        }
        if (endMillis <= startMillis || endMillis > limitMillis)
            throw new IllegalArgumentException("Invalid siege deadline");
    }

    static CastleSiegeSchedule restore(Calendar start, CastleSiegeState phase, long end, long limit) {
        boolean legacy = phase == CastleSiegeState.IDLE && end == 0 && limit == 0;
        if (phase == CastleSiegeState.CLOSING || (!legacy && (end <= 0 || limit <= 0))
                || (phase != CastleSiegeState.RUN && end != limit))
            throw new IllegalArgumentException("Invalid persisted siege phase or deadline");
        return new CastleSiegeSchedule(start, end, limit, !legacy);
    }

    CastleSiegeSchedule tracked() {
        return tracked ? this : new CastleSiegeSchedule(start, endMillis, limitMillis, true);
    }

    Calendar copyStart() {
        return (Calendar) start.clone();
    }

    CastleSiegeSchedule withDefenseTime(Calendar now, int minutes) {
        long deadline = now.getTimeInMillis() + minutes * 60_000L;
        return new CastleSiegeSchedule(start, Math.min(deadline, limitMillis), limitMillis, true);
    }

    /** World time uses fixed GMT+09:00. Skip whole expired windows in one step,
     * retaining the original recurrence anchor even after a shortened defense. */
    CastleSiegeSchedule nextOccurrence(long nowMillis) {
        Calendar next = copyStart();
        next.add(Config.ALT_WAR_INTERVAL_UNIT, Config.ALT_WAR_INTERVAL);
        long period = next.getTimeInMillis() - startMillis;
        if (period <= 0) throw new IllegalStateException("Invalid siege interval");
        CastleSiegeSchedule first = new CastleSiegeSchedule(next);
        if (nowMillis < first.endMillis) return first;
        long skipped = (nowMillis - first.endMillis) / period + 1L;
        next.setTimeInMillis(Math.addExact(first.startMillis, Math.multiplyExact(skipped, period)));
        return new CastleSiegeSchedule(next);
    }
}
