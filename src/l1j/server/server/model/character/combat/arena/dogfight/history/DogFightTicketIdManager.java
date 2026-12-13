package l1j.server.server.model.character.combat.arena.dogfight.history;

import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import gnu.trove.set.hash.TIntHashSet;
import java.util.logging.Logger;

import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.templates.CItemConstInfo;
import l1j.server.server.utils.CommonUtil;

public class DogFightTicketIdManager {
    private static final Logger _log = Logger.getLogger(DogFightTicketIdManager.class.getName());

    public static final int START_TICKET_ITEM_ID = 12_000_000;
    /** 아이템이 저장될 수 있는 모든 테이블 — 서버 스키마에 맞게 조정 */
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
    // Published sets are never mutated. A newly reloaded catalog can use the
    // last complete snapshot while the six ownership tables are being read.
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
        // 1. 이미 템플릿이 있으면 그대로 반환
        CItemConstInfo existing = CObjectDB.LoadItem().getTemplate(item_id);
        if(existing != null){
            return existing;
        }

        // 2. 티켓 대역인지 확인 — 아니면 절대 개입하지 않음
        if(!is_ticket_item_id(item_id)){
            _log.warning("[DogFight] 티켓 대역이 아닌 ID의 ensure 요청: " + item_id);
            return null;
        }

        // 3. ★ 무한생성 방지 — DB에 실제로 이 티켓을 보유한 로우가 있는지 확인
        //    (존재하지 않는 ID로 템플릿 몰래 만들어주면 가짜 티켓이 생기는 꼴)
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
            // DB 어디에도 없음 → 이미 유실된/가짜 ID → 템플릿 만들어주지 않음
            _log.warning("[DogFight] DB에 존재하지 않는 티켓 ID 요청 — 복구 거부: " + item_id);
            return null;
        }

        // 베이스 템플릿 확인
        final var catalog = CObjectDB.LoadItem();
        CItemConstInfo base = catalog.getTemplate(DogFightSettings.TICKET_ITEM_ID);
        if (base == null) {
            _log.warning("[DogFight] 베이스 템플릿 없음 — 즉석 복구 불가. id=" + item_id);
            return null;
        }

        // 즉석 생성 + 등록
        CItemConstInfo restored = catalog.create_dogfight_ticket(base, item_id, GetTicketName(item_id));
        _log.info("[DogFight] 티켓 템플릿 즉석 복구: id=" + item_id);
        return restored;
    }

    /** 유통 중인 티켓 id를 찾아 set에 수집 */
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

    // No singleton creation, SQL or manager lock here. Older IDs must
    // have actual inventory/warehouse rows. This session can still be unsaved.
    public static boolean CanRestore(int id) {
        DogFightTicketIdManager manager = m_instance;
        if (manager == null || id < START_TICKET_ITEM_ID || id >= manager.m_item_id) return false;
        return id >= manager.m_boot_item_id || manager.m_historical.contains(id);
    }

    // Preserve the legacy reload label. Live tickets use their own corner names.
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

    // Make the range visible only after the database accepted the new cursor.
    // A failed batch must never escape to the shop or to inventory storage.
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
