package l1j.server.server.model.character.actionValidator;

import java.util.concurrent.TimeUnit;

import l1j.server.Config;

/** Movement cadence for one player action owner. Record only committed steps. */
public final class WalkDelayValidator {
    private static final long FALLBACK_INTERVAL_MILLIS = 100L;
    private static final long MAX_INTERVAL_MILLIS = 60_000L;

    private boolean hasStep;
    private int sessionStamp;
    private int mapId;
    private int x;
    private int y;
    private long stepCursorNanos;

    // The 19.02 client predicts individual tile steps. Its packet interval
    // must not be confused with the execution time of a queued server Action.
    // Keep the old WalkDelayOverPending strike policy for manual movement,
    // separate from the strict deadline for server-generated movement.
    private boolean clientSample;
    private long lastClientNanos;
    private long lastClientInterval;
    private int fastStrikes;

    public void reset() {
        hasStep = false;
        clientSample = false;
        fastStrikes = 0;
    }

    public boolean permitsClientStep(int sessionStamp, int mapId, int x, int y,
            long receivedNanos, long intervalMillis) {
        final long interval = intervalNanos(intervalMillis);
        if (!sameClientSample(sessionStamp, mapId, x, y, interval)) return true;
        final long elapsed = receivedNanos - lastClientNanos;
        // A stale input is never an eligible subsequent sample.
        if (elapsed < 0L) return false;
        if (!isEarly(elapsed, interval)) return true;
        return fastStrikes < Math.max(2, Config.WALK_DELAY_OVER_PENDING) - 1;
    }

    public void recordClientStep(int sessionStamp, int mapId, int fromX, int fromY,
            int toX, int toY, long receivedNanos, long executedNanos, long intervalMillis) {
        final long interval = intervalNanos(intervalMillis);
        if (sameClientSample(sessionStamp, mapId, fromX, fromY, interval)) {
            if (isEarly(receivedNanos - lastClientNanos, interval)) {
                final int limit = Math.max(2, Config.WALK_DELAY_OVER_PENDING) - 1;
                if (fastStrikes < limit) fastStrikes++;
            } else if (fastStrikes > 0) fastStrikes--;
        } else {
            fastStrikes = 0;
        }
        clientSample = Config.WALK_POSITION_CHECK;
        lastClientNanos = receivedNanos;
        lastClientInterval = interval;
        // Switching to server movement uses the real commit timestamp, not
        // the earlier receive timestamp. Do not carry a manual timing debt.
        recordPosition(sessionStamp, mapId, toX, toY, executedNanos);
    }

    private boolean sameClientSample(int stamp, int map, int x, int y, long interval) {
        return Config.WALK_POSITION_CHECK && clientSample
                && matches(stamp, map, x, y) && lastClientInterval == interval;
    }

    private static boolean isEarly(long elapsed, long interval) {
        return elapsed < interval - toleranceNanos(interval);
    }

    private static long toleranceNanos(long interval) {
        return Math.min(interval / 2L,
                TimeUnit.MILLISECONDS.toNanos(Math.max(0L, Config.WALK_NETWORK_TOLERANCE)));
    }

    public long remainingNanos(int sessionStamp, int mapId, int x, int y,
            long nowNanos, long intervalMillis) {
        if (!Config.WALK_POSITION_CHECK || !matches(sessionStamp, mapId, x, y)) return 0L;

        final long intervalNanos = intervalNanos(intervalMillis);
        final long toleranceNanos = toleranceNanos(intervalNanos);
        final long untilDue = stepCursorNanos + intervalNanos - nowNanos;
        return untilDue > toleranceNanos ? untilDue - toleranceNanos : 0L;
    }

    public void recordStep(int sessionStamp, int mapId, int fromX, int fromY, int toX, int toY,
            long nowNanos, long intervalMillis) {
        long nextCursor = nowNanos;
        if (Config.WALK_POSITION_CHECK && matches(sessionStamp, mapId, fromX, fromY)) {
            final long due = stepCursorNanos + intervalNanos(intervalMillis);
            // Early arrivals spend their tolerance once. Late arrivals start from now.
            if (due - nowNanos > 0L) nextCursor = due;
        }
        clientSample = false;
        fastStrikes = 0;
        recordPosition(sessionStamp, mapId, toX, toY, nextCursor);
    }

    private void recordPosition(int stamp, int map, int toX, int toY, long cursor) {
        hasStep = true;
        sessionStamp = stamp;
        mapId = map;
        x = toX;
        y = toY;
        stepCursorNanos = cursor;
    }

    private boolean matches(int sessionStamp, int mapId, int x, int y) {
        return hasStep && this.sessionStamp == sessionStamp && this.mapId == mapId
                && this.x == x && this.y == y;
    }

    private static long intervalNanos(long intervalMillis) {
        final long bounded = intervalMillis <= 0L ? FALLBACK_INTERVAL_MILLIS
                : Math.min(intervalMillis, MAX_INTERVAL_MILLIS);
        return TimeUnit.MILLISECONDS.toNanos(bounded);
    }
}
