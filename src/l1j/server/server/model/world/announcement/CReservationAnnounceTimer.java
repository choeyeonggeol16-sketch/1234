package l1j.server.server.model.world.announcement;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_ChatMessageNoti;
import l1j.server.server.model.network.core.sc.packet.SC_IconMessage;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;

/** Sends the due groups from servermacro in deadline/id order. */
public final class CReservationAnnounceTimer extends CEvent {
    private static final Logger LOG = Logger.getLogger(CReservationAnnounceTimer.class.getName());
    private static final String ID = "reservation-announcements";
    private static final String CALENDAR_ID = ID + "-calendar";
    private final List<Group> groups;
    private final boolean calendar;

    private record Message(String text, String type) {}

    // Optional Unix seconds in the table, milliseconds in the wall-clock event.
    // The interval is anchored to the start, even after missed ticks or restart.
    private record Window(long start, long end) {
        private static long seconds(String value) {
            // The generic numeric reader truncates fractions. Two fractions
            // below one must never turn a dated row into a permanent notice.
            return value == null || value.isEmpty() ? 0L : Long.parseLong(value.trim());
        }

        static Window read(CDefinitionScript.Rows rows) throws SQLException {
            long start = seconds(rows.getString("startDate"));
            long end = seconds(rows.getString("endDate"));
            if (start == 0 && end == 0) return null;
            if (start <= 0 || end <= start)
                throw new SQLException("Invalid announcement window for id " + rows.getInt("id"));
            return new Window(Math.multiplyExact(start, 1000L), Math.multiplyExact(end, 1000L));
        }

        long deadline(long now, long interval, boolean initial) {
            if (now < start) return start;
            long remainder = (now - start) % interval;
            if (initial && remainder == 0) return now;
            // Waking at the exclusive end releases the last message references.
            return now + Math.min(end - now, interval - remainder);
        }
    }

    private static final class Group implements Comparable<Group> {
        final int id;
        final long interval;
        final Window window;
        final ArrayList<Message> messages = new ArrayList<>();
        long next;
        int cursor;
        boolean initialized;

        Group(int id, long interval, Window window) {
            this.window = window;
            this.id = id;
            this.interval = interval;
        }

        @Override public int compareTo(Group other) {
            final int byTime = Long.compare(next, other.next);
            return byTime != 0 ? byTime : Integer.compare(id, other.id);
        }
    }

    private CReservationAnnounceTimer(List<Group> groups, boolean calendar) {
        super(calendar ? CALENDAR_ID : ID, Type.ET_ANNOUNCE, calendar);
        this.calendar = calendar;
        this.groups = groups;
    }

    public static boolean Reload() {
        final var groups = new LinkedHashMap<Integer, Group>();
        try (var rows = CDefinitionScript.open("servermacro")) {
            final boolean dates = rows.hasColumn("startDate");
            if (dates != rows.hasColumn("endDate"))
                throw new SQLException("Use startDate and endDate together");
            while (rows.next()) {
                final int id = rows.getInt("id");
                final long delay = Math.max(1_000L, TimeUnit.SECONDS.toMillis(rows.getLong("delay")));
                final Window window = dates ? Window.read(rows) : null;
                final Group group = groups.computeIfAbsent(id, key -> new Group(key, delay, window));
                if (!Objects.equals(window, group.window) || (window != null && group.interval != delay))
                    throw new SQLException("Inconsistent scheduled announcement for id " + id);
                group.messages.add(new Message(rows.getString("message"), rows.getString("type")));
            }
            // One atomic reload, separate clocks. Existing interval-only rows
            // continue to use monotonic time and ignore wall-clock corrections.
            final var regular = new ArrayList<Group>();
            final var dated = new ArrayList<Group>();
            for (Group group : groups.values())
                (group.window == null ? regular : dated).add(group);
            final var events = new ArrayList<CEvent>(2);
            if (!regular.isEmpty()) events.add(new CReservationAnnounceTimer(regular, false));
            if (!dated.isEmpty()) events.add(new CReservationAnnounceTimer(dated, true));
            return CEventManager.getInstance().ReloadAll(ID, events, () -> {});
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Could not reload scheduled server announcements", failure);
            return false;
        }
    }

    private boolean expire(long now) {
        if (calendar) groups.removeIf(group -> now >= group.window.end);
        return groups.isEmpty();
    }

    @Override protected long Init(long now) {
        if (expire(now)) return DONE;
        for (Group group : groups) {
            if (!group.initialized) {
                group.initialized = true;
                group.next = calendar ? group.window.deadline(now, group.interval, true) : now + group.interval;
            }
        }
        Collections.sort(groups);
        return groups.getFirst().next;
    }

    @Override protected void Reload(CEvent previous) {
        final CReservationAnnounceTimer old = (CReservationAnnounceTimer) previous;
        final var byId = new LinkedHashMap<Integer, Group>();
        for (Group group : old.groups) byId.put(group.id, group);
        for (Group group : groups) {
            final Group prior = byId.get(group.id);
            if (prior != null && group.interval == prior.interval && Objects.equals(group.window, prior.window)
                    && group.messages.equals(prior.messages)) {
                group.initialized = prior.initialized;
                group.next = prior.next;
                group.cursor = prior.cursor;
            }
        }
    }

    @Override protected void Stop() {
        for (Group group : groups) {
            group.initialized = false;
            group.cursor = 0;
        }
    }

    @Override protected long DoTickAction(long now) {
        if (expire(now)) return DONE;
        for (Group group : groups) {
            if (group.next > now) break;
            group.next = calendar ? group.window.deadline(now, group.interval, false) : now + group.interval;
            final Message message = group.messages.get(group.cursor);
            group.cursor = (group.cursor + 1) % group.messages.size();
            try {
                send(message);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Scheduled announcement failed for id " + group.id, failure);
            }
        }
        Collections.sort(groups);
        return groups.getFirst().next;
    }

    private static void send(Message message) {
        final var players = CWorld.getInstance().getAllPlayers();
        final String text = message.text();
        switch (message.type()) {
            case "아이콘" -> CSharedBroadcast.sendWrittenRecipientsBestEffort(players, SC_IconMessage.nativeGmWriter(text));
            case "그린" -> CSharedBroadcast.sendWrittenRecipientsBestEffort(players, SC_PacketBox.nativeGreenWriter(text));
            case "공지" -> CSharedBroadcast.sendWrittenRecipientsBestEffort(players, SC_ChatMessageNoti.nativeMacroWriter(
                    SC_ChatMessageNoti.CHAT_PLEDGE_NOTICE, text, Config.GAME_SERVER_NAME));
            case "귓말" -> CSharedBroadcast.sendWrittenRecipientsBestEffort(players, SC_ChatMessageNoti.nativeMacroWriter(
                    SC_ChatMessageNoti.CHAT_WHISPER, text, "오늘의 검색어"));
            default -> CSharedBroadcast.sendWrittenRecipientsBestEffort(players, SC_SystemMessage.nativeWriter(text));
        }
    }
}
