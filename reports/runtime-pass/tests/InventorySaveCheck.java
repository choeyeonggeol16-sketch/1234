import java.lang.reflect.Field;
import java.lang.management.ManagementFactory;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.sql.Statement;
import java.util.concurrent.RejectedExecutionException;
import java.util.logging.*;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.storage.CacheD;

/** Isolated H2. Real User inventory, CacheD owner admission, workers and SQL. */
public final class InventorySaveCheck {
    static final int OWNER = 101, OTHER = 102;
    static boolean after;
    static CacheD cache;
    static Statement sql;
    static int logs;
    static void check(boolean value, String what) {
        if (!value) throw new AssertionError(what);
    }
    static User user(int id) {
        User pc = new User();
        pc.setId(id);
        pc.setName("owner" + id);
        pc.setCacheDSessionEpoch(cache.registerLoadedCharacterSession("account" + id, pc.getName(), id));
        return pc;
    }
    static class Probe extends CItem {
        RuntimeException failure;
        Error fatal;
        Runnable beforeAdmission;
        int reads;
        Probe() { super(CObjectDB.GetItem(40308), 1); }
        @Override public int getRecordingColumns() {
            reads++;
            if (failure != null) throw failure;
            if (fatal != null) throw fatal;
            int dirty = super.getRecordingColumns();
            if (beforeAdmission != null) beforeAdmission.run();
            return dirty;
        }
    }
    static Probe add(User pc, int id, int owner) throws Exception {
        Probe item = new Probe();
        item.setId(id);
        item._cha = pc;
        pc.getInventory().getItems().add(item);
        if (owner > 0) cache.registerLoadedItemOwner(owner, id);
        sql.executeUpdate("INSERT INTO character_items (id,char_id,item_id,count) VALUES("+id+","+(owner == 0 ? pc.getId() : owner)+",40308,1)");
        item.setCount(id + 10);
        return item;
    }
    static int count(int id) throws Exception {
        try (var rs = sql.executeQuery("SELECT count FROM character_items WHERE id=" + id)) {
            check(rs.next(), "missing row");
            return rs.getInt(1);
        }
    }
    static void flush(int owner) {
        check(cache.flushItemsByCharacter(owner, 5000), "worker drain");
    }
    static RuntimeException save(User pc) {
        try { pc.saveInventory(); }
        catch (RuntimeException ex) { return ex; }
        throw new AssertionError("expected first failure");
    }
    static void finalSave() throws Exception {
        User pc = user(OWNER);
        add(pc, 1, OWNER);
        add(pc, 2, 0);       // no owner in CacheD
        Probe moved = add(pc, 3, OTHER);
        Probe tail = add(pc, 4, OWNER);
        logs = 0;
        RuntimeException failure;
        synchronized (pc.autoSaveLifecycleLock()) { failure = save(pc); }
        check(failure instanceof RejectedExecutionException && failure.getMessage().contains("unknown: 2"), "first rejection");
        cache.requestCharacterItemOwnerRelease(OWNER, pc.getCacheDSessionEpoch());
        flush(OWNER);
        flush(OTHER);
        System.out.printf("OBSERVATION final-save prior=%d unknown=%d transferred=%d tail=%d tail_attempts=%d log_records=%d%n",
                count(1), count(2), count(3), count(4), tail.reads, logs);
        check(count(1) == 11 && count(2) == 1 && count(3) == 1 && count(4) == (after ? 14 : 1), "final SQL rows");
        check(tail.reads == (after ? 1 : 0) && moved.reads == tail.reads && logs <= 1, "attempts/logs");
    }
    static void periodic() throws Exception {
        User pc = user(103);
        add(pc, 5, 103);
        add(pc, 6, 0);
        add(pc, 7, OTHER);
        add(pc, 8, 103);
        check(pc.saveInventoryIfReady(), "periodic admission");
        flush(103);
        flush(OTHER);
        check(count(5) == 15 && count(6) == 1 && count(7) == 1 && count(8) == 18, "periodic owner filter");
        System.out.println("PASS periodic owner filtering, SQL 15/1/1/18");
    }
    static void failures() throws Exception {
        User pc = user(104);
        RuntimeException first = new IllegalStateException("first");
        add(pc, 9, 104).failure = first;
        for (int i = 10; i < 138; i++) add(pc, i, 0);
        Probe last = add(pc, 138, 104);
        logs = 0;
        check(save(pc) == first, "same first exception");
        flush(104);
        check(count(9) == 1 && count(138) == (after ? 148 : 1) && logs <= 1, "bounded full capture");
        System.out.printf("OBSERVATION first_failure_preserved=yes tail=%d tail_attempts=%d log_records=%d%n",count(138),last.reads,logs);
        User fatal = user(105);
        Error expected = new AssertionError("fatal");
        add(fatal, 139, 105).fatal = expected;
        Probe untouched = add(fatal, 140, 105);
        try { fatal.saveInventory(); throw new AssertionError("fatal swallowed"); }
        catch (Error e) { check(e == expected && untouched.reads == 0, "fatal propagation"); }
        System.out.println("PASS fatal propagation");
    }
    static void stale() throws Exception {
        User old = user(107);
        Probe previous = add(old, 145, 107);
        User next = user(107);
        check(old.getCacheDSessionEpoch() != next.getCacheDSessionEpoch(), "new session");
        RuntimeException ex = save(old);
        check(ex instanceof RejectedExecutionException && ex.getMessage().contains("Stale item session"), "stale session rejection");
        flush(107);
        check(count(145) == 1, "stale session write");
        User seller = user(108);
        User buyer = user(109);
        Probe moved = add(seller, 146, 109);
        Probe valid = add(seller, 147, 108);
        // The iterator still has the pre-transfer snapshot as ownership changes.
        moved.beforeAdmission = () -> {
            seller.getInventory().getItems().remove(moved);
            moved._cha = buyer;
            buyer.getInventory().getItems().add(moved);
        };
        seller.saveInventory();
        flush(108);
        flush(109);
        check(count(146) == (after ? 1 : 156) && count(147) == 157, "inventory snapshot after transfer");
        System.out.printf("OBSERVATION stale_session_rejected=yes moved_during_capture=%d remaining=%d%n",count(146),count(147));
    }
    private static void awaitCacheLock(Thread submitter, Object lock) throws Exception {
        var threads = ManagementFactory.getThreadMXBean();
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < end) {
            var state = threads.getThreadInfo(submitter.threadId(), 16);
            check(state != null, "save finished before reaching CacheD");
            if (state.getThreadState() == Thread.State.BLOCKED
                    && state.getLockOwnerId() == Thread.currentThread().threadId()
                    && state.getLockInfo() != null
                    && state.getLockInfo().getIdentityHashCode() == System.identityHashCode(lock)) {
                for (var frame : state.getStackTrace()) {
                    if (frame.getClassName().equals(CacheD.class.getName())) return;
                }
            }
            Thread.sleep(1);
        }
        throw new AssertionError("submitter did not block in CacheD on the expected monitor");
    }
    static void transferWhileBlocked() throws Exception {
        User seller = user(110);
        User buyer = user(111);
        Probe moved = add(seller, 148, 110);
        Probe tail = add(seller, 149, 110);
        Field mutex = CacheD.class.getDeclaredField("lock");
        mutex.setAccessible(true);
        Object lock = mutex.get(cache);
        var task = new FutureTask<Void>(() -> { seller.saveInventory(); return null; });
        var submitter = new Thread(task, "test-final-save");
        synchronized (lock) {
            submitter.start();
            // The seller has checked its inventory but has not acquired the queue monitor.
            awaitCacheLock(submitter, lock);
            // Model a completed ownership change. No production SQL runs under this lock.
            check(sql.executeUpdate("UPDATE character_items SET char_id=111 WHERE id=148 AND char_id=110") == 1,
                    "row transfer");
            cache.registerLoadedItemOwner(111, 148);
            check(seller.getInventory().getItems().remove(moved), "seller unlink");
            moved._cha = buyer;
            buyer.getInventory().getItems().add(moved);
        }
        task.get(5, TimeUnit.SECONDS);
        flush(110);
        flush(111);
        check(moved.reads == 1 && tail.reads == 1, "unexpected capture order");
        try (var rs = sql.executeQuery("SELECT char_id FROM character_items WHERE id=148")) {
            check(rs.next() && rs.getInt(1) == 111, "owner changed after submission");
        }
        System.out.printf("OBSERVATION CacheD_monitor_blocked=yes buyer_count=%d seller_tail=%d%n", count(148), count(149));
        check(count(148) == (after ? 1 : 158) && count(149) == 159, "transfer during CacheD admission");
    }
    static class LogoutActor extends User {
        int characterCalls;
        @Override public boolean saveIfReady() {
            characterCalls++;
            return true; // This check has only inventory and buff tables.
        }
    }
    static void logout() throws Exception {
        var pc = new LogoutActor();
        pc.setId(106);
        pc.setName("owner106");
        pc.setCacheDSessionEpoch(cache.registerLoadedCharacterSession("account106", pc.getName(), pc.getId()));
        add(pc, 141, 106);
        add(pc, 142, 0);
        add(pc, 143, OTHER);
        add(pc, 144, 106);
        sql.execute("create table character_buff(char_obj_id int,skill_id int,remaining_time int,poly_id int)");
        var log = Logger.getLogger(User.class.getName());
        int[] errors = {0};
        Handler handler = new Handler() {
            public void publish(LogRecord r) {
                if (r.getMessage().contains("Logout item save admission failed") && r.getThrown() instanceof RejectedExecutionException) errors[0]++;
            }
            public void flush() {}
            public void close() {}
        };
        logs = 0;
        log.addHandler(handler);
        try { pc.quitGame(); } finally { log.removeHandler(handler); }
        cache.requestCharacterItemOwnerRelease(pc.getId(), pc.getCacheDSessionEpoch());
        flush(106);
        flush(OTHER);
        check(pc.characterCalls == 1 && errors[0] == 1 && logs <= 1, "logout error boundary");
        check(count(141)==151 && count(142)==1 && count(143)==1 && count(144)==(after?154:1), "logout writes");
        System.out.printf("OBSERVATION quitGame prior=%d unknown=%d transferred=%d tail=%d failure_logs=%d%n",
                count(141),count(142),count(143),count(144),errors[0]+logs);
    }
    static void run(String mode) throws Exception {
        after = mode.equals("after");
        check(after || mode.equals("before"), "specify before|after");
        Field poolField = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        poolField.setAccessible(true);
        check(poolField.get(null) == null, "isolated JVM required");
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl("jdbc:h2:mem:inventory;MODE=MySQL;NON_KEYWORDS=COUNT,PACKAGE");
        config.setMaximumPoolSize(5);
        try (var pool = new HikariDataSource(config); var con = pool.getConnection(); var statement = con.createStatement()) {
            check(con.getMetaData().getURL().startsWith("jdbc:h2:mem:"), "isolated H2 required");
            poolField.set(null, pool);
            sql = statement;
            sql.execute("create table character_items(id int primary key,char_id int,item_id int,count int,is_id int,is_equipped int,enchantlvl int,durability int,charge_count int,remaining_time int,last_used timestamp,bless int,attr_enchantlvl int,end_time timestamp,package int,bless_level int,bless_level2 int,item_level int,Hotel_Town varchar(120),special_enchant int)");
            // MySQL-only receipt schema verification is not part of ordinary item UPDATE.
            var dbLog = Logger.getLogger(CacheD.class.getName());
            dbLog.setLevel(Level.OFF);
            cache = CacheD.getInstance();
            check(cache.drainBeforeOwnerShutdown(5000), "schema probe drain");
            dbLog.setLevel(Level.INFO);
            var invLog = Logger.getLogger(CUserInventory.class.getName());
            invLog.setUseParentHandlers(false);
            invLog.addHandler(new Handler() {
                public void publish(LogRecord r) { logs++; }
                public void flush() {}
                public void close() {}
            });
            try {
                finalSave();
                periodic();
                failures();
                stale();
                transferWhileBlocked();
                logout();
            } finally { check(cache.shutdown(5000), "clean shutdown"); }
            System.out.println("PASS isolated CacheD workers drained " + mode);
        } finally { poolField.set(null, null); }
    }
    public static void main(String[] args) {
        try { run(args[0]); } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
