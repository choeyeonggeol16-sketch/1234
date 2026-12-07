package l1j.server.server.model.world.event;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** A recurring local-time opening and an elapsed run duration. */
public record TimePeriodInfo(int days, LocalTime opening, long durationMs, String openedMessage, String closedMessage) {
    public record Window(long openedAt, long closesAt, long nextOpening) {
        public boolean contains(long now) { return openedAt <= now && now < closesAt; }
    }

    public TimePeriodInfo {
        Objects.requireNonNull(opening);
        if (days <= 0 || days > 127 || durationMs <= 0L)
            throw new IllegalArgumentException("Invalid event days or duration");
    }

    public static TimePeriodInfo Load(ResultSet row) throws SQLException {
        int days = 0;
        for (String token : row.getString("opened_date").split(",")) {
            int day = Integer.parseInt(token.trim());
            if (day < 1 || day > 7) throw new IllegalArgumentException("Invalid event day " + day);
            days |= 1 << (day - 1);
        }
        final var time = LocalTime.of(row.getInt("opened_hour"), row.getInt("opened_minute"),
                row.getInt("opened_second"));
        final long duration = row.getLong("remain_time");
        final long durationMs = switch (row.getString("remain_type")) {
            case "시" -> TimeUnit.HOURS.toMillis(duration);
            case "분" -> TimeUnit.MINUTES.toMillis(duration);
            case "초" -> TimeUnit.SECONDS.toMillis(duration);
            default -> throw new IllegalArgumentException("Unknown event duration unit");
        };
        return new TimePeriodInfo(days, time, durationMs, row.getString("opened_message"),
                row.getString("closed_message"));
    }

    public static TimePeriodInfo Load(CDefinitionScript.Rows row) throws SQLException {
        int days = 0;
        for (String token : row.getString("opened_date").split(",")) {
            int day = Integer.parseInt(token.trim());
            if (day < 1 || day > 7) throw new IllegalArgumentException("Invalid event day " + day);
            days |= 1 << (day - 1);
        }
        final var time = LocalTime.of(row.getInt("opened_hour"), row.getInt("opened_minute"),
                row.getInt("opened_second"));
        final long duration = row.getLong("remain_time");
        final long durationMs = switch (row.getString("remain_type")) {
            case "시" -> TimeUnit.HOURS.toMillis(duration);
            case "분" -> TimeUnit.MINUTES.toMillis(duration);
            case "초" -> TimeUnit.SECONDS.toMillis(duration);
            default -> throw new IllegalArgumentException("Unknown event duration unit");
        };
        return new TimePeriodInfo(days, time, durationMs, row.getString("opened_message"),
                row.getString("closed_message"));
    }

    public Window windowAt(long now, ZoneId zone) {
        final LocalDate today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate();
        final int dayOfWeek = today.getDayOfWeek().getValue() % 7;
        long previous = Long.MIN_VALUE;
        long next = Long.MAX_VALUE;
        for (int day = 0; day < 7; ++day) {
            if ((days & (1 << day)) == 0) continue;
            LocalDate date = today.minusDays(Math.floorMod(dayOfWeek - day, 7));
            long openedAt = asMillis(date, zone);
            if (openedAt > now) {
                next = Math.min(next, openedAt);
                openedAt = asMillis(date.minusWeeks(1), zone);
            } else {
                next = Math.min(next, asMillis(date.plusWeeks(1), zone));
            }
            previous = Math.max(previous, openedAt);
        }
        return new Window(previous, previous + durationMs, next);
    }

    private long asMillis(LocalDate date, ZoneId zone) {
        return date.atTime(opening).atZone(zone).toInstant().toEpochMilli();
    }
}
