import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightHistory;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameInfo;
import l1j.server.server.model.character.combat.arena.dogfight.game.DogFightGameManager;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.character.combat.arena.dogfight.DogFightSettings;
import l1j.server.server.model.character.combat.arena.dogfight.history.DogFightTicketIdManager;
import l1j.server.server.model.world.event.bugrace.CBugRace;

public final class TicketIsolationCheck {
    static final int FIRST = 12_000_000, NEXT = FIRST + 200, COUNT = 4096;
    static final String[] TABLES = {"character_items", "character_warehouse", "clan_warehouse",
            "character_special_warehouse", "character_elf_warehouse", "character_package_warehouse"};

    static void require(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static final class GatePool extends HikariDataSource {
        final AtomicInteger requests = new AtomicInteger();
        final CountDownLatch pending = new CountDownLatch(1), resume = new CountDownLatch(1);
        volatile Thread blocked;
        GatePool(HikariConfig cfg) { super(cfg); }

        @Override public Connection getConnection() throws SQLException {
            requests.incrementAndGet();
            if (blocked == Thread.currentThread()) {
                pending.countDown();
                try {
                    require(resume.await(60, TimeUnit.SECONDS), "refresh timed out");
                } catch (InterruptedException ex) {
                    throw new AssertionError(ex);
                }
            }
            return super.getConnection();
        }
    }

    static void schema(Statement sql) throws SQLException {
        sql.execute("create table dogfight_item_id(identity int primary key, last_date varchar(100), last_item_id int)");
        sql.execute("insert into dogfight_item_id values(0,'',"+NEXT+")");
        for (int i = 0; i < TABLES.length; i++) {
            sql.execute("create table "+TABLES[i]+"(item_id int not null)");
            sql.execute("insert into "+TABLES[i]+" values("+(FIRST+i)+"),(8000001)");
        }
        sql.execute("create table bug_history(round int)");
    }

    static void catalog(Statement sql) throws Exception {
        var catalog = CObjectDB.LoadItem();
        int count = 0;
        for (int id : catalog.getAllTemplates().keys()) {
            if (id <= 8_000_000 || id >= 120_000_000) continue;
            count++;
            for (String table : TABLES) sql.addBatch("insert into "+table+" values("+id+")");
        }
        sql.executeBatch();
        CObjectDB.LoadItem().initRace();
        for (String table : TABLES) {
            try (var rs = sql.executeQuery("select count(*) from "+table+" where item_id not in (8000001) and item_id < "+FIRST+
                    " or item_id >= "+(FIRST+6))) {
                require(rs.next() && rs.getInt(1) == count, "static ID lost from "+table);
            }
        }
        require(count == 109, "static definition count changed "+count);
        System.out.println("PASS static definitions="+count+" storageTables=6 kept="+(count*6));
        CBugRace race = CBugRace.getInstance();
        var check = CBugRace.class.getDeclaredMethod("HasTicketIds");
        check.setAccessible(true);
        var field = CBugRace.class.getDeclaredField("_nextTicketId");
        field.setAccessible(true);
        field.setInt(race,FIRST-20);
        require((boolean)check.invoke(race) && field.getInt(race) == FIRST-20,"last complete shop");
        field.setInt(race,FIRST-19);
        require(!(boolean)check.invoke(race) && field.getInt(race) == FIRST-19,"incomplete shop");
        System.out.println("PASS last 20 IDs accepted, 19 refused without cursor advance");
    }

    static void stress(GatePool pool, Statement sql) throws Exception {
        var ids = DogFightTicketIdManager.getInstance();
        require(ids.get_current_id()==NEXT && CObjectDB.GetItem(FIRST)!=null,"startup");
        ids.next_ids(COUNT);
        CObjectDB.ReloadItem();
        var db = CObjectDB.LoadItem();
        require(db.getTemplate(NEXT)!=null && db.getTemplate(FIRST)!=null,"reload gap");
        sql.execute("delete from character_items where item_id="+FIRST);
        sql.execute("insert into character_items values("+(FIRST+50)+")");
        ExecutorService exec = Executors.newFixedThreadPool(5);
        try {
            Future<?> refresh = exec.submit(() -> {
                pool.blocked = Thread.currentThread();
                ids.update_item_template();
            });
            try {
                require(pool.pending.await(10,TimeUnit.SECONDS),"no refresh query");
                int initial = pool.requests.get();
                ArrayList<Future<?>> readers = new ArrayList<>();
                for (int part = 0; part < 4; part++) {
                    final int offset = part * 128;
                    readers.add(exec.submit(() -> {
                        for (int i = 0; i < 25_000; i++) {
                            int id = NEXT + (i + offset) % COUNT;
                            var t = CObjectDB.GetItem(id);
                            require(t != null && t.getItemId()==id && t.getName().equals(DogFightTicketIdManager.GetTicketName(id)),
                                    "cache collision");
                            require(CObjectDB.GetItem(FIRST)!=null && CObjectDB.GetItem(FIRST+50)==null &&
                                    CObjectDB.GetItem(NEXT+COUNT)==null && CObjectDB.GetItem(40308)!=null, "mixed ownership");
                        }
                    }));
                }
                for (Future<?> worker : readers) worker.get(25,TimeUnit.SECONDS);
                require(!refresh.isDone() && initial==pool.requests.get(),"read triggered connection or refresh finished");
                System.out.println("PASS paused DB refresh, readers=4 iterations=100000 GetItem=500000 poolRequests=0");
            } finally {
                pool.resume.countDown();
            }
            refresh.get(20,TimeUnit.SECONDS);
        } finally {
            exec.shutdownNow();
        }
        require(CObjectDB.GetItem(FIRST)==null && CObjectDB.GetItem(FIRST+50)!=null, "snapshot not replaced");
        sql.execute("alter table clan_warehouse rename to offline");
        sql.execute("delete from character_items");
        ids.update_item_template();
        require(CObjectDB.GetItem(FIRST+50)!=null && CObjectDB.GetItem(FIRST+2)!=null,"partial refresh published");
        sql.execute("alter table offline rename to clan_warehouse");
        ids.update_item_template();
        require(CObjectDB.GetItem(FIRST+50)==null && CObjectDB.GetItem(FIRST+2)!=null,"no recovery");
        System.out.println("PASS full refresh, one unavailable table retained prior snapshot, retry published changes");
        var base = db.getTemplate(DogFightSettings.TICKET_ITEM_ID);
        var ticket = db.create_dogfight_ticket(base,NEXT,"original");
        db.SettleDogFightTicket(ticket,false);
        db.SettleDogFightTicket(ticket,true);
        require(db.getTemplate(NEXT)==ticket,"late sale");
        var newer = db.create_dogfight_ticket(base,NEXT,"replacement");
        db.SettleDogFightTicket(ticket,false);
        require(db.getTemplate(NEXT)==newer,"stale release");
        db.SettleDogFightTicket(newer,true);
        db.SettleDogFightTicket(newer,false);
        require(db.getTemplate(NEXT)==newer,"sale lost");
        System.out.println("PASS retirement before sale, stale release, sale before retirement");
    }

    static void storage(Statement sql) throws Exception {
        sql.execute("create table dogfight_history(game_number int,winner_item_id int,winner_dividend double,ticket_price int)");
        DogFightGameInfo.do_load();
        var history = DogFightHistory.getInstance();
        var ids = DogFightTicketIdManager.getInstance();
        int cursor = ids.get_current_id();
        int round = history.get_current_game_number();
        sql.execute("alter table dogfight_item_id rename to paused");
        boolean failed = false;
        try { ids.next_id(); }
        catch (DogFightTicketIdManager.TicketStorageException expected) { failed=true; }
        require(failed && ids.get_current_id()==cursor && CObjectDB.GetItem(cursor)==null,"unpersisted single ID");
        var manager = DogFightGameManager.newInstance(new ArrayList<>(java.util.List.of(0)), 1);
        var start = DogFightGameManager.class.getDeclaredMethod("startMatch");
        start.setAccessible(true);
        var transition = DogFightGameManager.class.getDeclaredField("transition");
        transition.setAccessible(true);
        long before = System.nanoTime()/1_000_000L;
        start.invoke(manager);
        require(ids.get_current_id()==cursor && CObjectDB.GetItem(cursor)==null && CObjectDB.GetItem(cursor+1)==null,
                "unpersisted batch IDs");
        require(!manager.is_run() && manager.get_current_match_count()==0 && history.get_current_history()==null
                && history.get_current_game_number()==round,"failed issue published");
        CServerTimer timer = (CServerTimer)transition.get(manager);
        var deadline = CServerTimer.class.getDeclaredField("deadlineMs");
        deadline.setAccessible(true);
        require(timer!=null && !timer.isCancelled() && deadline.getLong(timer)-before>=30_000L,"backoff");
        manager.stopTimers();
        require(transition.get(manager)==null && timer.isCancelled(),"retry not cancelled");
        sql.execute("alter table paused rename to dogfight_item_id");
        require(ids.next_id()==cursor,"skipped cursor on recovery");
        var retry = DogFightGameManager.newInstance(new ArrayList<>(),1).set_game_info(DogFightGameInfo.get_game_info(0));
        var info = history.create_new_history(retry);
        require(info.get_game_number()==round+1 && info.get_tickets_info().get(0).get_template().getItemId()==cursor+1,
                "incorrect next round");
        try (var rs = sql.executeQuery("select last_item_id from dogfight_item_id where identity=0")) {
            require(rs.next() && rs.getInt(1)==cursor+3 && ids.get_current_id()==cursor+3,"cursor not saved");
        }
        history.do_cancel_game();
        System.out.println("PASS failed single and batch unpublished, round unchanged, retry scheduled >=30s and cancelled, cursor recovered");
        var catalog = CObjectDB.LoadItem();
        var manual = catalog.create_dogfight_ticket(catalog.getTemplate(4100283),11000123,"local");
        require(CObjectDB.GetItem(11000123)==manual && catalog.findItemId(11000123)
                && "local".equals(catalog.findItemIdByName(11000123)),"manual legacy ID");
        System.out.println("PASS explicit legacy ticket registration");
    }

    static void run() throws Exception {
        DogFightSettings.do_load();
        Field field=DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        field.setAccessible(true);
        require(field.get(null)==null,"isolated process required");
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl("jdbc:h2:mem:isolation;MODE=MySQL;NON_KEYWORDS=IDENTITY");
        cfg.setMaximumPoolSize(3);
        try (var pool = new GatePool(cfg); var conn = pool.getConnection(); var sql = conn.createStatement()) {
            require(conn.getMetaData().getURL().startsWith("jdbc:h2:mem:"),"requires memory-only H2");
            field.set(null,pool);
            schema(sql);
            catalog(sql);
            stress(pool,sql);
            storage(sql);
        } finally {
            field.set(null,null);
        }
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
