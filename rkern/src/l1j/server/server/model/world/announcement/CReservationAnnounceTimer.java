package l1j.server.server.model.world.announcement;

import java.nio.charset.Charset;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_ChatMessageNoti;
import l1j.server.server.model.network.core.sc.packet.SC_IconMessage;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;

/** Sends the due groups from tb_servermacro in deadline/id order. */
public final class CReservationAnnounceTimer extends CEvent {
    private static final Logger LOG = Logger.getLogger(CReservationAnnounceTimer.class.getName());
    private static final String ID = "reservation-announcements";
    private static final Charset MS949 = Charset.forName("MS949");
    private final List<Group> groups;

    private record Message(String text, String type) {}

    private static final class Group implements Comparable<Group> {
        final int id;
        final long interval;
        final ArrayList<Message> messages = new ArrayList<>();
        long next;
        int cursor;
        boolean initialized;

        Group(int id, long interval) {
            this.id = id;
            this.interval = interval;
        }

        @Override public int compareTo(Group other) {
            final int byTime = Long.compare(next, other.next);
            return byTime != 0 ? byTime : Integer.compare(id, other.id);
        }
    }

    private CReservationAnnounceTimer(List<Group> groups) {
        super(ID, Type.ET_ANNOUNCE, false);
        this.groups = groups;
    }

    public static boolean Reload() {
        final var groups = new LinkedHashMap<Integer, Group>();
        try (var con = DatabaseFactory.getInstance().getConnection();
                var query = con.prepareStatement("SELECT id, delay, message, type FROM tb_servermacro ORDER BY id, message");
                var rows = query.executeQuery()) {
            while (rows.next()) {
                final int id = rows.getInt("id");
                final long delay = Math.max(1_000L, TimeUnit.SECONDS.toMillis(rows.getLong("delay")));
                final Group group = groups.computeIfAbsent(id, key -> new Group(key, delay));
                group.messages.add(new Message(new String(rows.getBytes("message"), MS949), rows.getString("type")));
            }
            return CEventManager.getInstance().ReloadAll(ID, groups.isEmpty() ? List.of()
                    : List.of(new CReservationAnnounceTimer(new ArrayList<>(groups.values()))), () -> {});
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Could not reload scheduled server announcements", failure);
            return false;
        }
    }

    @Override protected long Init(long now) {
        for (Group group : groups) {
            if (!group.initialized) {
                group.initialized = true;
                group.next = now + group.interval;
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
            if (prior != null && group.interval == prior.interval && group.messages.equals(prior.messages)) {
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
        for (Group group : groups) {
            if (group.next > now) break;
            group.next = now + group.interval;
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
