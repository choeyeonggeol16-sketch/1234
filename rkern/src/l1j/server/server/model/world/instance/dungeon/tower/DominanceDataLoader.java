package l1j.server.server.model.world.instance.dungeon.tower;

import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.world.instance.dungeon.tower.bosscontroller.CReservationNPCSpawnTimer;

/** Loads a complete calendar snapshot before replacing any live reservation. */
public final class DominanceDataLoader {
    private static final Logger LOG = Logger.getLogger(DominanceDataLoader.class.getName());
    private static volatile List<DominanceBoss> definitions = List.of();

    private DominanceDataLoader() {}

    public static synchronized boolean Initialize() {
        try {
            definitions = readDefinitions();
            return true;
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Could not initialize Dominance schedule", failure);
            return false;
        }
    }

    public static synchronized boolean Reload() {
        try {
            final var loaded = readDefinitions();
            return CReservationNPCSpawnTimer.ReloadSchedule(loaded, () -> definitions = loaded);
        } catch (SQLException | RuntimeException failure) {
            LOG.log(Level.WARNING, "Could not reload Dominance schedule", failure);
            return false;
        }
    }

    public static List<DominanceBoss> getList() { return definitions; }

    public static boolean IsScheduledBoss(int npcId, int mapId) {
        for (DominanceBoss boss : definitions) {
            if (boss.getNpcId() == npcId && boss.getMapId() == mapId && boss.getBossTime() != null) return true;
        }
        return false;
    }

    private static List<DominanceBoss> readDefinitions() throws SQLException {
        final var result = new ArrayList<DominanceBoss>();
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var query = connection.prepareStatement("SELECT boss_num,npc_name,npc_id,map_x,map_y,map_id,"
                        + "ment_use,ment,send_effect_use,effect_id,spawn_time FROM tower_of_dominance");
                var rows = query.executeQuery()) {
            while (rows.next()) {
                final var boss = new DominanceBoss();
                boss.setBossNum(rows.getInt("boss_num"));
                boss.setBossName(rows.getString("npc_name"));
                boss.setNpcId(rows.getInt("npc_id"));
                boss.setMapX(rows.getInt("map_x"));
                boss.setMapY(rows.getInt("map_y"));
                boss.setMapId(rows.getInt("map_id"));
                boss.setMentuse(rows.getBoolean("ment_use"));
                boss.setMent(rows.getString("ment"));
                boss.setAllEffect(rows.getBoolean("send_effect_use"));
                boss.setEffectNum(rows.getInt("effect_id"));
                final String rule = rows.getString("spawn_time");
                if (rule != null && !rule.isBlank()) {
                    final String[] entries = rule.split(",", -1);
                    final int[][] schedule = new int[entries.length][2];
                    for (int i = 0; i < entries.length; i++) {
                        final String[] time = entries[i].strip().split(":", -1);
                        if (time.length != 2) throw new IllegalArgumentException("Invalid Dominance time " + entries[i]);
                        final int hour = Integer.parseInt(time[0].strip());
                        final int minute = Integer.parseInt(time[1].strip());
                        if (hour < 0 || hour > 23 || minute < 0 || minute > 59)
                            throw new IllegalArgumentException("Invalid Dominance time " + entries[i]);
                        schedule[i][0] = hour;
                        schedule[i][1] = minute;
                    }
                    if (boss.getBossNum() < 1 || boss.getBossNum() > 11)
                        throw new IllegalArgumentException("Invalid Dominance floor " + boss.getBossNum());
                    boss.setBossTime(schedule);
                }
                result.add(boss);
            }
        }
        return List.copyOf(result);
    }
}
