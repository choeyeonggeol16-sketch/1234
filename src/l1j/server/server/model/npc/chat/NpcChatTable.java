package l1j.server.server.model.npc.chat;

import java.sql.SQLException;
import java.time.ZoneId;
import java.util.TimeZone;
import java.util.logging.Level;
import java.util.logging.Logger;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;

/** Published definitions are immutable. Reload only notifies affected NPC template buckets. */
public final class NpcChatTable {
    private static final Logger LOG = Logger.getLogger(NpcChatTable.class.getName());
    private static volatile NpcChatTable instance;

    private final TIntObjectHashMap<L1NpcChat> appearance = new TIntObjectHashMap<>(64);
    private final TIntObjectHashMap<L1NpcChat> death = new TIntObjectHashMap<>(64);
    private final TIntObjectHashMap<L1NpcChat> hide = new TIntObjectHashMap<>(16);
    private final TIntObjectHashMap<L1NpcChat> daily = new TIntObjectHashMap<>(16);
    private final ZoneId zone = TimeZone.getTimeZone(Config.TIME_ZONE == null ? "GMT" : Config.TIME_ZONE).toZoneId();

    private NpcChatTable() {}

    public static NpcChatTable getInstance() {
        NpcChatTable current = instance;
        if (current != null) return current;
        synchronized (NpcChatTable.class) {
            if (instance == null) {
                try {
                    instance = load(null);
                } catch (SQLException | RuntimeException failure) {
                    LOG.log(Level.SEVERE, "Could not load NPC chat definitions at startup", failure);
                    instance = new NpcChatTable();
                }
            }
            return instance;
        }
    }

    /** World publication must not trigger an implicit database load. */
    public static NpcChatTable current() { return instance; }

    public static synchronized boolean reload() {
        final NpcChatTable previous = instance;
        final NpcChatTable replacement;
        try {
            replacement = load(previous);
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "NPC chat reload failed; previous definitions remain active", failure);
            return false;
        }
        instance = replacement;
        replacement.daily.forEachEntry((id, definition) -> {
            if (previous == null || previous.getTemplateGameTime(id) != definition
                    || !replacement.zone.equals(previous.zone)) refreshTemplate(id);
            return true;
        });
        if (previous != null) previous.daily.forEachKey(id -> {
            if (!replacement.daily.containsKey(id)) refreshTemplate(id);
            return true;
        });
        return true;
    }

    /** Uses the existing time service only when it observes a wall-clock correction. */
    public static void onWallClockAdjusted() {
        final NpcChatTable snapshot = instance;
        if (snapshot == null) return;
        snapshot.daily.forEachKey(id -> {
            refreshTemplate(id);
            return true;
        });
    }

    private static void refreshTemplate(int npcId) {
        for (L1NpcInstance npc : CWorld.getInstance().getNpcsByTemplateId(npcId))
            npc.requestTimedChatRefresh();
    }

    private static NpcChatTable load(NpcChatTable previous) throws SQLException {
        final NpcChatTable result = new NpcChatTable();
        try (var con = DatabaseFactory.getInstance().getConnection();
             var query = con.prepareStatement("SELECT * FROM npcchat");
             var rows = query.executeQuery()) {
            while (rows.next()) {
                final int npcId = rows.getInt("npc_id");
                final int timing = rows.getInt("chat_timing");
                final var definitions = result.definitions(timing);
                if (definitions == null) continue;
                final var definition = new L1NpcChat(npcId, timing, rows.getInt("start_delay_time"),
                        rows.getString("chat_id1"), rows.getString("chat_id2"), rows.getString("chat_id3"),
                        rows.getString("chat_id4"), rows.getString("chat_id5"), rows.getInt("chat_interval"),
                        rows.getBoolean("is_shout"), rows.getBoolean("is_world_chat"), rows.getBoolean("is_repeat"),
                        rows.getInt("repeat_interval"), rows.getInt("game_time"));
                if (timing == L1NpcInstance.CHAT_TIMING_GAME_TIME
                        && (!NpcChatSchedule.isValidTime(definition.gameTime()) || !definition.hasTextFrom(0))) {
                    LOG.warning("Ignoring invalid daily NPC dialogue for template " + npcId);
                    continue;
                }
                final L1NpcChat old = previous == null ? null : previous.find(npcId, timing);
                definitions.put(npcId, definition.equals(old) ? old : definition);
            }
        }
        return result;
    }

    private TIntObjectHashMap<L1NpcChat> definitions(int timing) {
        return switch (timing) {
            case L1NpcInstance.CHAT_TIMING_APPEARANCE -> appearance;
            case L1NpcInstance.CHAT_TIMING_DEAD -> death;
            case L1NpcInstance.CHAT_TIMING_HIDE -> hide;
            case L1NpcInstance.CHAT_TIMING_GAME_TIME -> daily;
            default -> null;
        };
    }

    public L1NpcChat find(int npcId, int timing) {
        final var definitions = definitions(timing);
        return definitions == null ? null : definitions.get(npcId);
    }

    public L1NpcChat getTemplateGameTime(int npcId) { return daily.get(npcId); }

    public ZoneId zone() { return zone; }
}
