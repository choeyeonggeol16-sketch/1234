package l1j.server.server.model.network.core.cs.packet;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.storage.cached.CUser;
import l1j.server.server.storage.cached.CUser.CharacterSnapshot;
import l1j.server.server.storage.cached.CTransaction.OutcomeUnknownException;

public final class CharacterPersistenceRegression {
    private static final int ID = 118734;
    private static final String NAME = "PersistenceFixture";
    private static final String SOURCE = "storage-old", TARGET = "storage-new";
    private static final AtomicBoolean LOSE_COMMIT = new AtomicBoolean();
    private static final List<String> TABLES = List.of("accounts", "characters", "character_items",
            "character_warehouse", "clan_warehouse", "character_elf_warehouse", "character_special_warehouse",
            "character_supplementary_service", "character_quests", "character_level_gifts", "mapids",
            "character_slot_items", "character_skills", "character_teleport", "character_buddys",
            "character_buff", "character_config", "passive_user_info", "board_auction", "character_pending_credits",
            "tb_kda");

    public static void main(String[] args) throws Exception {
        final String mode = args.length > 3 ? args[3] : "normal";
        Config.CACHE_MAP_FILES = true;
        Config.TIME_ZONE = "UTC";
        final String schema = "rkern_lifecycle_" + UUID.randomUUID().toString().replace("-", "");
        try (var admin = DriverManager.getConnection(args[0], args[1], "");
             var ddl = admin.createStatement()) {
            ddl.execute("CREATE DATABASE " + schema);
            try {
                for (String table : TABLES) ddl.execute("CREATE TABLE " + schema + "." + table
                        + " LIKE `" + args[2] + "`." + table);
                admin.setCatalog(schema);
                ddl.execute("INSERT INTO accounts (login,charslot,gamepassword) VALUES ('" + SOURCE
                        + "',0,0),('" + TARGET + "',0,0)");
                var config = new HikariConfig();
                config.setJdbcUrl(args[0]);
                config.setUsername(args[1]);
                config.setCatalog(schema);
                config.setMaximumPoolSize(5);
                try (var pool = new HikariDataSource(config) {
                    @Override public Connection getConnection() throws SQLException {
                        final var actual = super.getConnection();
                        return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(),
                                new Class<?>[]{Connection.class}, (proxy, method, argv) -> {
                                    try {
                                        final var value = method.invoke(actual, argv);
                                        if ((method.getName().equals("commit") || method.getName().equals("setAutoCommit")
                                                && Boolean.TRUE.equals(argv[0])) && LOSE_COMMIT.compareAndSet(true, false))
                                            throw new SQLException("Fixture lost COMMIT response", "08S01");
                                        return value;
                                    } catch (InvocationTargetException failure) {
                                        throw failure.getCause();
                                    }
                                });
                    }
                }) {
                    final var factory = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
                    factory.setAccessible(true);
                    factory.set(null, pool);
                    try {
                        exercise(admin, mode);
                    } finally {
                        boolean expectedDrain = !mode.equals("account-unknown") && !mode.equals("create-unknown")
                                && !mode.equals("slot-unknown");
                        check(CacheD.getInstance().shutdown(expectedDrain ? 5000 : 100) == expectedDrain,
                                "shutdown reflects open or quarantined lanes");
                        factory.set(null, null);
                    }
                }
            } finally {
                ddl.execute("DROP DATABASE " + schema);
            }
        }
        System.out.println("PASS character persistence " + mode);
    }

    private static void exercise(Connection admin, String mode) throws Exception {
        final var cache = CacheD.getInstance();
        final var users = CUserDb.getInstance();
        check(cache.flushAll(5000), "storage schema ready");
        final var pc = new L1PcInstance();
        pc.setId(ID);
        pc.setName(NAME);
        pc.setAccountName(SOURCE);
        pc.setClassId(734);
        pc.setType(3);
        pc.setLevel(56);
        pc.setHighLevel(56);
        pc.setExp(ExpTable.getExpByLevel(56));
        pc.setX(33088);
        pc.setY(33397);
        pc.setMap((short) 4);
        pc.setTitle("create");
        pc.setClanname("");
        pc.setClanMemberNotes("");
        pc.setKarma(321);
        pc.setCurrentHp(31);
        pc.setCurrentMp(9);

        fails(create(pc, true), "starter item rollback propagated");
        check(cache.flushAll(5000) && rows(admin, "characters", "objid=" + ID) == 0
                && rows(admin, "character_items", "char_id=" + ID) == 0
                && users.GetCharNameById(ID) == null, "no identity or items after rollback");
        if (mode.equals("create-unknown")) {
            LOSE_COMMIT.set(true);
            fails(create(pc, false), "unknown create reported");
            check(rows(admin, "characters", "objid=" + ID) == 1
                    && rows(admin, "character_items", "char_id=" + ID) == 1
                    && users.GetCharNameById(ID) == null
                    && !cache.flushDbOwner(CacheD.accountOrderKey(SOURCE), 5000),
                    "no identity or retry after unconfirmed creation");
            return;
        }
        create(pc, false).get(5, TimeUnit.SECONDS);
        check(cache.flushAll(5000) && rows(admin, "character_items", "char_id=" + ID) == 1
                && users.GetCharNameById(ID).getAccountName().equals(SOURCE), "identity and starter item committed");

        try (var sql = admin.createStatement()) {
            sql.execute("RENAME TABLE characters TO unavailable_characters");
            try {
                users.GetUser(NAME);
                throw new AssertionError("read outage reported as a missing character");
            } catch (SQLException expected) { }
            finally { sql.execute("RENAME TABLE unavailable_characters TO characters"); }
        }
        final var original = users.GetUser(NAME);
        check(original.getLevel() == 56 && original.getX() == 33088 && original.getY() == 33397
                && original.getKarma() == 321 && original.getFishingShopBuyTime_1() == 0, "created base fields reload");
        original.setCacheDSessionEpoch(cache.registerLoadedCharacterSession(SOURCE, NAME, ID));
        fails(users.ChangeAccount(ID, SOURCE, TARGET), "active actor account change rejected");
        original.setTitle("initial save");
        original.setKarma(654);
        check(CDB.SendSaveCharacterInfo(original) && cache.flushCharacter(NAME, 5000), "normal save confirmed");
        final var current = users.GetUser(NAME);
        check(current.getTitle().equals("initial save") && current.getKarma() == 654
                && current.getExp() == original.getExp(), "character changes reload");

        current.setCacheDSessionEpoch(cache.registerLoadedCharacterSession(SOURCE, NAME, ID));
        try {
            CDB.SendSaveCharacterInfo(original);
            throw new AssertionError("old epoch saved");
        } catch (RejectedExecutionException expected) { }
        original.addSlotItem(0, 404, false);
        check(!CDB.SaveCharacterSlotInfo(original), "old epoch slot save rejected");
        current.addSlotItem(0, 101, false);
        current.addSlotItem(1, 202, false);
        check(CDB.SaveCharacterSlotInfo(current) && cache.flushDbOwner(ID, 5000), "slot save committed");
        check(java.util.Arrays.equals(CUser.LoadSlots(ID), new int[]{0, 101, 1, 202}), "slot IDs reload");

        try (var sql = admin.createStatement()) {
            sql.execute("CREATE TRIGGER slot_failure BEFORE INSERT ON character_slot_items FOR EACH ROW "
                    + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture rejected slot insert'");
            try {
                CUser.SaveSlots(ID, new int[]{303}, 1);
                throw new AssertionError("slot replacement unexpectedly committed");
            } catch (SQLException expected) {
                check(java.util.Arrays.equals(CUser.LoadSlots(ID), new int[]{0, 101, 1, 202}),
                        "slot insertion failure rolls back the preceding deletes");
            } finally {
                sql.execute("DROP TRIGGER slot_failure");
            }
        }
        if (mode.equals("slot-unknown")) {
            current.clearSlotChange();
            current.addSlotItem(1, 303, false);
            LOSE_COMMIT.set(true);
            check(CDB.SaveCharacterSlotInfo(current) && !cache.flushDbOwner(ID, 5000),
                    "unknown slot commit keeps the owner lane fenced");
            check(cache.isOwnerPersistenceQuarantined(ID) && !LOSE_COMMIT.get()
                    && java.util.Arrays.equals(CUser.LoadSlots(ID), new int[]{1, 303}),
                    "lost slot acknowledgement leaves one committed replacement");
            return;
        }
        if (mode.equals("rename-reconnect")) {
            renamedLoginWhileReadIsStillFinishing(admin, cache, users, current.getCacheDSessionEpoch());
            return;
        }
        cache.requestCharacterItemOwnerRelease(ID, current.getCacheDSessionEpoch());
        fails(users.ChangeAccount(ID, SOURCE, "missing"), "failed account change reported");
        check(cache.flushAll(5000) && users.GetUser(NAME).getAccountName().equals(SOURCE)
                && users.GetCharNameById(ID).getAccountName().equals(SOURCE), "failed change preserves identity");
        if (mode.equals("account-unknown")) {
            LOSE_COMMIT.set(true);
            fails(users.ChangeAccount(ID, SOURCE, TARGET), "unknown account move reported");
            check(rows(admin, "characters", "objid=" + ID + " AND account_name='" + TARGET + "'") == 1
                    && users.GetCharNameById(ID).getAccountName().equals(SOURCE)
                    && !cache.flushDbOwner(ID, 5000), "unconfirmed transfer keeps previous index and blocks owner");
            return;
        }
        users.ChangeAccount(ID, SOURCE, TARGET).get(5, TimeUnit.SECONDS);
        check(users.GetUser(NAME).getAccountName().equals(TARGET)
                && users.GetCharNameById(ID).getAccountName().equals(TARGET), "committed transfer publishes both views");
        try {
            cache.registerLoadedCharacterSession(SOURCE, NAME, ID);
            throw new AssertionError("old-account login published after moving the character");
        } catch (RejectedExecutionException expected) { }

        try (var sql = admin.createStatement()) {
            sql.execute("INSERT INTO character_pending_credits (credit_id,char_id,amount,reason) VALUES ('"
                    + UUID.randomUUID() + "'," + ID + ",15,'fixture')");
            try {
                CDB.RequestDeleteCharacter(TARGET, NAME);
                throw new AssertionError("character with outstanding credit deleted");
            } catch (SQLException expected) {
                check(expected.getMessage().contains("pending credits"), "credit guard");
            }
            check(rows(admin, "character_items", "char_id=" + ID) == 1
                    && users.GetCharNameById(ID) != null, "failed deletion leaves ownership intact");
            sql.execute("DELETE FROM character_pending_credits WHERE char_id=" + ID);
        }
        if (mode.equals("delete-unknown")) {
            LOSE_COMMIT.set(true);
            try {
                CDB.RequestDeleteCharacter(TARGET, NAME);
                throw new AssertionError("unconfirmed deletion acknowledged");
            } catch (OutcomeUnknownException expected) { }
            check(rows(admin, "characters", "objid=" + ID) == 0 && users.GetCharNameById(ID) != null,
                    "ambiguous deletion leaves index pending reconciliation");
            try {
                cache.registerLoadedCharacterSession(TARGET, NAME, ID);
                throw new AssertionError("unconfirmed deletion reopened the owner");
            } catch (RejectedExecutionException expected) { }
            return;
        }
        CDB.RequestDeleteCharacter(TARGET, NAME);
        check(users.GetUser(NAME) == null && users.GetCharNameById(ID) == null
                && rows(admin, "character_items", "char_id=" + ID) == 0
                && CUser.LoadSlots(ID).length == 0, "committed deletion removes identity, items and slots");
        try {
            cache.saveCharacter(new CharacterSnapshot(current));
            throw new AssertionError("deleted character accepted an old snapshot");
        } catch (RejectedExecutionException expected) { }
    }

    private static void renamedLoginWhileReadIsStillFinishing(Connection admin, CacheD cache,
            CUserDb users, long previousEpoch) throws Exception {
        final String name = "PersistenceRenamed";
        admin.setAutoCommit(false);
        try {
            users.RenameCharacter(admin, ID, NAME, name);
            admin.commit();
            users.publishIdentity(ID, name, SOURCE);
        } finally { admin.setAutoCommit(true); }
        final var entered = new CountDownLatch(1);
        final var returnRead = new CountDownLatch(1);
        cache.submitDbJobOrdered(ID, () -> {
            entered.countDown();
            try {
                if (!returnRead.await(5, TimeUnit.SECONDS)) throw new AssertionError("finish queued login");
            } catch (InterruptedException failure) {
                Thread.currentThread().interrupt();
            }
        });
        try {
            check(entered.await(5, TimeUnit.SECONDS), "login SQL job holds the last owner lane");
            cache.requestCharacterItemOwnerRelease(ID, previousEpoch);
            final long epoch = cache.registerLoadedCharacterSession(SOURCE, name, ID);
            check(epoch != previousEpoch && users.GetCharName(NAME) == null, "renamed actor gets a new epoch");
            cache.requestCharacterItemOwnerRelease(ID, epoch);
        } finally {
            returnRead.countDown();
        }
    }

    private static CompletableFuture<Void> create(L1PcInstance pc, boolean rollback) {
        final CompletableFuture<Void> result = new CompletableFuture<>();
        CDB.RequestCreateCharacter(pc, con -> {
            try (var add = con.prepareStatement("INSERT INTO character_items (id,item_id,char_id,item_name,count) VALUES (91,40308,?,'fixture',8)")) {
                add.setInt(1, ID);
                add.executeUpdate();
            }
            if (rollback) throw new SQLException("fixture creation rollback");
        }, result::completeExceptionally, move -> {
            CUserDb.getInstance().registerCreatedCharacter(pc);
            move.finishOwnerApply(null, failure -> {
                if (failure == null) result.complete(null);
                else result.completeExceptionally(failure);
            });
        });
        return result;
    }

    private static void fails(CompletableFuture<Void> result, String label) throws Exception {
        try {
            result.get(5, TimeUnit.SECONDS);
            throw new AssertionError(label);
        } catch (ExecutionException expected) { }
    }

    private static int rows(Connection con, String table, String condition) throws SQLException {
        try (var sql = con.createStatement(); var rows = sql.executeQuery(
                "SELECT COUNT(*) FROM " + table + " WHERE " + condition)) {
            if (!rows.next()) throw new AssertionError(table);
            return rows.getInt(1);
        }
    }

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }
}
