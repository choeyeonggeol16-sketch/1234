package l1j.server.server.model.npc.chat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.ZoneOffset;

public final class NpcChatCalendarRegression {
    public static void main(String[] args) {
        var utc = ZoneOffset.UTC;
        var ny = ZoneId.of("America/New_York");
        check(NpcChatSchedule.isValidTime(0) && NpcChatSchedule.isValidTime(2359)
                && !NpcChatSchedule.isValidTime(-1) && !NpcChatSchedule.isValidTime(1260)
                && !NpcChatSchedule.isValidTime(2400), "HHmm bounds");
        expect(0, utc, "2026-11-28T23:59:59.990Z", Long.MIN_VALUE, "2026-11-29T00:00:00Z");
        expect(0, utc, "2026-11-29T00:00:59.999Z", Long.MIN_VALUE, "2026-11-29T00:00:00Z");
        expect(0, utc, "2026-11-29T00:01:00Z", Long.MIN_VALUE, "2026-11-30T00:00:00Z");
        expect(230, ny, "2026-03-08T05:01:00Z", Long.MIN_VALUE, "2026-03-09T06:30:00Z");
        expect(130, ny, "2026-11-01T05:20:00Z", Long.MIN_VALUE, "2026-11-01T05:30:00Z");
        expect(130, ny, "2026-11-01T06:15:00Z", Long.MIN_VALUE, "2026-11-01T06:30:00Z");
        long used = LocalDate.parse("2026-11-01").toEpochDay() * 1440 + 90;
        expect(130, ny, "2026-11-01T06:15:00Z", used, "2026-11-02T06:30:00Z");
        expect(130, ny, "2026-10-01T06:15:00Z", used, "2026-11-02T06:30:00Z");
        expect(131, ny, "2026-11-01T06:30:00Z", used, "2026-11-01T06:31:00Z");
        System.out.println("PASS HHmm validation, midnight, DST gap and overlap, civil-minute deduplication after rollback");
    }

    private static void expect(int hhmm, ZoneId zone, String now, long ledger, String expected) {
        long due = NpcChatSchedule.nextDailyTime(hhmm, zone, Instant.parse(now).toEpochMilli(), ledger);
        check(due == Instant.parse(expected).toEpochMilli(), now + " expected " + expected + " got " + Instant.ofEpochMilli(due));
    }

    private static void check(boolean valid, String description) {
        if (!valid) throw new AssertionError(description);
    }
}
