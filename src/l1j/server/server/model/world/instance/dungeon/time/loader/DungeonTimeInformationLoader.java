// 던전 시간 설정을 불러와 타이머 번호나 지도 번호로 조회할 수 있게 한다.
package l1j.server.server.model.world.instance.dungeon.time.loader;

import gnu.trove.map.hash.TIntObjectHashMap;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;

import l1j.server.server.model.item.CDefinitionScript;
import l1j.server.server.model.world.instance.dungeon.time.DungeonTimeInformation;
import l1j.server.server.shared.arrangement.ArrangeParseeFactory;
import l1j.server.server.shared.arrangement.ArrangeParser;

public final class DungeonTimeInformationLoader {
    private static volatile DungeonTimeInformationLoader instance;

    private final TIntObjectHashMap<DungeonTimeInformation> timers = new TIntObjectHashMap<>(16);
    private final TIntObjectHashMap<DungeonTimeInformation> maps = new TIntObjectHashMap<>();
    private final List<DungeonTimeInformation> enumerator;

    public static DungeonTimeInformationLoader getInstance() {
        DungeonTimeInformationLoader current = instance;
        if (current != null) return current;
        synchronized (DungeonTimeInformationLoader.class) {
            if (instance == null) reload();
            return instance;
        }
    }

    public static synchronized void release() {
        instance = null;
    }

    public static synchronized void reload() {
        instance = new DungeonTimeInformationLoader();
    }

    private DungeonTimeInformationLoader() {
        try (var rows = CDefinitionScript.open("dungeon_time_information")) {
            while (rows.next()) {
                DungeonTimeInformation info = DungeonTimeInformation.newInstance()
                        .set_timer_id(rows.getInt("timer_id"))
                        .set_is_account_share(rows.getBoolean("is_account_share"))
                        .set_is_presentation(rows.getBoolean("is_presentation"))
                        .set_serial_id(rows.getInt("serial_id"))
                        .set_description(rows.getString("description"))
                        .set_amount_seconds(rows.getInt("amount_seconds"));
                timers.put(info.get_timer_id(), info);
                Integer[] ids = (Integer[]) ArrangeParser.parsing(rows.getString("map_ids"), ",",
                        ArrangeParseeFactory.createIntArrange()).result();
                for (int id : ids) maps.put(id, info);
            }
        } catch (SQLException error) {
            throw new IllegalStateException("Could not load dungeon timer settings", error);
        }
        enumerator = List.copyOf(timers.valueCollection());
    }

    public DungeonTimeInformation from_timer_id(int timerId) {
        return timers.get(timerId);
    }

    public DungeonTimeInformation from_map_id(int mapId) {
        return maps.get(mapId);
    }

    public Collection<DungeonTimeInformation> get_enumerator() {
        return enumerator;
    }
}
