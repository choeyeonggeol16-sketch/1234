// 투견 투표권의 아이템 번호를 할당하고 저장한다.
package l1j.server.server.model.character.combat.arena.dogfight.history;

import gnu.trove.set.hash.TIntHashSet;
import java.util.logging.Logger;

import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.utils.CommonUtil;

public class DogFightTicketIdManager {
    private static final Logger _log = Logger.getLogger(DogFightTicketIdManager.class.getName());

    public static final int START_TICKET_ITEM_ID = 12_000_000;
    private static final String[] ITEM_TABLES = {
            "character_items", "character_warehouse", "clan_warehouse", "character_special_warehouse", "character_elf_warehouse", "character_package_warehouse"
    };

    public static final class TicketStorageException extends IllegalStateException {
        private TicketStorageException() {
            super("Dogfight ticket ID was not persisted");
        }
    }

    private static volatile DogFightTicketIdManager m_instance;

    public static DogFightTicketIdManager getInstance() {
        if (m_instance == null) {
            synchronized (DogFightTicketIdManager.class) {
                if (m_instance == null) {
                    m_instance = new DogFightTicketIdManager();
                }
            }
        }
        return m_instance;
    }

    private volatile int m_item_id;
    private int m_boot_item_id;
    private volatile TIntHashSet m_historical;

    private DogFightTicketIdManager() {
        do_load();
    }

    private void do_load() {
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var statement = connection.prepareStatement("select * from dogfight_item_id");
                var rs = statement.executeQuery()) {
            if (rs.next()) {
                m_item_id = rs.getInt("last_item_id");
            } else {
                m_item_id = START_TICKET_ITEM_ID;
            }
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(DogFightTicketIdManager.class, "do_load", failure);
        }

        if (m_item_id < START_TICKET_ITEM_ID) {
            _log.severe("[DogFight] 티켓 번호를 읽지 못해 신규 발급을 중지합니다.");
            return;
        }
        m_boot_item_id = m_item_id;
        if (m_item_id == START_TICKET_ITEM_ID) {
            do_update(m_item_id);
            m_historical = new TIntHashSet();
        } else {
            update_item_template();
        }
    }

    public synchronized CItemConstInfo ensure_template(int item_id){
        CItemConstInfo existing = CObjectDB.LoadItem().getTemplate(item_id);
        if(existing != null){
            return existing;
        }

        if(!is_ticket_item_id(item_id)){
            _log.warning("[DogFight] 티켓 대역이 아닌 ID의 ensure 요청: " + item_id);
            return null;
        }

        boolean exists = false;
        for (final String table : ITEM_TABLES) {
            try (var connection = DatabaseFactory.getInstance().getConnection();
                    var statement = connection.prepareStatement("select 1 from " + table + " where item_id = ? limit 1")) {
                statement.setInt(1, item_id);
                try (var rs = statement.executeQuery()) {
                    if (rs.next()) {
                        exists = true;
                        break;
                    }
                }
            } catch (Exception failure) {
                DatabaseFactory.logOperationFailure(DogFightTicketIdManager.class, "ensure_template", failure);
            }
        }
        if (!exists) {
            _log.warning("[DogFight] DB에 존재하지 않는 티켓 ID 요청 — 복구 거부: " + item_id);
            return null;
        }

        final var catalog = CObjectDB.LoadItem();
        CItemConstInfo base = catalog.getTemplate(DogFightSettings.TICKET_ITEM_ID);
        if (base == null) {
            _log.warning("[DogFight] 베이스 템플릿 없음 — 즉석 복구 불가. id=" + item_id);
            return null;
        }

        CItemConstInfo restored = catalog.create_dogfight_ticket(base, item_id, GetTicketName(item_id));
        _log.info("[DogFight] 티켓 템플릿 즉석 복구: id=" + item_id);
        return restored;
    }

    private boolean collect_live_ids(TIntHashSet out) {
        boolean complete = true;
        for (final String table : ITEM_TABLES) {
            try (var connection = DatabaseFactory.getInstance().getConnection();
                    var statement = connection.prepareStatement("select distinct item_id from " + table
                            + " where item_id >= ? and item_id < ?")) {
                statement.setInt(1, START_TICKET_ITEM_ID);
                statement.setInt(2, m_boot_item_id);
                try (var rs = statement.executeQuery()) {
                    while (rs.next()) {
                        out.add(rs.getInt("item_id"));
                    }
                }
            } catch (Exception failure) {
                complete = false;
                DatabaseFactory.logOperationFailure(DogFightTicketIdManager.class, "collect_live_ids", failure);
            }
        }
        return complete;
    }

    public static boolean CanRestore(int id) {
        DogFightTicketIdManager manager = m_instance;
        if (manager == null || id < START_TICKET_ITEM_ID || id >= manager.m_item_id) return false;
        return id >= manager.m_boot_item_id || manager.m_historical.contains(id);
    }

    public static String GetTicketName(int id) {
        return "#" + ((id - START_TICKET_ITEM_ID) / 2 + 1) + "회차 투견티켓";
    }

    public void update_item_template() {
        if (m_boot_item_id <= START_TICKET_ITEM_ID) return;
        TIntHashSet live = new TIntHashSet();
        if (collect_live_ids(live) || m_historical == null) m_historical = live;
    }

    private static int NextAvailable(int next, CObjectDB.ItemData catalog) {
        if (next < START_TICKET_ITEM_ID) throw new IllegalStateException("Dogfight ticket cursor unavailable");
        while (next < Integer.MAX_VALUE && catalog.getAllTemplates().containsKey(next)) ++next;
        if (next == Integer.MAX_VALUE) throw new IllegalStateException("Dogfight ticket ID range was exhausted");
        return next;
    }

    public synchronized int next_id() {
        int id = NextAvailable(m_item_id, CObjectDB.LoadItem());
        PublishCursor(id + 1);
        return id;
    }

    public synchronized int[] next_ids(int amount) {
        int[] ids = new int[amount];
        final var catalog = CObjectDB.LoadItem();
        int next = m_item_id;
        for (int i = 0; i < amount; ++i) {
            ids[i] = NextAvailable(next, catalog);
            next = ids[i] + 1;
        }
        PublishCursor(next);
        return ids;
    }

    public int get_current_id() {
        return m_item_id;
    }

    public boolean is_ticket_item_id(int item_id) {
        return item_id >= START_TICKET_ITEM_ID && item_id < m_item_id
                && !CObjectDB.LoadItem().getAllTemplates().containsKey(item_id);
    }

    private void PublishCursor(int next) {
        if (!do_update(next)) throw new TicketStorageException();
        m_item_id = next;
    }

    private boolean do_update(int next) {
        try (var connection = DatabaseFactory.getInstance().getConnection();
                var pstm = connection.prepareStatement("insert into dogfight_item_id set identity=?, last_date=?, last_item_id=? "
                    + "on duplicate key update "
                    + "last_date=?, last_item_id=?")) {
            String local_time = CommonUtil.getLocalTime();
            int idx = 0;
            pstm.setInt(++idx, 0);
            pstm.setString(++idx, local_time);
            pstm.setInt(++idx, next);
            pstm.setString(++idx, local_time);
            pstm.setInt(++idx, next);
            pstm.executeUpdate();
            return true;
        } catch (Exception failure) {
            DatabaseFactory.logOperationFailure(DogFightTicketIdManager.class, "do_update", failure);
            return false;
        }
    }
}
