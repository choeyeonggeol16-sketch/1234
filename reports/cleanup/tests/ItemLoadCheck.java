import static l1j.server.server.model.inventory.CUserInventory.*;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.sql.Connection;
import java.sql.Timestamp;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.storage.cached.CCachedItem.ItemSnapshot;
import l1j.server.server.storage.cached.CWareHouse;

/** Production login reader and partial UPDATE on an isolated, in-memory H2 database. */
public final class ItemLoadCheck {
    static final int OWNER = 401, N = 257;
    static final int[] FLAGS = {COL_ITEMID, COL_COUNT, COL_IS_ID, COL_EQUIPPED, COL_ENCHANTLVL,
            COL_DURABILITY, COL_CHARGE_COUNT, COL_REMAINING_TIME, COL_DELAY_EFFECT, COL_BLESS,
            COL_ATTRENCHANTLVL, COL_END_TIME, COL_PACKAGE, COL_BLESS_LEVEL, COL_BLESS_LEVEL2,
            COL_ITEM_LEVEL, COL_HOTEL_TOWN, COL_SPECIAL_ENCHANT};
    static final String COLUMNS = "item_id,count,is_id,is_equipped,enchantlvl,durability,charge_count,remaining_time,"
            + "last_used,bless,attr_enchantlvl,end_time,package,bless_level,bless_level2,item_level,Hotel_Town,special_enchant";
    static final long FULL = (1L << FLAGS.length) - 1;
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    static void mask(CItem item, int expected, String label) {
        int got = item.getRecordingColumns();
        if (got != expected) throw new AssertionError(label + " row=" + item.getId() + " wanted=" + expected + " got=" + got);
    }
    static Object[] values(int id) {
        int kind = (id - 1) % 6;
        return switch (kind) {
            case 0 -> new Object[]{40308, id, 1, 0, 0, 0, 0, 0, null, 1, 0, null, 0, 0, 0, 0, null, 0};
            case 1 -> new Object[]{40308, id + 1000, 0, 1, 7, 3, 200, 3600, null, 2, 5, null, 1, 1, 2, 3, "", 12345678};
            case 2 -> new Object[]{40308, Integer.MAX_VALUE, 1, 1, -30000, 127, Integer.MAX_VALUE, -1, null,
                    66000, 20, null, 1, -65537, 65536, Integer.MIN_VALUE, "", 0x81234567};
            case 3 -> new Object[]{40308, id, 1, 0, 0, 0, 0, 0, Timestamp.valueOf("1969-12-31 23:59:59.123456789"),
                    0, 0, null, 0, 0, 0, 0, null, 0};
            case 4 -> new Object[]{40308, id + 300, 0, 1, -7, 31, 128, 61, null, -5, 19,
                    Timestamp.valueOf("2035-09-27 07:12:45.987654321"), 0, 255, 256, 257, "여관 " + id, 0x7fffffff};
            default -> new Object[]{40308, id + 700, 1, 0, 2, 2, 3, 4, null, 1, 3, null, 0, 2, 1, 5, "가" + id, 0};
        };
    }
    static void schema(Connection con) throws Exception {
        try (var stmt = con.createStatement()) {
            // CPendingCredit checks MySQL's ENGINE metadata. No credit table exists in this fixture.
            stmt.execute("create constant ENGINE value 'InnoDB'");
            stmt.execute("create table character_items(id int primary key,char_id int,item_id int,count int,is_id int,"
                    + "is_equipped int,enchantlvl int,durability int,charge_count int,remaining_time int,last_used timestamp(9),"
                    + "bless int,attr_enchantlvl int,end_time timestamp(9),package int,bless_level int,bless_level2 int,"
                    + "item_level int,Hotel_Town varchar(100),special_enchant int)");
            stmt.execute("create table companion_instance(control_object_id int primary key,object_id int,is_oblivion int,"
                    + "current_hp int,level int,companion_name varchar(80),elixir_use_count int,name_changed_count int)");
            stmt.execute("insert into companion_instance values(2,3001,0,451,17,'보리',2,1)");
        }
        try (var ps = con.prepareStatement("insert into character_items(id,char_id," + COLUMNS
                + ") values (?,?" + ",?".repeat(FLAGS.length) + ")")) {
            for (int id = 1; id <= N; id++) {
                ps.setInt(1, id);
                ps.setInt(2, OWNER);
                var row = values(id);
                for (int i = 0; i < row.length; i++) ps.setObject(i + 3, row[i]);
                ps.addBatch();
            }
            check(ps.executeBatch().length == N, "seed");
        }
    }
    static CItem[] load() throws Exception {
        List<CItem> rows = CWareHouse.loadItemSnapshot(OWNER);
        check(rows.size() == N, "rows");
        CItem[] result = new CItem[N + 1];
        for (CItem t : rows) {
            int id = t.getId();
            check(id > 0 && id <= N && result[id] == null, "duplicate or invalid id");
            check((t.GetPetCard() != null) == (id == 2), "companion metadata");
            mask(t, 0, "fresh load");
            result[id] = t;
        }
        return result;
    }
    static Object[] current(CItem t) {
        return new Object[]{t.getItemId(), t.getCount(), t.isIdentified()?1:0, t.isEquipped()?1:0,
                t.getEnchantLevel(), t.get_durability(), t.getChargeCount(), t.getRemainingTime(),
                t.getLastUsed(), t.getBless(), t.getAttrEnchantLevel(), t.getEndTime(), t.isPackage()?1:0,
                t.get_bless_level(), t.get_bless_level2(), t.get_item_level(), t.getHotel_Town(), t.getSpecialEnchant()};
    }
    static Object[] persisted(CItem.LastStatus s) {
        return new Object[]{s.itemId,s.count,s.isIdentified?1:0,s.isEquipped?1:0,s.enchantLevel,s.durability,
                s.chargeCount,s.remainingTime,ItemTime.toTimestamp(s.lastUsed),s.bless,s.attrenchantLevel,
                ItemTime.toTimestamp(s.endTime),s._isPackage?1:0,s.bless_level,s.bless_level2,s.item_level,s.town_name,s.specialEnchant};
    }
    static void equal(Object[] got, Object[] expected, String label) {
        for (int i = 0; i < FLAGS.length; i++) {
            if (!Objects.equals(got[i], expected[i]))
                throw new AssertionError(label + " bit=" + i + " wanted=" + expected[i] + " got=" + got[i]);
        }
    }
    static void set(CItem t, int field, Object value) {
        switch (field) {
            case 0 -> t.setItemId((int)value);
            case 1 -> t.setCount((int)value);
            case 2 -> t.setIdentified((int)value != 0);
            case 3 -> t.setEquipped((int)value != 0);
            case 4 -> t.setEnchantLevel((int)value);
            case 5 -> t.set_durability((int)value);
            case 6 -> t.setChargeCount((int)value);
            case 7 -> t.setRemainingTime((int)value);
            case 8 -> t.setLastUsed((Timestamp)value);
            case 9 -> t.setBless((int)value);
            case 10 -> t.setAttrEnchantLevel((int)value);
            case 11 -> t.setEndTime((Timestamp)value);
            case 12 -> t.setPackage((int)value != 0);
            case 13 -> t.set_bless_level((int)value);
            case 14 -> t.set_bless_level2((int)value);
            case 15 -> t.set_item_level((int)value);
            case 16 -> t.setHotel_Town((String)value);
            case 17 -> t.setSpecialEnchant((int)value);
            default -> throw new AssertionError(field);
        }
    }
    static Object other(int i, Object original) {
        return switch (i) {
            case 0 -> 40309;
            case 2, 3, 12 -> 1 - (int)original;
            case 8, 11 -> original == null ? Timestamp.valueOf("2020-02-03 01:02:03.000000123") : null;
            case 16 -> original == null ? "" : null;
            default -> (int)original == 1 ? 2 : 1;
        };
    }
    static void masks() throws Exception {
        check(CWareHouse.loadItemSnapshot(OWNER + 1).isEmpty(), "wrong owner");
        CItem[] loaded = load();
        for (int id = 1; id <= N; id++) {
            CItem t = loaded[id];
            Object[] row = values(id);
            equal(current(t), row, "live");
            for (int i = 0; i < FLAGS.length; i++) {
                set(t, i, other(i, row[i]));
                mask(t, FLAGS[i], "changed");
                set(t, i, row[i]);
                mask(t, 0, "reverted");
            }
            int union = 0;
            for (int i = 0; i < FLAGS.length; i++) {
                set(t, i, other(i, row[i]));
                union |= FLAGS[i];
                mask(t, union, "combined");
            }
            CItem.LastStatus status = t.getLastStatus();
            equal(persisted(status), row, "public view while dirty");
            for (int i = FLAGS.length - 1; i >= 0; i--) {
                set(t, i, row[i]);
                union &= ~FLAGS[i];
                mask(t, union, "combined reversion");
            }
            status.count = 0;
            mask(t, COL_COUNT, "external status change");
            status.updateCount();
            mask(t, 0, "public count update");
            status.town_name = row[16] == null ? "" : null;
            mask(t, COL_HOTEL_TOWN, "external string change");
            status.updateAll();
            mask(t, 0, "public full update");
            check(status == t.getLastStatus(), "public identity");
        }
        System.out.printf("PASS login rows=%d masks=%d changes/reversions=%d combined masks, null/empty, timestamps, pet join, public status%n", N, FLAGS.length, N*FLAGS.length);
    }
    static final int[] EXTRA_FIELDS = {4,5,6,7,9,10,13,14,15,17};
    static Object[] sparseValues(int n) {
        int presence = Math.min(n, 1023);
        Object[] row = {40308, 50000+n, n&1, (n>>>1)&1, -5000-n, 127, 100000+n, -80000-n,
                null, 100+n, 20, null, (n>>>2)&1, -700-n, 120000+n, -1000-n, (n&8)==0 ? "" : null, Integer.MIN_VALUE+n};
        for (int bit = 0; bit < EXTRA_FIELDS.length; bit++) {
            if ((presence & (1<<bit)) == 0) row[EXTRA_FIELDS[bit]] = 0;
        }
        return row;
    }
    static void combinations(Connection con) throws Exception {
        // Every combination of the ten independent integer attributes, then dense adjacent rows.
        final int rows = 1024 + 33;
        try (var ps = con.prepareStatement("insert into character_items(id,char_id," + COLUMNS
                + ") values (?,?" + ",?".repeat(FLAGS.length) + ")")) {
            for (int n = 0; n < rows; n++) {
                ps.setInt(1, 10000+n);
                ps.setInt(2, OWNER + 2);
                Object[] row = sparseValues(n);
                for (int i = 0; i < row.length; i++) ps.setObject(i + 3, row[i]);
                ps.addBatch();
            }
            check(ps.executeBatch().length == rows, "seed combinations");
        }
        var loaded = CWareHouse.loadItemSnapshot(OWNER + 2);
        check(loaded.size() == rows, "combination count");
        for (CItem t : loaded) {
            int n = t.getId() - 10000;
            Object[] expected = sparseValues(n);
            equal(current(t), expected, "combination");
            mask(t, 0, "loaded combination");
            for (int field : EXTRA_FIELDS) {
                set(t, field, other(field, expected[field]));
                mask(t, FLAGS[field], "single integer change");
                set(t, field, expected[field]);
                mask(t, 0, "integer reverted");
            }
            t.setCount(1);
            equal(persisted(t.getLastStatus()), expected, "materialized saved values");
            mask(t, COL_COUNT, "dirty count after materialization");
        }
        System.out.println("PASS 1024 integer attribute combinations and 33 adjacent fully populated rows");
    }
    static void concurrentAck() throws Exception {
        CItem[] items = load();
        CItem.LastStatus[] views = new CItem.LastStatus[N + 1];
        ItemSnapshot[] images = new ItemSnapshot[N + 1];
        for (int id = 1; id <= N; id++) {
            CItem item = items[id];
            item.setCount(200000 + id);
            images[id] = ItemSnapshot.capture(item, OWNER);
            item.setEquipped(!item.isEquipped());
        }
        CyclicBarrier start = new CyclicBarrier(2);
        var reader = new FutureTask<Void>(() -> {
            for (int id = 1; id <= N; id++) {
                start.await(5, TimeUnit.SECONDS);
                views[id] = items[id].getLastStatus();
            }
            return null;
        });
        Thread thread = new Thread(reader, "item-status-test");
        thread.start();
        for (int id = 1; id <= N; id++) {
            start.await(5, TimeUnit.SECONDS);
            images[id].finish(2L);
        }
        reader.get(5, TimeUnit.SECONDS);
        for (int id = 1; id <= N; id++) {
            mask(items[id], COL_EQUIPPED, "concurrent ACK");
            check(views[id] == items[id].getLastStatus() && views[id].count == 200000 + id, "concurrent identity");
        }
        System.out.printf("PASS concurrent public view and count ACK, rows=%d%n",N);
    }
    static void ack() throws Exception {
        CItem[] loaded = load();
        for (int i = 0; i < FLAGS.length; i++) {
            int id = 1 + i;
            CItem t = loaded[id];
            Object[] row = values(id);
            int next = (i + 1) % FLAGS.length;
            Object changed = other(i, row[i]);
            set(t, i, changed);
            set(t, next, other(next, row[next]));
            ItemSnapshot pending = ItemSnapshot.capture(t, OWNER);
            // User reverted one field after capture but before SQL completed.
            set(t, i, row[i]);
            CCachedItem.Save(pending, 1L << i);
            mask(t, FLAGS[i] | FLAGS[next], "partial ACK after reversion");
            set(t, i, changed);
            mask(t, FLAGS[next], "remaining dirty field");
            set(t, next, row[next]);
            mask(t, 0, "ACK baseline");
            row[i] = changed;
            var status = t.getLastStatus();
            equal(persisted(status), row, "partial ACK public state");
            equal(current(load()[id]), row, "partial SQL before full save");
            CCachedItem.Save(ItemSnapshot.capture(t, OWNER), FULL);
            check(status == t.getLastStatus(), "identity after ACK");
            for (int j = id + 1; j <= N; j++) mask(loaded[j], 0, "sibling after ACK");
        }
        CItem[] reread = load();
        for (int id = 1; id <= N; id++) {
            Object[] expected = values(id);
            if (id <= FLAGS.length) expected[id-1] = other(id-1, expected[id-1]);
            equal(current(reread[id]), expected, "readback");
        }
        System.out.println("PASS H2 partial ACK 18/18, reverted in flight, remaining dirty, sibling isolation, full ACK and reload");
    }
    static void fresh() {
        CItem empty = new CItem();
        mask(empty, COL_COUNT | COL_IS_ID, "fresh empty");
        CItem t = new CItem(CObjectDB.GetItem(40308), 12);
        mask(t, COL_COUNT | COL_ITEMID | COL_IS_ID, "fresh");
        var pending = ItemSnapshot.capture(t, OWNER);
        pending.finish(2L);
        mask(t, COL_ITEMID | COL_IS_ID, "fresh partial ACK");
        pending.finish(FULL);
        mask(t, 0, "fresh full ACK");
        var status = t.getLastStatus();
        t.setCount(13);
        status.updateAll();
        mask(t, 0, "fresh public view");
        check(status == t.getLastStatus(), "fresh identity");
        System.out.println("PASS new item defaults, partial and full ACK, mutable public status identity");
    }
    record Sample(CItem survivor, List<WeakReference<CItem>> refs, ItemSnapshot snapshot) {}
    static Sample sample() throws Exception {
        CItem[] rows = load();
        var refs = new ArrayList<WeakReference<CItem>>();
        for (int id = 1; id <= N; id++) if (id != 25) refs.add(new WeakReference<>(rows[id]));
        return new Sample(rows[25], refs, ItemSnapshot.capture(rows[26], OWNER));
    }
    static void retention() throws Exception {
        Sample sample = sample();
        System.gc();
        System.gc();
        long freed = sample.refs().stream().filter(ref -> ref.refersTo(null)).count();
        check(freed == N - 1, "retained siblings " + (N - 1 - freed));
        mask(sample.survivor(), 0, "survivor");
        sample.snapshot().finish(FULL);
        Reference.reachabilityFence(sample);
        System.out.printf("PASS retained one item plus a pending snapshot, released siblings=%d/%d%n", freed, N-1);
    }
    static void run() throws Exception {
        Field poolField = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
        poolField.setAccessible(true);
        check(poolField.get(null) == null, "isolated process required");
        HikariConfig cfg = new HikariConfig();
        cfg.setJdbcUrl("jdbc:h2:mem:itemload;MODE=MySQL;NON_KEYWORDS=COUNT,PACKAGE");
        cfg.setMaximumPoolSize(5);
        try (var pool = new HikariDataSource(cfg); var con = pool.getConnection()) {
            check(con.getMetaData().getURL().startsWith("jdbc:h2:mem:"), "H2 memory only");
            schema(con);
            poolField.set(null, pool);
            Logger log = Logger.getLogger(CacheD.class.getName());
            log.setLevel(Level.OFF);
            CacheD cache = CacheD.getInstance();
            check(cache.drainBeforeOwnerShutdown(5000), "stop unrelated MySQL receipt readiness probe");
            log.setLevel(Level.INFO);
            try {
                fresh();
                masks();
                combinations(con);
                concurrentAck();
                ack();
                retention();
            } finally { check(cache.shutdown(5000), "cache shutdown"); }
        } finally { poolField.set(null, null); }
        System.out.println("PASS isolated H2 via CWareHouse.loadItemSnapshot and CCachedItem.Save");
    }
    public static void main(String[] args) {
        try { run(); } catch (Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
