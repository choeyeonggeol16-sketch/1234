// 아이템 시각 정보를 밀리초와 데이터베이스 시각 형식 사이에서 변환한다.
package l1j.server.server.model.item;

import java.io.Serializable;
import java.sql.Timestamp;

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
        final Timestamp time = new Timestamp(secondMillis == WRAPPED_FIRST_SECOND ? Long.MIN_VALUE : secondMillis);
        time.setNanos(nanoOfSecond);
        return time;
    }

    public boolean matches(Timestamp time) {
        return time != null && epochMillis == time.getTime() && nanoOfSecond == time.getNanos();
    }

    private Object writeReplace() {
        return toTimestamp();
    }
}
