import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameInfo;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameManager;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistory;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistoryInfo;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightTicketIdManager;
import l1j.server.server.templates.CItemConstInfo;

/** Fresh JVM only. Real round creation and cancellation, in-memory H2, no timers or gameplay. */
public final class TicketCancelCheck {
    private static final int FIRST = 12_000_000, ROUNDS = 8000, N = ROUNDS * 3;
    private static final String[] TABLES = {"character_items", "character_warehouse", "clan_warehouse",
            "character_special_warehouse", "character_elf_warehouse", "character_package_warehouse"};
    private static void check(boolean result, String msg) {
        if (!result) throw new AssertionError(msg);
    }
    private static void schema(Statement sql) throws Exception {
        sql.execute("create table dogfight_item_id(identity int primary key,last_date varchar(100),last_item_id int)");
        sql.execute("create table dogfight_history(game_number int primary key,winner_item_id int,winner_dividend double,ticket_price int)");
        for (String table : TABLES) sql.execute("create table " + table + "(item_id int not null, item_name varchar(200))");
    }
    private static int scalar(Statement sql, String query) throws Exception {
        try (var result = sql.executeQuery(query)) {
            check(result.next(), "missing row");
            return result.getInt(1);
        }
    }
    private static long used() {
        System.gc();
        System.gc();
        Runtime r = Runtime.getRuntime();
        return r.totalMemory() - r.freeMemory();
    }
    private static void rounds(List<WeakReference<CItemConstInfo>> tickets, List<WeakReference<String>> names) {
        var history = DogFightHistory.getInstance();
        var manager = DogFightGameManager.newInstance(new ArrayList<>(List.of(0, 2)), ROUNDS);
        var catalog = CObjectDB.LoadItem();
        int n = 0;
        for (int i = 0; i < ROUNDS; i++) {
            boolean four = (i & 1) != 0;
            manager.set_game_info(DogFightGameInfo.get_game_info(four ? 2 : 0));
            // This calls DogFightHistoryInfo.newInstance and publishes the active round for do_cancel_game.
            DogFightHistoryInfo round = history.create_new_history(manager);
            check(history.get_current_history() == round && history.get_current_manager() == manager, "round activation");
            check(round.get_ticket_width() == (four ? 4 : 2), "round width");
            for (var ticket : round.get_tickets_info()) {
                CItemConstInfo t = ticket.get_template();
                String expected = String.format(Locale.US, DogFightSettings.TICKET_NAME, round.get_game_number(),
                        ticket.get_corner_id() + 1, ticket.get_corner_name());
                int id = FIRST + n;
                check(t.getItemId() == id && expected.equals(t.getName()) && expected.equals(t.getNameId()), "round ticket identity");
                check(catalog.findItemId(id) && expected.equals(catalog.findItemIdByName(id))
                        && expected.equals(catalog.getTemplate(id).getName()), "active ticket missing");
                tickets.set(n, new WeakReference<>(t));
                names.set(n++, new WeakReference<>(t.getName()));
            }
            history.do_cancel_game();
            check(history.get_current_history() == null && history.get_current_manager() == null, "cancelled round still active");
        }
        check(n == N, "ticket count");
    }
    private static int visible(List<WeakReference<CItemConstInfo>> refs, boolean generic) {
        var catalog = CObjectDB.LoadItem();
        int count = 0;
        for (int i = FIRST; i < FIRST + N; i++) {
            CItemConstInfo template = catalog.getTemplate(i);
            check(template != null && catalog.findItemId(i) && template.getItemId() == i, "unknown issued ID");
            String name = template.getName();
            if (generic) {
                check(("#" + ((i - FIRST) / 2 + 1) + "회차 투견티켓").equals(name), "wrong restored name");
            } else {
                check(name.contains("[") && name.endsWith("] 투견티켓"), "baseline lost active name");
            }
            check(name.equals(catalog.findItemIdByName(i)) && name.equals(template.getNameId()), "lookup mismatch");
            refs.set(i - FIRST, new WeakReference<>(template));
            count++;
        }
        check(!catalog.findItemId(FIRST + N) && catalog.getTemplate(FIRST + N) == null, "unissued ticket present");
        return count;
    }
    private static int retainedAfterScan(List<WeakReference<CItemConstInfo>> refs) {
        used();
        int alive = 0;
        for (var ref : refs) if (!ref.refersTo(null)) alive++;
        return alive;
    }
    private static void exercise(Statement sql, String mode) throws Exception {
        DogFightSettings.do_load();
        DogFightGameInfo.do_load();
        var catalog = CObjectDB.LoadItem();
        var ids = DogFightTicketIdManager.getInstance();
        check(ids.get_current_id() == FIRST, "first ID");
        check(DogFightHistory.getInstance().get_current_history() == null, "unexpected active round");
        int baseAll = catalog.getAllTemplates().size(), baseEtc = catalog._etcitems.size();
        List<WeakReference<CItemConstInfo>> tickets = new ArrayList<>(N);
        List<WeakReference<String>> names = new ArrayList<>(N);
        for (int i = 0; i < N; i++) {
            tickets.add(new WeakReference<>(null));
            names.add(new WeakReference<>(null));
        }
        long heap = used();
        rounds(tickets, names);
        long delta = used() - heap;
        int all = catalog.getAllTemplates().size(), etc = catalog._etcitems.size();
        int freed = 0, freedNames = 0;
        for (int i = 0; i < N; i++) {
            if (tickets.get(i).refersTo(null)) freed++;
            if (names.get(i).refersTo(null)) freedNames++;
        }
        check(ids.get_current_id() == FIRST + N && scalar(sql, "select last_item_id from dogfight_item_id where identity=0") == FIRST + N, "ID persistence");
        check(scalar(sql, "select count(*) from dogfight_history") == 0, "cancelled round settled");
        for (String table : TABLES) check(scalar(sql, "select count(*) from " + table) == 0, "unexpected purchase");
        int active = visible(tickets, mode.equals("after"));
        int retained = retainedAfterScan(tickets);
        CObjectDB.ReloadItem();
        ids.update_item_template();
        int restored = visible(tickets, true);
        int retainedReloaded = retainedAfterScan(tickets);
        System.out.printf("mode=%s cancelled=%d two_corner=%d four_corner=%d unsold=%d static_all=%d->%d static_etc=%d->%d cleared_templates=%d cleared_names=%d visible=%d visible_after_reload=%d retained_after_scan=%d retained_after_reload_scan=%d heap_delta_bytes=%d%n",
                mode, ROUNDS, ROUNDS/2, ROUNDS/2, N, baseAll, all, baseEtc, etc, freed, freedNames, active, restored, retained, retainedReloaded, delta);
        check(active == N && restored == N, "all issued IDs must remain visible");
        if (mode.equals("before")) {
            check(all == baseAll + N && etc == baseEtc + N && freed == 0 && freedNames == 0, "baseline retention");
            check(retained == N && retainedReloaded == N, "baseline static retention");
        } else {
            check(all == baseAll && etc == baseEtc && freed == N && freedNames == N, "cancelled tickets retained");
            check(retained <= 128 && retainedReloaded <= 128, "lookup cache exceeded bound");
        }
        System.out.println("PASS active names, cancelled rounds, persisted ID, no purchases, no settlement, lookup and reload");
    }
    private static void run(String mode) throws Exception {
        check(mode.equals("before") || mode.equals("after"), "specify before|after");
        Locale.setDefault(Locale.US);
        var cfg = new HikariConfig();
        cfg.setJdbcUrl("jdbc:h2:mem:cancel;MODE=MySQL;NON_KEYWORDS=IDENTITY");
        cfg.setMaximumPoolSize(2);
        cfg.setMinimumIdle(1);
        Field field = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        field.setAccessible(true);
        check(field.get(null) == null, "fresh isolated process required");
        try (var pool = new HikariDataSource(cfg); var conn = pool.getConnection(); var sql = conn.createStatement()) {
            check(conn.getMetaData().getURL().startsWith("jdbc:h2:mem:"), "H2 memory database required");
            field.set(null, pool);
            schema(sql);
            exercise(sql, mode);
        } finally {
            field.set(null, null);
        }
    }
    public static void main(String[] args) {
        try { run(args[0]); }
        catch (Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
