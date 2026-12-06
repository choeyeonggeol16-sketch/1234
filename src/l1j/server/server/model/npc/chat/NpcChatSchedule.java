package l1j.server.server.model.npc.chat;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.npc.ai.TimerData;

/** Lazy state behind the NPC's existing dialogue slot. The NPC monitor protects changes. */
public final class NpcChatSchedule {
    private static final long MINUTE_MS = 60_000L;
    private static final long NO_OCCURRENCE = Long.MIN_VALUE;
    private volatile TimerData head;
    private volatile long dailyDue;
    private volatile boolean dailyDirty;
    private L1NpcChat dailyDefinition;
    private ZoneId zone;
    private long smartId;
    private int lifeEpoch;
    private long lastCivilMinute = NO_OCCURRENCE;

    public static boolean isValidTime(int hhmm) {
        return hhmm >= 0 && hhmm < 2400 && hhmm % 100 < 60;
    }

    /** Include the current matching minute, skip gaps, and choose the first live overlap occurrence. */
    static long nextDailyTime(int hhmm, ZoneId zone, long nowMs, long lastCivilMinute) {
        final int hour = hhmm / 100;
        final int minute = hhmm % 100;
        final var rules = zone.getRules();
        LocalDate date = Instant.ofEpochMilli(nowMs).atZone(zone).toLocalDate();
        if (lastCivilMinute != NO_OCCURRENCE) {
            final long firstDay = Math.floorDiv(lastCivilMinute, 1440);
            if (date.toEpochDay() < firstDay) date = LocalDate.ofEpochDay(firstDay);
        }
        for (;; date = date.plusDays(1)) {
            if (date.toEpochDay() * 1440 + hour * 60 + minute <= lastCivilMinute) continue;
            final var wall = date.atTime(hour, minute);
            for (var offset : rules.getValidOffsets(wall)) {
                final long due = wall.toEpochSecond(offset) * 1000;
                if (nowMs < due + MINUTE_MS) return due;
            }
        }
    }

    public boolean hasTimedState() {
        return dailyDefinition != null || dailyDirty || lastCivilMinute != NO_OCCURRENCE;
    }

    public void requestRefresh() { dailyDirty = true; }

    public boolean needsRefresh() { return dailyDirty; }

    private static L1NpcChat definition(NpcChatTable table, L1NpcInstance npc) {
        return table == null || npc.getNpcTemplate() == null ? null
                : table.getTemplateGameTime(npc.getNpcTemplate().get_npcId());
    }

    private static boolean maySpeak(L1NpcInstance npc) {
        return !npc.isDestroyed() && !npc.isDead() && npc.getHiddenStatus() == L1NpcInstance.HIDDEN_STATUS_NONE;
    }

    public void refresh(L1NpcInstance npc, long now) {
        dailyDirty = false;
        final NpcChatTable table = NpcChatTable.current();
        final L1NpcChat definition = definition(table, npc);
        final long identity = CWorld.getInstance().smartIdOf(npc);
        final int epoch = npc.npcEventEpoch();
        if (identity != smartId || epoch != lifeEpoch) {
            lastCivilMinute = NO_OCCURRENCE;
            smartId = identity;
            lifeEpoch = epoch;
        }
        dailyDefinition = identity != 0L && !npc.isDestroyed() ? definition : null;
        zone = dailyDefinition == null ? null : table.zone();
        dailyDue = dailyDefinition == null || !maySpeak(npc) ? 0L
                : nextDailyTime(dailyDefinition.gameTime(), zone, now, lastCivilMinute);
        prune(npc);
    }

    public long deadline() {
        final TimerData first = head;
        final long daily = dailyDue;
        return first == null ? daily : daily == 0L ? first.deadlineMs : Math.min(daily, first.deadlineMs);
    }

    public boolean isEmpty() { return head == null && !hasTimedState(); }

    public void AddTimerEx(TimerData timer) {
        TimerData previous = null;
        TimerData current = head;
        while (current != null && current.deadlineMs <= timer.deadlineMs) {
            previous = current;
            current = current.next;
        }
        timer.next = current;
        if (previous == null) head = timer;
        else previous.next = timer;
    }

    public void prune(L1NpcInstance npc) {
        TimerData previous = null;
        TimerData current = head;
        while (current != null) {
            final TimerData next = current.next;
            if (!current.isValid(npc)) {
                if (previous == null) head = next;
                else previous.next = next;
                current.next = null;
            } else {
                previous = current;
            }
            current = next;
        }
    }

    public TimerData takeDue(L1NpcInstance npc, long now) {
        if (dailyDirty || (dailyDue > 0L && dailyDue <= now)) advanceDaily(npc, now);
        final TimerData timer = head;
        if (timer == null || timer.deadlineMs > now) return null;
        head = timer.next;
        timer.next = null;
        return timer;
    }

    private void advanceDaily(L1NpcInstance npc, long now) {
        final NpcChatTable table = NpcChatTable.current();
        if (dailyDirty || dailyDefinition != definition(table, npc)
                || (zone != null && (table == null || !zone.equals(table.zone())))
                || CWorld.getInstance().smartIdOf(npc) != smartId
                || lifeEpoch != npc.npcEventEpoch() || !maySpeak(npc)
                || (dailyDue > 0L && now >= dailyDue + MINUTE_MS)) {
            refresh(npc, now);
        }
        if (dailyDue <= 0L || now < dailyDue) return;

        final int hhmm = dailyDefinition.gameTime();
        lastCivilMinute = Instant.ofEpochMilli(dailyDue).atZone(zone).toLocalDate().toEpochDay() * 1440
                + hhmm / 100 * 60 + hhmm % 100;
        dailyDue = nextDailyTime(hhmm, zone, now, lastCivilMinute);
        // An existing infinite repeat owns the dialogue across midnight.
        for (TimerData timer = head; timer != null; timer = timer.next)
            if (timer.hasDefinition(dailyDefinition)) return;
        AddTimerEx(new TimerData(dailyDefinition, lifeEpoch, now, smartId));
    }
}
