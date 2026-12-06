package l1j.server.server.model.item;

import java.io.Serializable;
import java.sql.Timestamp;

/** An immutable item time, shared by live, detached and persisted images. */
public record ItemTime(long epochMillis, int nanoOfSecond) implements Serializable {
    private static final long serialVersionUID = 1L;
    private static final long WRAPPED_FIRST_SECOND = Math.floorDiv(Long.MIN_VALUE, 1_000L) * 1_000L;

    public ItemTime {
        if (nanoOfSecond < 0 || nanoOfSecond >= 1_000_000_000)
            throw new IllegalArgumentException("Invalid nanosecond of second: " + nanoOfSecond);
        final long secondMillis = epochMillis - nanoOfSecond / 1_000_000;
        if (secondMillis % 1_000L != 0L && secondMillis != WRAPPED_FIRST_SECOND)
            throw new IllegalArgumentException("Inconsistent item milliseconds and nanoseconds");
    }

    public static ItemTime ofMillis(long epochMillis) {
        return new ItemTime(epochMillis, Math.floorMod(epochMillis, 1_000) * 1_000_000);
    }

    public static ItemTime fromTimestamp(Timestamp time) {
        return time == null ? null : new ItemTime(time.getTime(), time.getNanos());
    }

    public static Timestamp toTimestamp(ItemTime value) {
        return value == null ? null : value.toTimestamp();
    }

    public Timestamp toTimestamp() {
        final long secondMillis = epochMillis - nanoOfSecond / 1_000_000;
        // Timestamp rounds its internal Date down to the second. At Long.MIN_VALUE
        // that second wraps, so reconstruct it with the same constructor input.
        final Timestamp time = new Timestamp(secondMillis == WRAPPED_FIRST_SECOND ? Long.MIN_VALUE : secondMillis);
        time.setNanos(nanoOfSecond);
        return time;
    }

    public boolean matches(Timestamp time) {
        return time != null && epochMillis == time.getTime() && nanoOfSecond == time.getNanos();
    }

    /** Keep previously serialized inventory lists readable in either version. */
    private Object writeReplace() {
        return toTimestamp();
    }
}
