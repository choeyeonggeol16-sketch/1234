import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.LongAdder;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.storage.cached.CUser;

/**
 * Run on an isolated MySQL or MariaDB server with the current Net schema.
 * Arguments: JDBC server URL, DB user, reference schema name.
 */
public final class CharacterPersistenceStressRegression {
    private static final int COUNT = 1000;
    private static final int FIRST_ID = 550000;
    private static final String[] TABLES = {"characters", "character_items", "character_slot_items",
            "character_warehouse", "clan_warehouse", "character_elf_warehouse", "character_special_warehouse",
            "character_supplementary_service", "character_quests", "character_level_gifts", "mapids"};
    private static final LongAdder WRITES = new LongAdder();
    private static final int BASE_EXP = ExpTable.getExpByLevel(56);
    private static int checked;

    public static void main(String[] args) throws Exception {
        Config.CACHE_MAP_FILES = true;
        Config.TIME_ZONE = "UTC";
        if (args.length != 3 || !args[2].matches("[A-Za-z0-9_]+"))
            throw new IllegalArgumentException("Expected isolated JDBC URL, user and reference schema");
        String password = System.getenv().getOrDefault("RKERN_STORAGE_TEST_PASSWORD", "");
        String schema = "rkern_10k_" + UUID.randomUUID().toString().replace("-", "");
        try (var admin = DriverManager.getConnection(args[0], args[1], password); var ddl = admin.createStatement()) {
            ddl.execute("CREATE DATABASE " + schema);
            try {
                for (var table : TABLES) ddl.execute("CREATE TABLE " + schema + "." + table + " LIKE `" + args[2] + "`." + table);
                admin.setCatalog(schema);
                seed(admin);
                var config = new HikariConfig();
                config.setJdbcUrl(args[0]);
                config.setUsername(args[1]);
                config.setPassword(password);
                config.setCatalog(schema);
                config.setMaximumPoolSize(8);
                try (var pool = new HikariDataSource(config) {
                    @Override public Connection getConnection() throws SQLException {
                        final var connection = super.getConnection();
                        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{Connection.class},
                                (proxy, method, arguments) -> {
                                    var value = invoke(connection, method, arguments);
                                    if (!method.getName().equals("prepareStatement") || !(arguments[0] instanceof String sql)
                                            || !sql.startsWith("UPDATE characters SET level=")) return value;
                                    return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                                            (statement, call, params) -> {
                                                var response = invoke(value, call, params);
                                                if (call.getName().equals("executeUpdate")) WRITES.increment();
                                                return response;
                                            });
                                });
                    }
                }) {
                    var field = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
                    field.setAccessible(true);
                    field.set(null, pool);
                    var cache = CacheD.getInstance();
                    try { exercise(admin, cache); }
                    finally {
                        check(cache.shutdown(6000), "CacheD shutdown");
                        field.set(null, null);
                    }
                }
            } finally { ddl.execute("DROP DATABASE " + schema); }
        }
        check(checked == 10000, "exactly 10,000 cases");
        System.out.println("PASS 10000/10000 storage cases, actual writes=" + WRITES.sum() + ", pending=0");
    }

    private static void seed(Connection admin) throws SQLException {
        try (var row = admin.prepareStatement(
                "INSERT INTO characters(account_name,objid,char_name,Clanname,notes,ReturnStat,level,HighLevel,Exp,Type,Class)"
                + " VALUES (?, ?, ?, '', '', 0, 56, 56, ?, 3, 734)")) {
            for (int i = 0; i < COUNT; i++) {
                row.setString(1, "acct" + i);
                row.setInt(2, FIRST_ID + i);
                row.setString(3, "Load" + i);
                row.setInt(4, BASE_EXP);
                row.addBatch();
            }
            row.executeBatch();
        }
    }

    private static void exercise(Connection admin, CacheD cache) throws Exception {
        check(cache.flushAll(6000), "schema ready");
        long initialDeadlocks = deadlocks(admin);
        L1WorldMap.getInstance().addMap(new L1V1Map(4, new byte[20][20], 33084, 33394,
                false, true, true, true, true, true, true, true, true, true, true, false));
        var users = CUserDb.getInstance();
        users.loadAllCharName();
        var actors = new L1PcInstance[COUNT];
        var stale = new L1PcInstance[COUNT];
        for (int i = 0; i < COUNT; i++) {
            actors[i] = users.GetUser("Load" + i);
            register(cache, actors[i]);
        }
        for (int round = 1; round <= 4; round++) {
            long writes = WRITES.sum();
            for (int i = 0; i < COUNT; i++) {
                apply(actors[i], round, i);
                check(CDB.SendSaveCharacterInfo(actors[i]), "changed snapshot accepted");
            }
            check(cache.flushAll(20000) && WRITES.sum() - writes == COUNT, "exactly one write per changed snapshot");
            try (var sql = admin.createStatement(); var rows = sql.executeQuery(
                    "SELECT objid,Title,Exp,Karma,LocX,LocY,MapID FROM characters ORDER BY objid")) {
                for (int i = 0; i < COUNT; i++) {
                    check(rows.next(), "character row " + i);
                    check(rows.getInt(1) == FIRST_ID + i
                            && rows.getString(2).equals(title(round, i))
                            && rows.getInt(3) == BASE_EXP + round * 1000 + i
                            && rows.getInt(4) == round * 1000 + i
                            && rows.getInt(5) == 33087 + i % 4 && rows.getInt(6) == 33396 + round
                            && rows.getInt(7) == 4, "durable changed fields " + round + "/" + i);
                    checked++;
                }
                check(!rows.next(), "no unexpected character rows");
            }
            if (round == 2 || round == 4) {
                for (var pc : actors) check(CDB.SendSaveCharacterInfo(pc), "unchanged snapshot accepted");
                check(cache.flushAll(6000) && WRITES.sum() - writes == COUNT, "unchanged snapshots performed zero writes");
                checked += COUNT;
            }
        }
        System.out.println("PASS 4000 confirmed writes with full row comparisons and 2000 unchanged saves with zero additional SQL");

        for (int i = 0; i < COUNT; i++) {
            stale[i] = actors[i];
            cache.requestCharacterItemOwnerRelease(stale[i].getId(), stale[i].getCacheDSessionEpoch());
            final var current = users.GetUser(stale[i].getName());
            check(current != stale[i] && current.getTitle().equals(title(4, i))
                    && current.getExp() == BASE_EXP + 4000 + i && current.getKarma() == 4000 + i
                    && current.getX() == 33087 + i % 4 && current.getY() == 33400,
                    "reload preserved final durable fields");
            register(cache, current);
            actors[i] = current;
            checked++;
        }
        long beforeStale = WRITES.sum();
        for (int i = 0; i < COUNT; i++) {
            stale[i].setTitle("Superseded");
            try {
                CDB.SendSaveCharacterInfo(stale[i]);
                throw new AssertionError("old session save took effect");
            } catch (RejectedExecutionException expected) { checked++; }
            stale[i].addSlotItem(0, 999, false);
            check(!CDB.SaveCharacterSlotInfo(stale[i]), "stale slot request refused");
            checked++;
        }
        check(cache.flushAll(8000) && WRITES.sum() == beforeStale, "no SQL from stale sessions");
        try (var sql = admin.createStatement(); var count = sql.executeQuery("SELECT COUNT(*) FROM character_slot_items")) {
            check(count.next() && count.getInt(1) == 0, "stale slot rows absent before valid slot saves");
        }

        for (int i = 0; i < COUNT; i++) {
            actors[i].addSlotItem(0, 1000000 + i, false);
            actors[i].addSlotItem(1, 2000000 + i, false);
            check(CDB.SaveCharacterSlotInfo(actors[i]), "new session slot request queued");
        }
        check(cache.flushAll(20000), "slots committed");
        for (int i = 0; i < COUNT; i++) {
            check(Arrays.equals(CUser.LoadSlots(FIRST_ID + i), new int[]{0, 1000000 + i, 1, 2000000 + i}),
                    "exact slots loaded for " + i);
            checked++;
        }
        System.out.println("PASS 1000 reconnects, 2000 stale save refusals and 1000 slot saves with exact DB reload");
        replaceAndClearSlots(admin, cache, actors);
        long addedDeadlocks = deadlocks(admin) - initialDeadlocks;
        check(addedDeadlocks == 0, "concurrent slot writes caused " + addedDeadlocks + " deadlocks");
        System.out.println("PASS 1000 slot replacements and 1000 clears, InnoDB deadlocks=" + addedDeadlocks);
        check(cache.pendingCharacters() == 0 && cache.pendingDbJobs() == 0 && cache.pendingItems() == 0,
                "CacheD queue drained");
    }

    private static void replaceAndClearSlots(Connection admin, CacheD cache, L1PcInstance[] actors)
            throws SQLException {
        try (var sql = admin.createStatement()) {
            sql.executeUpdate("INSERT INTO character_slot_items (item_objid,char_id,slot_number)"
                    + " SELECT objid,objid,2 FROM characters");
        }
        for (int i = 0; i < actors.length; i++) {
            actors[i].clearSlotChange();
            actors[i].addSlotItem(1, 3000000 + i, false);
            check(CDB.SaveCharacterSlotInfo(actors[i]), "slot replacement accepted");
        }
        check(cache.flushAll(20000), "replacement writes drained");
        try (var sql = admin.createStatement(); var row = sql.executeQuery("SELECT COUNT(*) FROM character_slot_items")) {
            check(row.next() && row.getInt(1) == actors.length, "old and legacy slots removed");
        }
        for (int i = 0; i < actors.length; i++) {
            check(Arrays.equals(CUser.LoadSlots(actors[i].getId()), new int[]{1, 3000000 + i}), "replacement reloaded");
            actors[i].clearSlotChange();
            check(CDB.SaveCharacterSlotInfo(actors[i]), "empty slot snapshot accepted");
        }
        check(cache.flushAll(20000), "empty slot saves drained");
        for (var pc : actors) {
            check(CUser.LoadSlots(pc.getId()).length == 0, "cleared slots reloaded");
            cache.requestCharacterItemOwnerRelease(pc.getId(), pc.getCacheDSessionEpoch());
        }
    }

    private static long deadlocks(Connection con) throws SQLException {
        try (var query = con.createStatement()) {
            try (var rows = query.executeQuery("SHOW GLOBAL STATUS LIKE 'Innodb_deadlocks'")) {
                if (rows.next()) return rows.getLong(2);
            }
            try (var rows = query.executeQuery(
                    "SELECT `COUNT` FROM information_schema.INNODB_METRICS WHERE NAME='lock_deadlocks'")) {
                if (!rows.next()) throw new SQLException("Missing InnoDB deadlock counter");
                return rows.getLong(1);
            }
        }
    }

    private static void apply(L1PcInstance pc, int round, int i) {
        pc.setTitle(title(round, i));
        pc.setExp(BASE_EXP + round * 1000 + i);
        pc.setKarma(round * 1000 + i);
        pc.setX(33087 + i % 4);
        pc.setY(33396 + round);
        pc.setMap((short) 4);
    }

    private static String title(int round, int i) { return "Round" + round + "Player" + i; }

    private static void register(CacheD cache, L1PcInstance pc) {
        pc.setCacheDSessionEpoch(cache.registerLoadedCharacterSession(pc.getAccountName(), pc.getName(), pc.getId()));
    }

    private static Object invoke(Object target, Method method, Object[] args) throws Throwable {
        try { return method.invoke(target, args); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }

    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
