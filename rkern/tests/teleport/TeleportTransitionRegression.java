import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Proxy;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.Charset;
import java.sql.Connection;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.ActionCodes;
import l1j.server.server.Opcodes;
import l1j.server.server.appcenter.AppCenterService;
import l1j.server.server.datatables.ClanBuffTable;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Clan;
import l1j.server.server.model.L1ExcludingList;
import l1j.server.server.model.Instance.L1BoardInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.TileOccupancy.TileOccupancy;
import l1j.server.server.model.character.animation.NpcSpeedData;
import l1j.server.server.model.character.post.PostUtil;
import l1j.server.server.model.character.companion.basic.huntingground.CompanionHuntingGround;
import l1j.server.server.model.character.fishing.CFishingDB;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.character.companion.basic.buff.CompanionBuffInfo;
import l1j.server.server.model.character.companion.basic.category.CompanionCategoryInfo;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.character.companion.basic.friendship.CompanionFriendShipBonus;
import l1j.server.server.model.character.companion.basic.potion.CompanionPotionInfo;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.teleport.CCharacterTeleport;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.item.function.L1HealingPotion;
import l1j.server.server.model.item.function.TeleportItemPayment;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.event.CFieldCycle;
import l1j.server.server.model.world.event.TimePeriodInfo;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.config.CIOConfig;
import l1j.server.server.model.network.safe.CPacketFilter;
import l1j.server.server.model.network.core.connection.CIOBufferPool;
import l1j.server.server.model.network.core.connection.CIOServer;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.cs.packet.CS_BoardDelete;
import l1j.server.server.model.network.core.cs.packet.CS_BoardList;
import l1j.server.server.model.network.core.cs.packet.CS_BoardRead;
import l1j.server.server.model.network.core.cs.packet.CS_BoardWrite;
import l1j.server.server.model.network.core.cs.packet.CS_Door;
import l1j.server.server.model.network.core.cs.packet.CS_ItemUse;
import l1j.server.server.model.network.core.cs.packet.CS_Mail;
import l1j.server.server.model.network.core.cs.packet.CS_Throw;
import l1j.server.server.model.network.core.session.CSessionLifecycle;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.door.CDoorDB;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.world.trap.CWorldTrapDB;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_MAP_ID;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.mysql.MySqlCharactersItemStorage;
import l1j.server.server.templates.L1EtcItem;
import l1j.server.server.templates.L1Npc;

/** Fresh Net.sql, real CIO owners and three encrypted loopback clients. */
public final class TeleportTransitionRegression {
    private static final int X = 33000, Y = 33000, HOME = 4, DESTINATION = 7, CLAN = 880777;
    private static final int SCROLL_MAP = 63, SCROLL = 3000354, SCROLL_OBJECT = 91_220_101;
    private static final int ADENA = 40308, ADENA_FIRST = 91_220_102, ADENA_SECOND = 91_220_103;
    private static final int REUSE_FIRST = 91_220_104, REUSE_SECOND = 91_220_105, REUSE_GROUP = 5;
    private static final int POTION_OBJECT = 91_220_106, CLOAK_OBJECT = 91_220_107;
    private final CWorld world = CWorld.getInstance();
    private final CIOThreadCallback cio = CIOThreadCallback.getInstance();
    private final CNPCServer npcs = CNPCServer.getInstance();
    private final CioSyntheticPopulation population = new CioSyntheticPopulation(3);
    private final TileOccupancy occupancy = TileOccupancy.getInstance();
    private final ReceiptPool db;

    private TeleportTransitionRegression(ReceiptPool db) { this.db = db; }

    public static void main(String[] args) throws Exception {
        if (args.length < 1 || args.length > 2
                || (args.length == 2 && !List.of("door-post", "community", "community-restart", "community-deep", "trap-fishing-block").contains(args[1])))
            throw new IllegalArgumentException("Expected isolated Net.sql JDBC URL and optional door-post, community, community-restart community-deep or trap-fishing-block mode");
        Config.TIME_ZONE = "Asia/Seoul";
        Config.CACHE_MAP_FILES = true;
        Config.PC_RECOGNIZE_RANGE = 20;
        Config.MAX_ONLINE_USERS = 16;
        Config.AUTOSAVE_INTERVAL = Config.AUTOSAVE_INTERVAL_INVENTORY = 0;
        var config = new HikariConfig();
        config.setJdbcUrl(args[0]);
        config.setUsername("root");
        config.setMaximumPoolSize(5);
        try (var db = new ReceiptPool(config)) {
            var field = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            field.setAccessible(true);
            field.set(null, db);
            try { new TeleportTransitionRegression(db).run(args.length == 2 ? args[1] : "teleport"); }
            finally { field.set(null, null); }
        }
    }

    private void run(String mode) throws Exception {
        if (mode.equals("community-deep")) CPacketFilter.getInstance().load();
        final var home = installMap(HOME);
        final var destination = installMap(DESTINATION);
        try (var con = db.getConnection(); var stmt = con.createStatement()) {
            stmt.executeUpdate("DELETE FROM clan_bless_buff WHERE number=" + CLAN);
            stmt.executeUpdate("INSERT INTO clan_bless_buff(number,buff_id,map_name,buff_map_list) VALUES("
                    + CLAN + "," + CLAN + ",'test',' 7, invalid, 0 ')");
        }
        ClanBuffTable.reload();
        CompanionCategoryInfo.do_load();
        CompanionClassInfo.do_load();
        CompanionFriendShipBonus.do_load();
        CompanionBuffInfo.do_load();
        CompanionPotionInfo.do_load();
        check(ClanBuffTable.isClanBuffMap(CLAN, 0) && ClanBuffTable.isClanBuffMap(CLAN, DESTINATION)
                && !ClanBuffTable.isClanBuffMap(CLAN, HOME), "parsed clan map index");
        NpcSpeedData.do_load();
        var clan = new L1Clan();
        clan.setClanId(CLAN);
        clan.setClanName("Teleport test");
        clan.setEinhasadBlessBuff(CLAN);
        world.storeClan(clan);
        if (mode.equals("teleport")) crowdedLanding(home, installMap(88));

        var addr = new InetSocketAddress("127.0.0.1", 0);
        var config = new CIOConfig(addr);
        config.packetExecutorShardCount = 2;
        config.usePreLoginTimeout = false;
        CIOConfig.NETWORK_CLIENT_PERMISSION = 8;
        int shards = cio.bindNetworkIngress(config);
        var cache = CacheD.getInstance();
        npcs.start();
        try (var server = new CIOServer(addr, 16, shards, 16, new CIOBufferPool(32, 64, 32, 32, shards), cio, config);
             var player = new Peer(server.localAddress()); var oldViewer = new Peer(server.localAddress());
             var newViewer = new Peer(server.localAddress())) {
            var pc = bind(server, player, 0, home, X, Y);
            var old = bind(server, oldViewer, 1, home, X + 1, Y);
            var next = bind(server, newViewer, 2, destination, X + 1, Y);
            population.assertReady(server);
            on(pc, () -> {
                pc.setClanid(CLAN);
                pc.resumeGroundSight();
            });
            await(() -> pc.getCreatureController().actor() == pc, "CIO character registration");
            if (mode.equals("door-post")) {
                doorCases(pc, home);
                doorTimerStress(home);
                chestRace(pc, old, home);
                postCases(pc, old, next, oldViewer, clan);
                postRaces(server, pc, old, next, oldViewer, home);
            } else if (mode.equals("trap-fishing-block")) {
                trapReloadCases(pc);
                fishingCases(pc);
            } else if (mode.equals("community")) {
                communityCases(server, pc, old, next, player, newViewer, home);
            } else if (mode.equals("community-restart")) {
                communityRestart(pc, player, home);
            } else if (mode.equals("community-deep")) {
                communityDeep(server, pc, player, home);
            } else {
                actionCases(pc, old, next, player, oldViewer, newViewer, home, destination);
                itemPaymentCases(pc, player, home);
                itemReuseCases(pc, old);
                potionAndCloakCases(pc);
                fieldCloseReloadCase(pc, old, player, home, destination);
                reconnectCase(server, pc, player, home);
            }
            player.close();
            oldViewer.close();
            newViewer.close();
            server.close();
            CSessionLifecycle.stopAccepting();
            check(CSessionLifecycle.awaitDrained(7, TimeUnit.SECONDS) && cache.flushAll(5_000), "socket cleanup");
            population.assertDrained(server);
        } finally {
            CEventManager.getInstance().Stop();
            if (mode.equals("trap-fishing-block")) CWorldWork.stopAccepting();
            world.removeClan(clan);
            npcs.shutdown();
            CSessionLifecycle.stopAccepting();
            boolean drained = cache.drainBeforeOwnerShutdown(5_000);
            cio.shutdown();
            check(cio.awaitTermination(5, TimeUnit.SECONDS) && drained && cache.shutdown(5_000), "runtime shutdown");
        }
        System.out.println(switch (mode) {
            case "trap-fishing-block" -> "PASS stock trap reload, rollback, same-generation cooldown, fishing casts and receipt replay";
            case "door-post" -> "PASS door reload, collision, timers and key receipt; mail wire, cache, limits and atomic receipts";
            case "community" -> "PASS community storage, permissions, wire, admission and session lifecycle";
            case "community-restart" -> "PASS community article number persists across server restart";
            case "community-deep" -> "PASS community encrypted requests, wire edges, DB failures, special views, AppCenter and reconnect";
            default -> "PASS teleport wire order, old/new viewers, same/cross-map occupancy, buff, followers and refusal";
        });
    }

    private void trapReloadCases(L1PcInstance pc) throws Exception {
        var worldMap = L1WorldMap.getInstance();
        try (var con = db.getConnection(); var statement = con.createStatement();
                var rows = statement.executeQuery("SELECT mapid,startX,endX,startY,endY FROM mapids WHERE mapid IN "
                        + "(SELECT mapId FROM spawnlist_trap) OR mapid IN "
                        + "(SELECT teleportMapId FROM trap WHERE type='L1TeleportTrap')")) {
            while (rows.next()) {
                final int mapId = rows.getInt(1), x = rows.getInt(2), y = rows.getInt(4);
                byte[][] tiles = new byte[rows.getInt(3) - x + 1][rows.getInt(5) - y + 1];
                for (byte[] row : tiles) Arrays.fill(row, (byte) 3);
                worldMap.addMap(new L1V1Map(mapId, tiles, x, y,
                        false, true, true, true, true, true, true, true, true, true, true, false));
            }
        }
        execute("INSERT INTO spawnlist_trap(id,trapId,mapId,locX,locY,count,span) VALUES(900000,1,4,"
                + X + "," + Y + ",1,60000)");
        try {
            check(CWorldTrapDB.Reload(), "all stock trap definitions and placements plus fixture load");
            final var traps = CWorldTrapDB.getInstance();
            final var trap = world.getClusterGrid().findArmedTrapAt(pc.getMap(), X, Y);
            check(trap != null && trap.isEnable(), "fixture trap on the player's tile");
            on(pc, () -> {
                pc.setMaxHp(100);
                pc.setCurrentHp(100);
                traps.onPlayerMoved(pc);
            });
            final int hp = pc.getCurrentHp();
            check(!trap.isEnable() && hp < 100, "existing damage effect applied once");
            on(pc, () -> traps.onPlayerMoved(pc));
            check(pc.getCurrentHp() == hp, "cooldown blocks immediate duplicate effect");
            check(CWorldTrapDB.Reload() && CWorldTrapDB.getInstance() == traps && !trap.isEnable(),
                    "unchanged SQL preserves trap identity and its cooldown");

            execute("UPDATE trap SET type='UnknownFixtureTrap' WHERE id=1");
            check(!CWorldTrapDB.Reload() && CWorldTrapDB.getInstance() == traps && !trap.isEnable(),
                    "invalid definition preserves old generation");
            execute("UPDATE trap SET type='L1DamageTrap' WHERE id=1");
            execute("UPDATE spawnlist_trap SET trapId=999999 WHERE id=900000");
            check(!CWorldTrapDB.Reload() && CWorldTrapDB.getInstance() == traps, "orphan placement rejects entire reload");
            execute("UPDATE spawnlist_trap SET trapId=1 WHERE id=900000");
            execute("RENAME TABLE spawnlist_trap TO fixture_trap_spawns");
            try {
                check(!CWorldTrapDB.Reload() && CWorldTrapDB.getInstance() == traps, "SQL error keeps old traps");
            } finally { execute("RENAME TABLE fixture_trap_spawns TO spawnlist_trap"); }

            execute("UPDATE spawnlist_trap SET locX=" + (X + 4) + " WHERE id=900000");
            check(CWorldTrapDB.Reload() && CWorldTrapDB.getInstance() != traps && !trap.isPublishedIn(pc.getMap()),
                    "valid replacement retires the old generation");
            check(world.getClusterGrid().findArmedTrapAt(pc.getMap(), X + 4, Y) != null, "new tile is armed");
        } finally {
            execute("UPDATE trap SET type='L1DamageTrap' WHERE id=1");
            execute("DELETE FROM spawnlist_trap WHERE id=900000");
            check(CWorldTrapDB.Reload(), "remove the test placement");
        }
    }

    private void fishingCases(L1PcInstance pc) throws Exception {
        final int fx = 32750, fy = 32810;
        byte[][] tiles = new byte[40][40];
        for (byte[] row : tiles) Arrays.fill(row, (byte) 3);
        tiles[20][20] = 28;
        final var pond = new L1V1Map(5490, tiles, fx - 20, fy - 20,
                false, true, true, true, true, true, true, true, true, true, true, false);
        L1WorldMap.getInstance().addMap(pond);
        Config.ALT_FISHEVENT = false;
        Config.FISH_TIME1 = 0;
        Config.FISH_TIME2 = 10;
        Config.FISH_COMS = false;
        Config.FISH_EXP1 = 500;
        Config.RATE_XP = 1;
        Config.RATE_WEIGHT_LIMIT = 1;
        Config.LIMITLEVEL = 99;
        Config.LV56_EXP = 1;
        Config.LV57_EXP = 1;
        ExpTable.expPenaltyReLoad();
        l1j.server.server.GameServerSetting.getInstance().set_maxLevel(99);
        check(CFishingDB.ReloadExperience(), "stock fishing experience definitions");
        CompanionHuntingGround.do_load();
        final int fishingLevel = 56;
        final int nextLevelExp = ExpTable.getExpByLevel(fishingLevel + 1);
        final String crash = System.getProperty("rkern.test.fishingCrash", "");
        final int baseExp = crash.equals("after-level") ? nextLevelExp - 100 : ExpTable.getExpByLevel(fishingLevel);
        final int expectedExp = Math.min(nextLevelExp,
                baseExp + (int) (Config.FISH_EXP1 * ExpTable.getPenaltyRate(fishingLevel)));
        final String xp = "SELECT Exp FROM characters WHERE objid=" + pc.getId();
        execute("INSERT INTO characters(account_name,objid,char_name,Clanname,notes,ReturnStat,level,Exp) VALUES ('"
                + pc.getAccountName() + "'," + pc.getId() + ",'" + pc.getName() + "','','',0," + fishingLevel + "," + baseExp
                + ") ON DUPLICATE KEY UPDATE level=" + fishingLevel + ",Exp=" + baseExp);
        on(pc, () -> {
            pc.setLevel(fishingLevel);
            pc.setExp(baseExp);
        });
        final int rodObject = 91_220_701, unlimitedObject = 91_220_702;
        execute("DELETE FROM character_items WHERE char_id=" + pc.getId());
        final var rod = storeItem(pc, 600229, rodObject, 1);
        final var unlimited = storeItem(pc, 4200293, unlimitedObject, 1);
        rod.setChargeCount(1);
        unlimited.setChargeCount(0);
        MySqlCharactersItemStorage.storeSnapshot(MySqlCharactersItemStorage.ItemSnapshot.capture(rod, pc.getId()));
        MySqlCharactersItemStorage.storeSnapshot(MySqlCharactersItemStorage.ItemSnapshot.capture(unlimited, pc.getId()));
        loadReceiptItem(pc, rod);
        loadReceiptItem(pc, unlimited);

        on(pc, () -> {
            check(pc.TeleportImmediately(fx - 2, fy, pond.getId()), "reach fishing pond");
            cast(pc, rodObject, fx, fy);
            check(!pc.isFishing() && pc._fishingRod == null, "zero duration is rejected");
            cast(pc, unlimitedObject, fx, fy);
            check(pc.isFishing(), "unlimited rod accepts zero charge through item dispatch");
            long oldGeneration = pc.getFishingGeneration();
            long oldDeadline = pc.getFishingTime();
            CS_Throw.handle(pc.getNetConnection());
            check(!pc.isFishing() && !pc.isFishingReady() && pc._fishingRod == null && pc.getFishingTime() == 0,
                    "throw stop cleans rod, timer and ready state");
            cast(pc, unlimitedObject, fx, fy);
            pc.setFishingTime(oldDeadline);
            check(pc.isFishing() && pc.getFishingGeneration() != oldGeneration,
                    "same rod and deadline have distinct generations after rapid restart");
            pc.offFishing();
        });

        final int baitObject = 91_220_703;
        loadReceiptItem(pc, storeItem(pc, 41295, baitObject, 2));
        final int[][] rods = {{41293, 240}, {41294, 80}, {41305, 80}, {41306, 80},
                {9991, 80}, {87058, 90}, {87059, 90}, {4100293, 10}};
        for (int i = rods.length - 1; i >= 0; i--) {
            int itemId = rods[i][0], objectId = 91_220_710 + i, seconds = rods[i][1];
            var fixtureRod = storeItem(pc, itemId, objectId, 1);
            fixtureRod.setChargeCount(itemId == 41293 ? 0 : 1);
            loadReceiptItem(pc, fixtureRod);
            on(pc, () -> {
                cast(pc, objectId, fx, fy);
                long remaining = pc.getFishingTime() - CFishingController.nowMillis();
                check(pc.isFishing() && pc._fishingRod == fixtureRod
                        && remaining <= seconds * 1000L && remaining > seconds * 1000L - 1000,
                        "configured cast time for rod " + itemId + ", active=" + pc.isFishing()
                                + ", remaining=" + remaining + ", charge=" + fixtureRod.getChargeCount()
                                + ", owns=" + (pc.getInventory().GetByServerID(objectId) == fixtureRod)
                                + ", checks=" + CFishingController.CheckFishingCondition(pc)
                                + ", busy=" + pc.isItemTransferBusy() + ", teleport=" + pc.get_teleport()
                                + ", weight=" + pc.getInventory().getWeight100() + ", map=" + pc.getMapId());
                if (itemId == 41293) {
                    pc.setFishingTime(CFishingController.nowMillis() - 2000);
                    CFishingController.getInstance().TimerExpired(pc, CFishingController.nowMillis());
                }
                pc.offFishing();
            });
        }
        drainReceipts(pc);
        check(queryCount("SELECT count FROM character_items WHERE id=" + baitObject) == 1,
                "normal rod consumes exactly one bait in its receipt");

        Config.FISH_TIME1 = 1;
        final String fishCount = "SELECT COALESCE(SUM(count),0) FROM character_items WHERE char_id=" + pc.getId()
                + " AND item_id IN (41296,41297,41298)";
        final String charge = "SELECT charge_count FROM character_items WHERE id=" + rodObject;
        final int fishBefore = queryCount(fishCount);
        final var committed = new CountDownLatch(1);
        final var letReplay = new CountDownLatch(1);
        db.dropNextReceiptAck.set(true);
        if (crash.equals("before")) db.beforeReceiptCommit.set(() -> haltFishing(86, baseExp, expectedExp, fishBefore));
        db.afterReceiptCommit.set(() -> {
            if (crash.equals("after") || crash.equals("after-level")) haltFishing(87, baseExp, expectedExp, fishBefore);
            committed.countDown();
            try { check(letReplay.await(5, TimeUnit.SECONDS), "release fishing acknowledgement"); }
            catch (InterruptedException failure) { throw new AssertionError(failure); }
        });
        try {
            on(pc, () -> {
                cast(pc, rodObject, fx, fy);
                check(pc.isFishing() && pc._fishingRod == rod, "normal item cast registers the owner timer");
            });
            check(committed.await(7, TimeUnit.SECONDS), "fishing timer committed baitless charged reward");
            check(queryCount(xp) == expectedExp && queryCount(charge) == 0 && queryCount(fishCount) == fishBefore + 1,
                    "EXP, fish and charge share the same durable boundary before the owner's reply");
            on(pc, () -> {
                CS_Throw.handle(pc.getNetConnection());
                pc.addExp(73);
                check(!pc.saveIfReady(), "a pending fishing receipt defers ordinary character saves");
            });
        } finally { letReplay.countDown(); }
        drainReceipts(pc);
        check(db.droppedReceiptAcks.get() == 1 && queryCount(charge) == 0 && queryCount(fishCount) == fishBefore + 1,
                "stop during ACK loss keeps one durable catch and one charge debit");
        check(!pc.isFishing() && pc._fishingRod == null, "receipt replay cannot restart a stopped cast");
        check(CacheD.getInstance().flushAll(5_000), "character experience save drained after receipt replay");
        final int storedExp = queryCount(xp);
        check(pc.getExp() == expectedExp + 73 && storedExp == expectedExp + 73,
                "one durable growth experience credit after ACK loss: before=" + baseExp
                        + ", live=" + pc.getExp() + ", stored=" + storedExp);
        on(pc, () -> {
            cast(pc, rodObject, fx, fy);
            check(!pc.isFishing(), "spent charge rod cannot start");
        });

        Config.FISH_TIME2 = 1;
        on(pc, () -> cast(pc, unlimitedObject, fx, fy));
        await(() -> {
            try { return queryCount(fishCount) >= fishBefore + 2; }
            catch (SQLException failure) { throw new AssertionError(failure); }
        }, "unlimited rod pays through the same receipt");
        on(pc, pc::offFishing);
        drainReceipts(pc);
        check(queryCount("SELECT COUNT(*) FROM character_items WHERE id=" + unlimitedObject + " AND charge_count=0") == 1,
                "unlimited zero charge rod is never exchanged");

        final int exchangeObject = 91_220_730;
        var exchange = storeItem(pc, 600229, exchangeObject, 1);
        exchange.setChargeCount(1);
        MySqlCharactersItemStorage.storeSnapshot(MySqlCharactersItemStorage.ItemSnapshot.capture(exchange, pc.getId()));
        loadReceiptItem(pc, exchange);
        final String replacementCount = "SELECT COUNT(*) FROM character_items WHERE char_id=" + pc.getId() + " AND item_id=41293";
        final int replacements = queryCount(replacementCount);
        Config.FISH_EXP1 = 0;
        on(pc, () -> {
            cast(pc, exchangeObject, fx, fy);
            check(pc.isFishing(), "charged growth rod is ready for exchange test");
            pc.setFishingTime(CFishingController.nowMillis() - 2000);
            CFishingController.getInstance().TimerExpired(pc, CFishingController.nowMillis());
        });
        drainReceipts(pc);
        on(pc, () -> {
            check(pc.isFishing() && exchange.getChargeCount() == 0, "last charge gives a catch before exchange");
            pc.setFishingTime(CFishingController.nowMillis() - 2000);
            CFishingController.getInstance().TimerExpired(pc, CFishingController.nowMillis());
        });
        drainReceipts(pc);
        check(!pc.isFishing() && queryCount("SELECT COUNT(*) FROM character_items WHERE id=" + exchangeObject) == 0
                && queryCount(replacementCount) == replacements + 1, "spent rod is replaced exactly once");

        final int beforeMiss = queryCount(xp);
        final int fishBeforeMiss = queryCount(fishCount);
        Config.FISH_COMS = true;
        Config.Fishchance = 0;
        Config.FISH_EXP2 = 250;
        on(pc, () -> {
            cast(pc, unlimitedObject, fx, fy);
            check(pc.isFishing(), "unlimited rod can cast again after exchange");
            pc.setFishingTime(CFishingController.nowMillis() - 2000);
            CFishingController.getInstance().TimerExpired(pc, CFishingController.nowMillis());
        });
        drainReceipts(pc);
        check(queryCount(xp) == beforeMiss + 250 && queryCount(fishCount) == fishBeforeMiss,
                "growth EXP uses a receipt even on a guaranteed miss with no item changes");
        on(pc, pc::offFishing);

        final int rejectedObject = 91_220_731;
        var rejectedRod = storeItem(pc, 600229, rejectedObject, 1);
        rejectedRod.setChargeCount(1);
        MySqlCharactersItemStorage.storeSnapshot(MySqlCharactersItemStorage.ItemSnapshot.capture(rejectedRod, pc.getId()));
        loadReceiptItem(pc, rejectedRod);
        Config.FISH_COMS = false;
        Config.FISH_EXP1 = 500;
        final int expBeforeFailure = queryCount(xp);
        execute("CREATE TRIGGER reject_fishing_exp BEFORE UPDATE ON characters FOR EACH ROW "
                + "BEGIN IF NEW.objid=" + pc.getId() + " AND NEW.Exp>OLD.Exp "
                + "THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture rejected fishing EXP'; END IF; END");
        try {
            on(pc, () -> {
                cast(pc, rejectedObject, fx, fy);
                check(pc.isFishing(), "charged growth rod starts before injected failure");
                pc.setFishingTime(CFishingController.nowMillis() - 2000);
                CFishingController.getInstance().TimerExpired(pc, CFishingController.nowMillis());
            });
            drainReceipts(pc);
            await(() -> !pc.isFishing(), "rolled-back receipt stops the cast");
            check(queryCount(xp) == expBeforeFailure && pc.getExp() == expBeforeFailure
                    && queryCount("SELECT charge_count FROM character_items WHERE id=" + rejectedObject) == 1
                    && queryCount(fishCount) == fishBeforeMiss && rejectedRod.getChargeCount() == 1,
                    "failed EXP write rolls back fish, charge and owner XP together");
        } finally { execute("DROP TRIGGER reject_fishing_exp"); }

        Config.FISH_COMS = true;
        on(pc, () -> {
            pc.setExp(nextLevelExp - 100);
            cast(pc, unlimitedObject, fx, fy);
            check(pc.isFishing(), "unlimited rod can cast again after rollback");
            pc.setFishingTime(CFishingController.nowMillis() - 2000);
            CFishingController.getInstance().TimerExpired(pc, CFishingController.nowMillis());
        });
        drainReceipts(pc);
        check(CacheD.getInstance().flushAll(5_000) && pc.getLevel() == fishingLevel + 1
                && pc.getExp() == nextLevelExp && queryCount(xp) == nextLevelExp
                && queryCount("SELECT level FROM characters WHERE objid=" + pc.getId()) == fishingLevel + 1,
                "one fishing receipt crosses the level threshold and saves refreshed progression");
        on(pc, pc::offFishing);

        on(pc, () -> {
            cast(pc, unlimitedObject, fx, fy);
            check(pc.isFishing(), "unlimited rod can cast again after leveling");
            check(pc.TeleportImmediately(X, Y, HOME) && !pc.isFishing() && pc._fishingRod == null,
                    "map transition cancels the cast before it can pay out");
        });
    }

    // Only the external crash test sets this hook, against a disposable DB.
    private static void haltFishing(int status, int initialXp, int expectedXp, int initialFish) {
        System.out.printf("Fishing crash fixture %d %d %d %d%n", status, initialXp, expectedXp, initialFish);
        System.out.flush();
        Runtime.getRuntime().halt(status);
    }

    private static void cast(L1PcInstance pc, int objectId, int x, int y) {
        CS_ItemUse.handle(pc.getNetConnection(), objectId, (y << 16) | x, 0, 0, null, 0);
    }

    private void communityCases(CIOServer server, L1PcInstance writer, L1PcInstance second, L1PcInstance remote,
            Peer wire, Peer remoteWire, L1Map home) throws Exception {
        Config.BoardLevel = 1;
        Config.GMCODE = 200;
        Config.TIME_ZONE = "Asia/Seoul";
        execute("DELETE FROM board_posts");
        execute("DELETE FROM board_post_sequence");
        execute("DELETE FROM character_items WHERE id BETWEEN 91220401 AND 91220403");
        execute("INSERT INTO board_posts(board_id,id,name,date,title,content) "
                + "SELECT 1,90+seq,'" + writer.getName() + "','26/11/29','제목','가나' FROM seq_1_to_10");
        execute("INSERT INTO board_posts(board_id,id,name,date,title,content) VALUES "
                + "(2,100,'" + second.getName() + "','26/11/29','다른 글','공지 내용'),"
                + "(8,77,'운영자','26/11/29','앱 공지','앱 본문')");
        execute("INSERT INTO board_post_sequence VALUES (1,120)");
        final var free = placeBoard(home, 4200022, 92_100_001);
        final var notice = placeBoard(home, 4200015, 92_100_002);
        final var suggestions = placeBoard(home, 500002, 92_100_003);
        final var ranks = placeBoard(home, 4200013, 92_100_004);
        final var disabled = placeBoard(home, 45000178, 92_100_005);
        final var aliases = List.of(placeBoard(home, 42000162, 92_100_006),
                placeBoard(home, 42000163, 92_100_007), placeBoard(home, 4200099, 92_100_008));
        try {
            final int firstCoins = 91_220_401, secondCoins = 91_220_402;
            loadReceiptItem(writer, storeItem(writer, ADENA, firstCoins, 3_000));
            loadReceiptItem(second, storeItem(second, ADENA, secondCoins, 500));
            final String balance = "SELECT COALESCE(SUM(count),0) FROM character_items WHERE id=";
            final String freeCount = "SELECT COUNT(*) FROM board_posts WHERE board_id=1";

            on(writer, () -> free.onAction(writer));
            wire.expect(boardList(free, 0x7fffffff, 8, 100), "first page and first post");
            check(db.boardHeaders.get() == 1 && db.boardBodies.get() == 0, "list reads headers only");
            on(writer, () -> CS_BoardList.handle(writer.getNetConnection(), free.getId(), 93));
            wire.expect(boardList(free, 93, 2, 92), "strict descending page cursor");
            on(writer, () -> CS_BoardRead.handle(writer.getNetConnection(), free.getId(), 100));
            byte[] expected = expectedArticle(100, writer.getName(), "제목", "26/11/29", "가나");
            wire.expect(frame -> Arrays.equals(frame, expected), "legacy Korean body and 100-byte padding golden packet");

            on(writer, () -> writeBoard(writer, notice, "권한 없는 공지", "본문"));
            check(CacheD.getInstance().flushAll(5_000), "notice admission drained");
            check(queryCount("SELECT COUNT(*) FROM board_posts WHERE board_id=2") == 1
                    && queryCount(balance + firstCoins) == 3000, "ordinary writer cannot publish notices");

            execute("CREATE TRIGGER community_reject_insert BEFORE INSERT ON board_posts FOR EACH ROW "
                    + "BEGIN IF NEW.title='fixture rollback' THEN SIGNAL SQLSTATE '45000' "
                    + "SET MESSAGE_TEXT='fixture board rollback'; END IF; END");
            try {
                on(writer, () -> writeBoard(writer, free, "fixture rollback", "본문"));
                drainReceipts(writer);
                check(queryCount(freeCount) == 10 && queryCount(balance + firstCoins) == 3000
                        && queryCount("SELECT last_id FROM board_post_sequence WHERE board_id=1") == 120,
                        "SQL failure rolls back fee, post and number together");
            } finally {
                execute("DROP TRIGGER community_reject_insert");
            }
            on(writer, () -> writeBoard(writer, free, "12345678901234567", "too long"));
            on(writer, () -> writeBoard(writer, free, "제목", "한".repeat(34_000)));
            drainReceipts(writer);
            check(queryCount(freeCount) == 10 && queryCount(balance + firstCoins) == 3000,
                    "invalid title and overlong body cost nothing");

            try (var blocker = db.getConnection()) {
                blocker.setAutoCommit(false);
                try (var query = blocker.createStatement();
                     var row = query.executeQuery("SELECT id FROM character_items WHERE id=" + firstCoins + " FOR UPDATE")) {
                    check(row.next(), "fixture temporarily holds the payment row");
                    db.dropNextReceiptAck.set(true);
                    on(writer, () -> {
                        writeBoard(writer, free, "첫 글", "첫 본문");
                        writeBoard(writer, free, "첫 글", "첫 본문");
                        CS_BoardList.handle(writer.getNetConnection(), free.getId(), 0);
                    });
                    on(second, () -> writeBoard(second, free, "두 번째", "두 번째 본문"));
                    check(writer.isItemTransferBusy() && second.isItemTransferBusy(), "both writers admitted in order");
                } finally {
                    blocker.rollback();
                }
            }
            drainReceipts(writer);
            drainReceipts(second);
            wire.expect(boardList(free, 0x7fffffff, 8, 121), "list ordered immediately behind confirmed write");
            check(db.droppedReceiptAcks.get() == 1 && queryCount(freeCount) == 12
                    && queryCount(balance + firstCoins) == 2500 && queryCount(balance + secondCoins) == 0,
                    "duplicate pending request and lost commit ACK charge only once");
            check(queryCount("SELECT COUNT(*) FROM board_posts WHERE board_id=1 AND id IN (121,122)") == 2,
                    "two writers receive distinct board numbers");
            on(second, () -> writeBoard(second, free, "부족", "본문"));
            drainReceipts(second);
            check(queryCount(freeCount) == 12, "insufficient balance cannot publish");

            on(writer, () -> writeBoard(writer, suggestions, "노출 안 함", "운영자 문의"));
            drainReceipts(writer);
            check(queryCount("SELECT COUNT(*) FROM board_posts WHERE board_id=6 AND title='-비밀글-'") == 1
                    && queryCount(balance + firstCoins) == 2000, "suggestion remains private and costs 500");
            on(writer, () -> CS_BoardRead.handle(writer.getNetConnection(), suggestions.getId(), 1));
            wire.absent(frame -> opcode(frame) == Opcodes.S_BOARD_READ, "regular user cannot read suggestion body");

            on(writer, () -> {
                writer.setGm(true);
                writer.setAccessLevel((short) Config.GMCODE);
            });
            on(writer, () -> CS_BoardRead.handle(writer.getNetConnection(), suggestions.getId(), 1));
            wire.expect(frame -> opcode(frame) == Opcodes.S_BOARD_READ, "GM can read suggestion");
            on(writer, () -> CS_BoardDelete.handle(writer.getNetConnection(), notice.getId(), 100));
            drainReceipts(writer);
            check(queryCount("SELECT COUNT(*) FROM board_posts WHERE id=100 AND board_id IN (1,2)") == 2,
                    "delete checks author on the requested board ID");

            on(writer, () -> writeBoard(writer, notice, "새 공지", "한".repeat(2000)));
            drainReceipts(writer);
            on(writer, () -> CS_BoardRead.handle(writer.getNetConnection(), notice.getId(), 101));
            wire.expect(frame -> opcode(frame) == Opcodes.S_BOARD_READ && frame.length > 4000, "large Korean notice body");
            on(writer, () -> CS_BoardDelete.handle(writer.getNetConnection(), notice.getId(), 101));
            drainReceipts(writer);
            on(writer, () -> writeBoard(writer, notice, "두 번째 공지", "본문"));
            drainReceipts(writer);
            check(queryCount("SELECT COUNT(*) FROM board_posts WHERE board_id=2 AND id=101") == 0
                    && queryCount("SELECT COUNT(*) FROM board_posts WHERE board_id IN (2,8) AND id IN (102,77)") == 2,
                    "deleted high number stays retired; AppCenter notice query still sees live IDs");

            for (int i = 0; i < aliases.size(); i++) {
                var alias = aliases.get(i);
                int boardId = 3 + i;
                on(writer, () -> writeBoard(writer, alias, "별칭", "본문"));
                drainReceipts(writer);
                on(writer, () -> CS_BoardRead.handle(writer.getNetConnection(), alias.getId(), 1));
                wire.expect(frame -> opcode(frame) == Opcodes.S_BOARD_READ, "alias reads its own category");
                check(queryCount("SELECT COUNT(*) FROM board_posts WHERE board_id=" + boardId + " AND title='별칭'") == 1,
                        "alias writes its own category");
            }
            on(writer, () -> {
                writeBoard(writer, ranks, "랭킹", "본문");
                writeBoard(writer, disabled, "비활성", "본문");
                ranks.onAction(writer);
            });
            wire.expect(boardList(ranks, 0x7fffffff, 2, -1), "ranking board keeps its L1 list");
            check(queryCount(freeCount) == 12 && queryCount(balance + firstCoins) == 2000,
                    "special boards cannot mutate general posts and GM posts are free");

            final int boardLane = CacheD.accountOrderKey("$community/", 1);
            final var releaseCapacity = new CountDownLatch(1);
            CacheD.getInstance().submitDbJobOrdered(boardLane, () -> {
                try { check(releaseCapacity.await(6, TimeUnit.SECONDS), "release queue capacity fixture"); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
            });
            try {
                boolean saturated = false;
                for (int i = 0; i < 4096; i++) {
                    try { CacheD.getInstance().submitDbJobOrdered(boardLane, () -> {}); }
                    catch (RejectedExecutionException expectedFull) {
                        saturated = true;
                        break;
                    }
                }
                check(saturated, "shared storage backlog reaches its bound");
                on(writer, () -> writeBoard(writer, free, "대기열 가득", "본문"));
                check(!writer.isItemTransferBusy(), "rejected posting releases the inventory gate");
            } finally {
                releaseCapacity.countDown();
            }
            drainReceipts(writer);
            check(queryCount(freeCount) == 12 && queryCount(balance + firstCoins) == 2000,
                    "queue rejection leaves both balance and article count unchanged");

            final int remoteItem = 91_220_403;
            loadReceiptItem(remote, storeItem(remote, 474750, remoteItem, 1));
            on(remote, () -> CS_ItemUse.handle(remote.getNetConnection(), remoteItem, 0, 0, 0, null, 0));
            remoteWire.expect(boardList(free, 0x7fffffff, 8, 122), "legacy item opens the board from another map");
            on(remote, () -> CS_BoardList.handle(remote.getNetConnection(), free.getId(), 93));
            remoteWire.expect(boardList(free, 93, 2, 92), "authorized remote view supports next page");

            final var release = new CountDownLatch(1);
            CacheD.getInstance().submitDbJobOrdered(CacheD.accountOrderKey("$community/", 1), () -> {
                try { check(release.await(4, TimeUnit.SECONDS), "release delayed list"); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
            });
            try {
                on(writer, () -> {
                    CS_BoardList.handle(writer.getNetConnection(), free.getId(), 0);
                    CS_BoardList.handle(writer.getNetConnection(), notice.getId(), 0);
                });
            } finally {
                release.countDown();
            }
            wire.expect(frame -> {
                check(!boardList(free, 0x7fffffff, 8, 122).test(frame), "previous board view cannot overwrite current board");
                return boardList(notice, 0x7fffffff, 2, 102).test(frame);
            }, "latest requested board view");
            check(db.boardSqlOnOwner.get() == 0, "board SQL never runs on a CIO owner");

            remoteWire.close();
            await(() -> remote.isLogoutComplete() && world.findObject(remote.getId()) == null, "old board session retires");
            remote.dispose();
            try (var rejoined = new Peer(server.localAddress())) {
                var current = bind(server, rejoined, 2, remote.getMap(), X + 1, Y);
                on(current, () -> CS_BoardList.handle(current.getNetConnection(), free.getId(), 0));
                rejoined.absent(boardList(free, 0x7fffffff, 8, 122), "new session has no previous remote view grant");
                on(current, () -> current.TeleportImmediately(X, Y, HOME));
                on(current, () -> free.onAction(current));
                rejoined.expect(boardList(free, 0x7fffffff, 8, 122), "new session reloads committed posts");
            }
        } finally {
            for (var board : List.of(free, notice, suggestions, ranks, disabled)) world.leaveAndRemoveObject(board);
            for (var board : aliases) world.leaveAndRemoveObject(board);
        }
    }

    private void communityDeep(CIOServer server, L1PcInstance writer, Peer wire, L1Map home) throws Exception {
        Config.BoardLevel = 1;
        Config.GMCODE = 200;
        Config.TIME_ZONE = "Asia/Seoul";
        execute("DELETE FROM board_posts");
        execute("DELETE FROM board_post_sequence");
        final int coins = 91_220_420;
        execute("DELETE FROM character_items WHERE id=" + coins);
        loadReceiptItem(writer, storeItem(writer, ADENA, coins, 3_000));
        final var free = placeBoard(home, 4200022, 92_100_101);
        final var enchant = placeBoard(home, 4200013, 92_100_102);
        final var checks = placeBoard(home, 4200014, 92_100_103);
        final var kills = placeBoard(home, 42000133, 92_100_104);
        final var notice = placeBoard(home, 4200015, 92_100_105);
        final String balance = "SELECT count FROM character_items WHERE id=" + coins;
        final String posts = "SELECT COUNT(*) FROM board_posts WHERE board_id=1";
        final String failed = "게시판 처리를 완료하지 못했습니다. 잠시 후 다시 시도해 주세요.";
        final String title = "가".repeat(16);
        try {
            wire.boardRequest(Opcodes.C_BOARD_LIST, free.getId(), 0);
            wire.expect(boardList(free, 0x7fffffff, 0, -1), "empty board through authenticated wire");
            final List<String> bodies = List.of("한".repeat(49) + "a", "한".repeat(50), "한".repeat(50) + "a");
            for (int i = 0; i < bodies.size(); i++) {
                final int id = i + 1;
                final String body = bodies.get(i);
                wire.writeArticle(free.getId(), title, body);
                wire.expect(message("게시글 등록이 완료되었습니다."), "write acknowledgement over the L1 connection");
                wire.expect(boardList(free, 0x7fffffff, id, id), "list refreshes after a wire write");
                wire.boardRequest(Opcodes.C_BOARD_READ, free.getId(), id);
                byte[] expected = expectedArticle(id, writer.getName(), title, articleDate(1, id), body);
                wire.expect(frame -> Arrays.equals(frame, expected), "99/100/101-byte Korean article padding " + i);
            }
            check(queryCount(balance) == 1500 && queryCount(posts) == 3, "each wire write costs 500");

            String date = articleDate(1, 3);
            int limit = CIOConfig.MAX_WIRE_PACKET_SIZE - CIOConfig.HEADER_SIZE
                    - expectedArticle(4, writer.getName(), title, date, "").length + 100;
            String largest = "한".repeat(limit / 2) + (limit % 2 == 0 ? "" : "a");
            wire.writeArticle(free.getId(), title, largest + "a");
            wire.expect(message("게시글의 길이 또는 문자를 확인해 주세요."), "one byte beyond capacity is refused before payment");
            check(queryCount(balance) == 1500 && queryCount(posts) == 3, "overlarge post costs nothing");

            wire.writeArticle(free.getId(), title, largest);
            wire.expect(message("게시글 등록이 완료되었습니다."), "article at exact wire size is accepted");
            wire.expect(boardList(free, 0x7fffffff, 4, 4), "large post appears in title-only list");
            wire.boardRequest(Opcodes.C_BOARD_READ, free.getId(), 4);
            byte[] expected = expectedArticle(4, writer.getName(), title, articleDate(1, 4), largest);
            check(expected.length + CIOConfig.HEADER_SIZE == CIOConfig.MAX_WIRE_PACKET_SIZE, "exact fixture frame size");
            wire.expect(frame -> Arrays.equals(frame, expected), "65,535-byte article frame is encoded exactly");

            on(writer, () -> {
                writer.setGm(true);
                writer.setAccessLevel((short) Config.GMCODE);
            });
            execute("RENAME TABLE board_posts TO fixture_board_posts");
            try {
                wire.boardRequest(Opcodes.C_BOARD_LIST, free.getId(), 0);
                wire.expect(message(failed), "DB failure returns an error frame instead of an empty list");
                wire.boardRequest(Opcodes.C_BOARD_READ, free.getId(), 1);
                wire.expect(message(failed), "DB failure returns an error frame instead of missing article");
                wire.boardRequest(Opcodes.C_BOARD_DELETE, free.getId(), 1);
                wire.expect(message(failed), "delete reports DB outage");
                wire.writeArticle(free.getId(), title, "temporary outage");
                wire.expect(message(failed), "paid write reports DB outage and releases receipt");
                drainReceipts(writer);
                check(queryCount(balance) == 1000 && queryCount("SELECT last_id FROM board_post_sequence WHERE board_id=1") == 4,
                        "DB outage leaves balance and sequence unchanged");
            } finally {
                execute("RENAME TABLE fixture_board_posts TO board_posts");
            }
            execute("RENAME TABLE board_post_sequence TO fixture_board_sequence");
            try {
                wire.writeArticle(free.getId(), title, "sequence temporarily unavailable");
                wire.expect(message(failed), "missing sequence prevents payment and publication");
                drainReceipts(writer);
                check(queryCount(balance) == 1000 && queryCount(posts) == 4, "missing sequence rollback");
            } finally {
                execute("RENAME TABLE fixture_board_sequence TO board_post_sequence");
            }
            wire.boardRequest(Opcodes.C_BOARD_LIST, free.getId(), 0);
            wire.expect(boardList(free, 0x7fffffff, 4, 4), "restored table still has the original data");

            db.dropNextReceiptAck.set(true);
            wire.boardRequest(Opcodes.C_BOARD_DELETE, free.getId(), 1);
            wire.expect(boardList(free, 0x7fffffff, 3, 4), "delete refreshes after DB ACK recovery");
            check(db.droppedReceiptAcks.get() == 1 && queryCount(posts) == 3 && queryCount(balance) == 1000,
                    "delete is durable exactly once after lost commit reply");
            wire.boardRequest(Opcodes.C_BOARD_DELETE, free.getId(), 1);
            wire.expect(message("삭제할 수 있는 게시글을 찾을 수 없습니다."), "second delete confirms missing article");

            for (var special : List.of(enchant, checks, kills)) {
                wire.boardRequest(Opcodes.C_BOARD_READ, special.getId(), 1);
                wire.expect(frame -> opcode(frame) == Opcodes.S_BOARD_READ, "special content still responds");
                final var release = new CountDownLatch(1);
                CacheD.getInstance().submitDbJobOrdered(writer.getId(), () -> {
                    try { check(release.await(5, TimeUnit.SECONDS), "release stale special view fixture"); }
                    catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
                });
                try {
                    on(writer, () -> {
                        CS_BoardRead.handle(writer.getNetConnection(), special.getId(), 1);
                        CS_BoardList.handle(writer.getNetConnection(), free.getId(), 0);
                    });
                } finally {
                    release.countDown();
                }
                wire.expect(frame -> {
                    check(opcode(frame) != Opcodes.S_BOARD_READ,
                            "special board reply must not overwrite the current view: " + special.getNpcId());
                    return boardList(free, 0x7fffffff, 3, 4).test(frame);
                }, "new general board view replaces pending ranking");
            }

            final var committed = new CountDownLatch(1);
            final var finish = new CountDownLatch(1);
            db.afterReceiptCommit.set(() -> {
                committed.countDown();
                try { check(finish.await(6, TimeUnit.SECONDS), "release durable write after disconnect"); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
            });
            try {
                wire.writeArticle(free.getId(), "재접속", "접속 종료 전에 확정");
                check(committed.await(4, TimeUnit.SECONDS), "post and debit commit before the session closes");
                final var originalSocket = writer.getNetConnection();
                wire.close();
                await(() -> !originalSocket.isConnected(), "original writer disconnected before receipt replay");
            } finally {
                finish.countDown();
            }
            await(() -> writer.isLogoutComplete() && world.findObject(writer.getId()) == null, "writer retires after commit");
            check(CacheD.getInstance().flushAll(5_000), "durable write and session cleanup drain");
            check(queryCount(balance) == 500 && queryCount(posts) == 4, "disconnect preserves exactly one charge and post");
            writer.dispose();
            try (var rejoined = new Peer(server.localAddress())) {
                var current = bind(server, rejoined, 0, home, X, Y);
                rejoined.absent(message("게시글 등록이 완료되었습니다."), "old confirmation remains on the original session");
                rejoined.boardRequest(Opcodes.C_BOARD_LIST, free.getId(), 0);
                rejoined.expect(boardList(free, 0x7fffffff, 4, 5), "new session sees the committed article once");
                check(current != writer, "reconnect installed a fresh session");
                System.out.println("PASS L1 wire at 65,535 bytes, DB outages, stale ranking and reconnect after commit");
                appCenterNoticeCases(current, rejoined, notice);
            }
        } finally {
            for (var board : List.of(free, enchant, checks, kills, notice)) world.leaveAndRemoveObject(board);
        }
    }

    private void appCenterNoticeCases(L1PcInstance gm, Peer wire, L1BoardInstance notice) throws Exception {
        on(gm, () -> {
            gm.setGm(true);
            gm.setAccessLevel((short) Config.GMCODE);
        });
        execute("INSERT INTO board_posts(board_id,id,name,date,title,content) VALUES "
                + "(8,1,'앱','26/11/29','앱 공지','앱 전용 본문')");
        AppCenterService.start();
        try {
            var listener = AppCenterService.class.getDeclaredField("listener");
            listener.setAccessible(true);
            check(listener.get(null) != null, "isolated AppCenter HTTP server started");
            try (var http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(2)).build()) {
                awaitNotice(http, "/api/notice?id=1&board=8", "앱 전용 본문", 9);
                wire.boardRequest(Opcodes.C_BOARD_LIST, notice.getId(), 0);
                wire.expect(boardList(notice, 0x7fffffff, 0, -1), "empty game notice before posting");
                wire.writeArticle(notice.getId(), "게임 공지", "게임 전용 본문");
                wire.expect(boardList(notice, 0x7fffffff, 1, 1), "free GM notice appears in game");
                awaitNotice(http, "/api/notice?id=1&board=2", "게임 전용 본문", 72);
                awaitNotice(http, "/api/notice?id=1&board=8", "앱 전용 본문", 9);
                wire.boardRequest(Opcodes.C_BOARD_DELETE, notice.getId(), 1);
                wire.expect(boardList(notice, 0x7fffffff, 0, -1), "deleted game notice disappears from game");
                awaitNotice(http, "/api/notice?id=1&board=2", "{\"items\":[]}", 72);
                awaitNotice(http, "/api/notice?id=1&board=8", "앱 전용 본문", 9);
            }
        } finally {
            AppCenterService.stop();
        }
        System.out.println("PASS AppCenter HTTP snapshots distinguish same-ID game and app notices and follow deletion");

    }

    private String articleDate(int board, int id) throws SQLException {
        try (var con = db.getConnection(); var stmt = con.prepareStatement(
                "SELECT date FROM board_posts WHERE board_id=? AND id=?")) {
            stmt.setInt(1, board);
            stmt.setInt(2, id);
            try (var rows = stmt.executeQuery()) {
                check(rows.next(), "fixture post has a persisted date");
                return rows.getString(1);
            }
        }
    }

    private static void awaitNotice(HttpClient client, String path, String expected, int seconds) throws Exception {
        var request = HttpRequest.newBuilder(URI.create("http://127.0.0.1:18085" + path))
                .timeout(Duration.ofSeconds(2)).build();
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        do {
            var response = client.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 200 && response.body().contains(expected)) return;
            Thread.sleep(500L);
        } while (System.nanoTime() < deadline);
        throw new AssertionError("AppCenter did not publish " + expected + " for " + path);
    }

    private static Predicate<byte[]> message(String expected) {
        byte[] text = expected.getBytes(Charset.forName("MS949"));
        return frame -> frame.length > text.length + 2 && opcode(frame) == Opcodes.S_MESSAGE && frame[1] == 9
                && Arrays.equals(frame, 2, 2 + text.length, text, 0, text.length);
    }

    private void communityRestart(L1PcInstance writer, Peer wire, L1Map home) throws Exception {
        Config.BoardLevel = 1;
        Config.GMCODE = 200;
        Config.TIME_ZONE = "Asia/Seoul";
        final var notice = placeBoard(home, 4200015, 92_100_002);
        try {
            check(queryCount("SELECT last_id FROM board_post_sequence WHERE board_id=2") == 102,
                    "sequence remains after first runtime exits");
            execute("DELETE FROM board_posts WHERE board_id=2 AND id=102");
            on(writer, () -> {
                writer.setGm(true);
                writer.setAccessLevel((short) Config.GMCODE);
                notice.onAction(writer);
            });
            wire.expect(boardList(notice, 0x7fffffff, 1, 100), "open the notice board after restarting");
            on(writer, () -> writeBoard(writer, notice, "재시작", "본문"));
            drainReceipts(writer);
            wire.expect(boardList(notice, 0x7fffffff, 2, 103), "successful post refreshes the current board");
            check(queryCount("SELECT last_id FROM board_post_sequence WHERE board_id=2") == 103,
                    "restart and newest deletion cannot recycle the previous article number");
        } finally {
            world.leaveAndRemoveObject(notice);
        }
    }

    private L1BoardInstance placeBoard(L1Map map, int npcId, int objectId) {
        L1Npc template = CObjectDB.GetNPC(npcId);
        L1BoardInstance result;
        if (template == null) {
            template = new L1Npc();
            template.set_npcId(npcId);
            template.set_name("alias");
            template.set_gfxid(88);
            result = new L1BoardInstance(template);
        } else {
            result = (L1BoardInstance) CObjectDB.CreateNPC(template);
        }
        result.setId(objectId);
        result.getLocation().set(X + 2, Y, map);
        world.storeAndEnterWorld(result);
        return result;
    }

    private static void writeBoard(L1PcInstance pc, L1BoardInstance board, String title, String text) {
        CS_BoardWrite.handle(pc.getNetConnection(), board.getId(), title, text);
    }

    private static Predicate<byte[]> boardList(L1BoardInstance board, int cursor, int count, int first) {
        return frame -> {
            if (frame.length < 11 || opcode(frame) != Opcodes.S_BOARD_LIST) return false;
            var buffer = ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN);
            int offset = cursor == 0x7fffffff ? 14 : 11;
            return buffer.getInt(2) == board.getId() && buffer.getInt(6) == cursor
                    && (frame[10] & 255) == count
                    && (first < 0 || frame.length >= offset + 4 && buffer.getInt(offset) == first);
        };
    }

    private static byte[] expectedArticle(int id, String name, String title, String date, String body) {
        final var ms949 = Charset.forName("MS949");
        var output = new ByteArrayOutputStream();
        output.write(Opcodes.S_BOARD_READ);
        output.writeBytes(ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(id).array());
        for (String field : List.of(name, title, date)) {
            output.writeBytes(field.getBytes(ms949));
            output.write(0);
        }
        byte[] bytes = body.getBytes(ms949);
        output.writeBytes(bytes);
        for (int i = bytes.length; i < 100; i++) output.write(' ');
        output.write('.');
        output.write(0);
        output.write(0);
        return output.toByteArray();
    }

    private void doorCases(L1PcInstance player, L1Map home) throws Exception {
        final var doors = CDoorDB.getInstance();
        execute("DELETE FROM character_items WHERE id=91220121");
        execute("DELETE FROM spawnlist_door");
        execute("INSERT INTO spawnlist_door VALUES (113,'key',88," + (X + 1) + "," + Y
                + "," + HOME + ",0,0,0,100,0),(125,'timer',88," + (X + 1) + "," + Y
                + "," + HOME + ",0,0,0,100,71)");
        check(doors.Reload(), "valid doors reload");
        final var keyDoor = doors.GetDoor(113);
        final var timed = doors.GetDoor(125);
        check(doors.GetKeeperDoors(71).equals(List.of(timed)), "keeper uses its own index");
        check(home.isExistDoor(X + 1, Y) && !home.isTileBlocked(X + 1, Y), "door collision leaves terrain unchanged");
        check(timed.Open() && home.isExistDoor(X + 1, Y), "opening one overlapping door preserves the other");
        check(keyDoor.Open() && !home.isExistDoor(X + 1, Y), "opening both doors clears collision");
        keyDoor.receiveDamage(player, 60);
        check(doors.Reload() && doors.GetDoor(113) == keyDoor
                && keyDoor.getCurrentHp() == 40 && keyDoor.getOpenStatus() == ActionCodes.ACTION_Open,
                "unchanged reload preserves state and world identity");
        execute("RENAME TABLE spawnlist_door TO testing_door_data");
        try {
            check(!doors.Reload() && doors.GetDoor(113) == keyDoor
                    && world.findObject(keyDoor.getId()) == keyDoor, "failed SQL preserves live registry");
        } finally {
            execute("RENAME TABLE testing_door_data TO spawnlist_door");
        }
        execute("UPDATE spawnlist_door SET direction=3 WHERE id=125");
        check(!doors.Reload() && doors.GetDoor(125) == timed, "invalid row preserves old registry");
        execute("UPDATE spawnlist_door SET direction=0 WHERE id=125");
        keyDoor.ResetDoorState();
        check(keyDoor.getCurrentHp() == 100 && home.isExistDoor(X + 1, Y), "repair restores HP and collision");
        check(keyDoor.CanBeOpenedBy(player, X + 1, Y), "adjacent player passes door geometry");
        on(player, () -> CS_Door.handle(player.getNetConnection(), X + 1, Y, keyDoor.getId()));
        check(keyDoor.getOpenStatus() == ActionCodes.ACTION_Close, "keyless use leaves door closed");
        final int keyObject = 91_220_121;
        var keys = storeItem(player, 40163, keyObject, 2);
        on(player, () -> {
            player.getInventory().loadItems(List.of(keys));
            CacheD.getInstance().registerLoadedItemOwner(player.getId(), keyObject);
        });
        db.dropNextReceiptAck.set(true);
        on(player, () -> {
            CS_Door.handle(player.getNetConnection(), X + 1, Y, keyDoor.getId());
            CS_Door.handle(player.getNetConnection(), X + 1, Y, keyDoor.getId());
        });
        drainReceipts(player);
        check(db.droppedReceiptAcks.get() == 1 && queryCount("SELECT count FROM character_items WHERE id=" + keyObject) == 1
                && keyDoor.getOpenStatus() == ActionCodes.ACTION_Open, "paid door opens once on recovered ACK");
        keyDoor.Close();
        keyDoor.Open();
        if (timed.getOpenStatus() == ActionCodes.ACTION_Close) timed.Open();
        check(timed.Close(), "explicit timer close");
        timed.Open();
        Thread.sleep(4_400L);
        timed.Close();
        timed.Open();
        Thread.sleep(1_000L);
        check(timed.getOpenStatus() == ActionCodes.ACTION_Open, "older timer cannot close a newer opening");
        await(() -> keyDoor.getOpenStatus() == ActionCodes.ACTION_Close, "paid auto-close");
        check(home.isExistDoor(X + 1, Y), "timer closure restores blocking");
        keyDoor.receiveDamage(player, 100);
        check(keyDoor.isDead() && keyDoor.getCurrentHp() == 0 && !home.isExistDoor(X + 1, Y),
                "destroyed door clears collision while the overlapping door is open");
        keyDoor.ResetDoorState();
        check(!keyDoor.isDead() && keyDoor.getCurrentHp() == 100 && home.isExistDoor(X + 1, Y),
                "repair of a destroyed door restores HP and collision");
        execute("DELETE FROM spawnlist_door WHERE id=113");
        execute("UPDATE spawnlist_door SET locx=" + (X + 2) + " WHERE id=125");
        check(doors.Reload() && doors.GetDoor(113) == null && doors.GetDoor(125) != timed
                && world.findObject(keyDoor.getId()) == null && world.findObject(timed.getId()) == null
                && !home.isExistDoor(X + 1, Y) && home.isExistDoor(X + 2, Y), "changed and deleted doors retire");
        execute("DELETE FROM spawnlist_door");
        check(doors.Reload(), "fixture doors removed normally");
    }

    private void doorTimerStress(L1Map home) throws Exception {
        var doors = CDoorDB.getInstance();
        execute("INSERT INTO spawnlist_door VALUES (4100,'repeat',88," + (X + 8) + "," + Y
                + "," + HOME + ",0,0,0,100,0),(125,'detach',88," + (X + 9) + "," + Y
                + "," + HOME + ",0,0,0,100,0)");
        check(doors.Reload(), "timer fixture reload");
        var distant = doors.GetDoor(4100);
        for (int i = 0; i < 128; i++) {
            check(distant.Open() && !home.isExistDoor(X + 8, Y), "stress open releases collision");
            check(distant.Close() && home.isExistDoor(X + 8, Y), "stress close restores collision");
        }
        var ownerMethod = CIOThreadCallback.class.getDeclaredMethod("npcOwner", L1NpcInstance.class);
        ownerMethod.setAccessible(true);
        var owner = ownerMethod.invoke(cio, distant);
        var wheelField = owner.getClass().getDeclaredField("threadLocalTimer");
        wheelField.setAccessible(true);
        var wheel = wheelField.get(owner);
        var heapField = wheel.getClass().getDeclaredField("distant");
        heapField.setAccessible(true);
        var sizeField = wheel.getClass().getDeclaredField("distantSize");
        sizeField.setAccessible(true);
        var shardField = owner.getClass().getDeclaredField("idx");
        shardField.setAccessible(true);
        var counted = new CompletableFuture<Integer>();
        cio.completeOnShard(shardField.getInt(owner), () -> {
            try {
                int count = 0;
                long identity = world.smartIdOf(distant);
                synchronized (wheel) {
                    Object[] heap = (Object[]) heapField.get(wheel);
                    for (int i = 0; i < sizeField.getInt(wheel); i++) {
                        var value = heap[i].getClass().getDeclaredField("l0");
                        value.setAccessible(true);
                        if (value.getLong(heap[i]) == identity) count++;
                    }
                }
                counted.complete(count);
            } catch (ReflectiveOperationException failure) {
                counted.completeExceptionally(failure);
            }
        }, failure -> { if (failure != null) counted.completeExceptionally(failure); });
        int nodes = counted.get(5, TimeUnit.SECONDS);
        check(nodes == 1, "128 cycles keep one distant wake-up, got " + nodes);

        check(distant.Open(), "door open before collision publication test");
        final var closeResult = new CompletableFuture<Boolean>();
        synchronized (home) {
            Thread closing = Thread.ofPlatform().daemon().start(() -> {
                try { closeResult.complete(distant.Close()); }
                catch (Throwable failure) { closeResult.completeExceptionally(failure); }
            });
            await(() -> closing.getState() == Thread.State.BLOCKED, "closure is waiting to update collision");
            check(distant.getOpenStatus() == ActionCodes.ACTION_Open && !home.isExistDoor(X + 8, Y),
                    "door status must not publish closed before collision");
        }
        check(closeResult.get(5, TimeUnit.SECONDS) && distant.getOpenStatus() == ActionCodes.ACTION_Close
                && home.isExistDoor(X + 8, Y), "closing publishes collision and status");

        var detached = doors.GetDoor(125);
        check(detached.Open(), "detaching timer door starts deadline");
        world.removeVisibleObject(detached);
        world.addVisibleObject(detached);
        check(world.getVisibleObjects(HOME).get(detached.getId()) == detached
                && detached.getOpenStatus() == ActionCodes.ACTION_Open, "reattachment preserves open state");
        await(() -> detached.getOpenStatus() == ActionCodes.ACTION_Close, 7, "reattachment preserves automatic closure");
        check(home.isExistDoor(X + 9, Y), "reattached door restores collision at the deadline");
        execute("DELETE FROM spawnlist_door");
        check(doors.Reload(), "timer fixtures removed");
        System.out.println("PASS 128 open/close cycles leave one wake-up; status follows collision; reattachment preserves deadline");
    }

    private void chestRace(L1PcInstance first, L1PcInstance second, L1Map home) throws Exception {
        final int firstKey = 91_220_124, secondKey = 91_220_125;
        final var doors = CDoorDB.getInstance();
        execute("DELETE FROM character_items WHERE id IN (" + firstKey + "," + secondKey + ")");
        execute("DELETE FROM character_items WHERE char_id=" + first.getId()
                + " AND item_id IN (40308,40074,40087) AND id<>91220122");
        execute("INSERT INTO spawnlist_door VALUES (8001,'chest',88," + (X + 1) + "," + Y
                + "," + HOME + ",0,0,0,0,0)");
        check(doors.Reload(), "chest fixture loaded");
        var chest = doors.GetDoor(8001);
        var a = storeItem(first, L1ItemId.GIRANCAVE_BOXKEY, firstKey, 2);
        var b = storeItem(second, L1ItemId.GIRANCAVE_BOXKEY, secondKey, 2);
        loadReceiptItem(first, a);
        loadReceiptItem(second, b);
        final String keys = "SELECT SUM(count) FROM character_items WHERE id IN (" + firstKey + "," + secondKey + ")";
        final String prizes = "SELECT COUNT(*) FROM character_items WHERE char_id IN (" + first.getId() + ","
                + second.getId() + ") AND item_id IN (40308,40074,40087) AND id<>91220122";
        execute("CREATE TRIGGER recheck_chest_reward BEFORE INSERT ON character_items FOR EACH ROW "
                + "BEGIN IF NEW.char_id=" + first.getId() + " AND NEW.item_id IN (40308,40074,40087) "
                + "THEN SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture reward rollback'; END IF; END");
        try {
            on(first, () -> clickDoor(first, chest));
            drainReceipts(first);
            check(queryCount(keys) == 4 && queryCount(prizes) == 0 && home.isExistDoor(X + 1, Y),
                    "reward insert rollback restores key and closed chest");
        } finally {
            execute("DROP TRIGGER recheck_chest_reward");
        }

        try (var blocker = db.getConnection()) {
            blocker.setAutoCommit(false);
            try (var query = blocker.createStatement();
                 var locked = query.executeQuery("SELECT id FROM character_items WHERE id=" + firstKey + " FOR UPDATE")) {
                check(locked.next(), "fixture key row locked");
                on(first, () -> clickDoor(first, chest));
                check(first.isItemTransferBusy(), "first key payment waiting");
                on(second, () -> clickDoor(second, chest));
                check(!second.isItemTransferBusy(), "second owner could not reserve the same chest");
                execute("UPDATE spawnlist_door SET locx=" + (X + 2) + " WHERE id=8001");
                check(!doors.Reload() && doors.GetDoor(8001) == chest && home.isExistDoor(X + 1, Y)
                        && !home.isExistDoor(X + 2, Y), "reload refuses replacement while key payment settles");
            } finally {
                blocker.rollback();
            }
        }
        drainReceipts(first);
        on(second, () -> clickDoor(second, chest));
        drainReceipts(second);
        check(queryCount(keys) == 3 && queryCount(prizes) == 1 && !home.isExistDoor(X + 1, Y),
                "two characters, one key, one reward, one open chest");
        check(doors.Reload() && doors.GetDoor(8001) != chest && world.findObject(chest.getId()) == null
                && !home.isExistDoor(X + 1, Y) && home.isExistDoor(X + 2, Y),
                "reload after payment retires obsolete world identity and tiles");
        execute("DELETE FROM spawnlist_door");
        check(doors.Reload(), "chest fixture removed");
        int prizeId = queryCount(prizes.replace("COUNT(*)", "id"));
        on(first, () -> {
            var prize = first.getInventory().GetByServerID(prizeId);
            try (var transaction = L1InventoryTransaction.begin(first, CacheD.accountOrderKey("fixture-prize"))) {
                check(prize != null && transaction.debit(prize, prize.getCount()), "remove fixture prize before mail");
                transaction.commit(() -> {});
            }
        });
        drainReceipts(first);
        System.out.println("PASS reward SQL rollback, two users competing for one chest, and reload during payment");
    }

    private static void clickDoor(L1PcInstance pc, CDoor door) {
        CS_Door.handle(pc.getNetConnection(), door.getX(), door.getY(), door.getId());
    }

    private void loadReceiptItem(L1PcInstance pc, L1ItemInstance item) throws Exception {
        on(pc, () -> {
            pc.getInventory().loadItems(List.of(item));
            CacheD.getInstance().registerLoadedItemOwner(pc.getId(), item.getId());
        });
    }

    private void postRaces(CIOServer server, L1PcInstance sender, L1PcInstance target, L1PcInstance other,
            Peer wire, L1Map home) throws Exception {
        final int otherAdena = 91_220_126;
        final String balance = "SELECT SUM(count) FROM character_items WHERE id IN (91220122," + otherAdena + ")";
        final String inbox = "SELECT COUNT(*) FROM letter WHERE receiver='" + target.getName() + "' AND template_id=0";
        execute("DELETE FROM character_items WHERE id=" + otherAdena);
        loadReceiptItem(other, storeItem(other, ADENA, otherAdena, 200));
        on(sender, () -> sender.setGm(true));
        on(other, () -> other.setGm(true));

        on(target, () -> CS_Mail.handle(target.getNetConnection(), 48, 91_220_340, 0, null, null, null));
        wire.expect(mailState(48, 91_220_340, true), "one place freed for concurrent delivery");
        final int chargesBeforeRace = queryCount(balance);
        try (var blocker = db.getConnection()) {
            blocker.setAutoCommit(false);
            try (var query = blocker.createStatement();
                 var locked = query.executeQuery("SELECT objid FROM characters WHERE objid=" + target.getId() + " FOR UPDATE")) {
                check(locked.next(), "fixture mailbox row locked");
                on(sender, () -> sendMail(sender, target.getName(), "first at capacity"));
                on(other, () -> sendMail(other, target.getName().toUpperCase(java.util.Locale.ROOT), "second at capacity"));
                check(sender.isItemTransferBusy() && other.isItemTransferBusy(), "two senders queued to the same mailbox");
            } finally {
                blocker.rollback();
            }
        }
        drainReceipts(sender);
        drainReceipts(other);
        check(queryCount(balance) == chargesBeforeRace - 50 && queryCount(inbox) == 40,
                "only one delivery and fee win the last inbox slot");

        final int baseId = 91_220_301;
        on(target, () -> {
            for (int i = 0; i <= 10; i++) CS_Mail.handle(target.getNetConnection(), 64, baseId + i, 0, null, null, null);
        });
        for (int i = 0; i <= 10; i++)
            wire.expect(mailState(64, baseId + i, i < 10), "saved capacity result in mailbox order " + i);
        check(queryCount("SELECT COUNT(*) FROM letter WHERE receiver='" + target.getName() + "' AND template_id=2") == 10,
                "saved mailbox enforces ten during queued writes");
        final int chargesBeforeFailure = queryCount(balance);
        execute("CREATE TRIGGER recheck_mail_write BEFORE INSERT ON letter FOR EACH ROW "
                + "BEGIN IF NEW.subject='fixture mail rollback' THEN SIGNAL SQLSTATE '45000' "
                + "SET MESSAGE_TEXT='fixture mail rollback'; END IF; END");
        try {
            on(sender, () -> sendMail(sender, target.getName(), "fixture mail rollback"));
            drainReceipts(sender);
            check(queryCount(balance) == chargesBeforeFailure && queryCount(inbox) == 30,
                    "failed SQL insert does not charge delivery");
        } finally {
            execute("DROP TRIGGER recheck_mail_write");
        }

        final int queriesBeforeBurst = db.mailHeaderQueries.get();
        on(target, () -> {
            for (int i = 0; i < 32; i++) CS_Mail.handle(target.getNetConnection(), 0, 0, 0, null, null, null);
            var drained = new CompletableFuture<Void>();
            CacheD.getInstance().submitDbJobOrdered(PostUtil.mailboxOrderKey(target.getName()), () -> drained.complete(null));
            drained.orTimeout(4, TimeUnit.SECONDS).join();
        });
        for (int i = 0; i < 32; i++) wire.expect(mailCount(0, 30), "burst page " + i);
        int burstQueries = db.mailHeaderQueries.get() - queriesBeforeBurst;
        check(burstQueries == 1, "32 cold concurrent opens with the owner busy must use one SELECT, got " + burstQueries);

        final int removedId = baseId + 11;
        on(target, () -> {
            CS_Mail.handle(target.getNetConnection(), 0, 0, 0, null, null, null);
            CS_Mail.handle(target.getNetConnection(), 48, removedId, 0, null, null, null);
            var drained = new CompletableFuture<Void>();
            CacheD.getInstance().submitDbJobOrdered(PostUtil.mailboxOrderKey(target.getName()), () -> drained.complete(null));
            drained.orTimeout(4, TimeUnit.SECONDS).join();
        });
        wire.expect(frame -> {
            check(!mailCount(0, 30).test(frame), "queued stale headers must not be published after delete");
            return mailState(48, removedId, true).test(frame);
        }, "delete before stale page is replayed");
        wire.expect(mailCount(0, 29), "invalidated reply is refreshed against the same mailbox");

        var oldMailbox = target.GetPostInfo();
        wire.close();
        await(() -> target.isLogoutComplete() && world.findObject(target.getId()) == null, "mail recipient goes offline");
        target.dispose();
        execute("INSERT INTO character_exclude(char_id,type,exclude_id,exclude_name) VALUES (" + target.getId()
                + ",1,0,'" + sender.getName().toUpperCase(java.util.Locale.ROOT) + "')");
        on(sender, () -> sendMail(sender, target.getName(), "blocked while offline"));
        drainReceipts(sender);
        check(queryCount(balance) == chargesBeforeFailure && queryCount(inbox) == 29,
                "case-folded legacy letter block works offline without charging a fee");
        execute("UPDATE character_exclude SET type=0 WHERE char_id=" + target.getId());
        on(sender, () -> sendMail(sender, target.getName(), "while offline"));
        drainReceipts(sender);
        check(queryCount(balance) == chargesBeforeFailure - 50 && queryCount(inbox) == 30,
                "offline delivery commits once");
        try (var rejoined = new Peer(server.localAddress())) {
            var current = bind(server, rejoined, 1, home, X + 1, Y);
            check(current != target && current.GetPostInfo() != oldMailbox, "new session has its own mailbox cache");
            on(current, () -> CS_Mail.handle(current.getNetConnection(), 0, 0, 0, null, null, null));
            rejoined.expect(mailCount(0, 30), "new session sees mail delivered offline");
        }
        execute("DELETE FROM character_exclude WHERE char_id=" + target.getId());
        System.out.println("PASS mail capacity races, save limit, SQL rollback, burst cache and offline delivery/reconnect");
    }

    private static void sendMail(L1PcInstance pc, String recipient, String subject) {
        CS_Mail.handle(pc.getNetConnection(), 32, 1, 0, recipient, subject, "본문");
    }

    private static Predicate<byte[]> mailState(int type, int id, boolean success) {
        return frame -> mailType(type).test(frame) && frame.length >= 7
                && ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN).getInt(2) == id
                && frame[6] == (success ? 1 : 0);
    }

    private void postCases(L1PcInstance sender, L1PcInstance target, L1PcInstance other, Peer wire, L1Clan clan)
            throws Exception {
        execute("DELETE FROM character_items WHERE id=91220122");
        for (var pc : List.of(sender, target, other)) {
            execute("DELETE FROM letter WHERE receiver='" + pc.getName() + "'");
            execute("DELETE FROM character_exclude WHERE char_id=" + pc.getId());
            execute("DELETE FROM characters WHERE objid=" + pc.getId());
            execute("INSERT INTO characters(account_name,objid,char_name,Clanname,notes,ReturnStat) VALUES ('"
                    + pc.getAccountName() + "'," + pc.getId() + ",'" + pc.getName() + "','','',0)");
            clan.addLoadedClanMember(pc.getName(), 1, 80, "", pc.getId(), 0);
        }
        final int adenaId = 91_220_122;
        final String targetName = "'" + target.getName() + "'";
        final String balance = "SELECT count FROM character_items WHERE id=" + adenaId;
        final String inbox = "SELECT COUNT(*) FROM letter WHERE receiver=" + targetName;
        var adena = storeItem(sender, ADENA, adenaId, 2_000);
        on(sender, () -> {
            sender.setGm(true);
            sender.getInventory().loadItems(List.of(adena));
            CacheD.getInstance().registerLoadedItemOwner(sender.getId(), adenaId);
        });
        on(target, () -> CS_Mail.handle(target.getNetConnection(), 0, 0, 0, null, null, null));
        wire.expect(mailCount(0, 0), "empty mail list wire");
        for (int i = 1; i < 32; i++) {
            on(target, () -> CS_Mail.handle(target.getNetConnection(), 0, 0, 0, null, null, null));
            wire.expect(mailCount(0, 0), "cached mail list wire");
        }
        check(db.mailHeaderQueries.get() == 1, "32 list opens use one SQL query");
        System.out.println("PASS 32 sequential mailbox opens, one header query and no body query for lists");

        db.dropNextReceiptAck.set(true);
        on(sender, () -> CS_Mail.handle(sender.getNetConnection(), 32, 1, 0, target.getName(), "Title", "본문"));
        drainReceipts(sender);
        wire.expect(mailType(80), "personal mail notification");
        check(db.droppedReceiptAcks.get() == 2 && queryCount(balance) == 1950 && queryCount(inbox) == 1,
                "mail fee and insert commit once after ACK loss");
        final int post = queryCount("SELECT item_object_id FROM letter WHERE receiver=" + targetName);
        on(target, () -> CS_Mail.handle(target.getNetConnection(), 0, 0, 0, null, null, null));
        wire.expect(mailCount(0, 1), "delivery invalidates the empty list");
        check(db.mailHeaderQueries.get() == 2, "committed delivery loads one fresh page");
        on(target, () -> {
            CS_Mail.handle(target.getNetConnection(), 16, post, 0, null, null, null);
            CS_Mail.handle(target.getNetConnection(), 0, 0, 0, null, null, null);
        });
        wire.expect(frame -> mailType(16).test(frame) && frame.length >= 12
                && ByteBuffer.wrap(frame).order(ByteOrder.LITTLE_ENDIAN).getInt(2) == post
                && Arrays.equals(Arrays.copyOfRange(frame, 6, 12),
                        new byte[] {(byte) 0xbb, (byte) 0xba, (byte) 0xae, (byte) 0xb9, 0, 0}), "Korean content wire");
        wire.expect(frame -> mailCount(0, 1).test(frame) && frame.length > 8 && frame[8] == 1,
                "read mark visible to immediately following list");
        on(target, () -> {
            CS_Mail.handle(target.getNetConnection(), 64, post, 0, null, null, null);
            CS_Mail.handle(target.getNetConnection(), 2, 0, 0, null, null, null);
        });
        wire.expect(mailType(64), "save receipt wire");
        wire.expect(mailCount(2, 1), "saved folder sees move");
        on(target, () -> {
            CS_Mail.handle(target.getNetConnection(), 50, post, 0, null, null, null);
            CS_Mail.handle(target.getNetConnection(), 2, 0, 0, null, null, null);
        });
        wire.expect(mailType(50), "delete receipt wire");
        wire.expect(mailCount(2, 0), "saved folder sees delete");

        var letterBlock = new L1ExcludingList.Entry(L1ExcludingList.LETTER, sender.getId(), sender.getName());
        on(target, () -> target.AddBlockList(letterBlock));
        on(sender, () -> CS_Mail.handle(sender.getNetConnection(), 32, 1, 0, target.getName(), "Blocked", "Body"));
        drainReceipts(sender);
        check(queryCount(balance) == 1950 && queryCount(inbox) == 0,
                "online letter block rejects private mail before the receipt");
        on(target, () -> target.DeleteBlockList(target.getBlockList(), letterBlock));

        execute("INSERT INTO character_exclude(char_id,type,exclude_id,exclude_name) VALUES (" + other.getId()
                + ",1," + sender.getId() + ",'" + sender.getName() + "')");
        on(sender, () -> CS_Mail.handle(sender.getNetConnection(), 33, 1, 0, clan.getClanName(), "Clan", "Body"));
        drainReceipts(sender);
        check(queryCount(balance) == 1950 && queryCount(inbox) == 0,
                "persisted letter block rolls back the clan batch and fee");
        execute("UPDATE character_exclude SET type=0 WHERE char_id=" + other.getId());
        on(sender, () -> CS_Mail.handle(sender.getNetConnection(), 33, 1, 0, clan.getClanName(), "Clan", "Body"));
        drainReceipts(sender);
        wire.expect(mailType(81), "clan mail notification");
        check(queryCount(balance) == 950 && queryCount(inbox + " AND template_id=1") == 1
                && queryCount("SELECT COUNT(*) FROM letter WHERE template_id=1 AND receiver='" + other.getName() + "'") == 1,
                "chat block permits clan mail and one fee delivers to all eligible members");
        execute("DELETE FROM character_exclude WHERE char_id=" + other.getId());
        execute("INSERT INTO letter(item_object_id,code,sender,receiver,date,template_id,subject,content,isCheck) "
                + "SELECT 91220300+seq,1,'Fixture'," + targetName
                + ",CURRENT_TIMESTAMP,0,REPEAT('문',200),REPEAT('편',2000),0 FROM seq_1_to_40");
        on(sender, () -> CS_Mail.handle(sender.getNetConnection(), 32, 1, 0, target.getName(), "Full", "Body"));
        drainReceipts(sender);
        check(queryCount(balance) == 950 && queryCount(inbox + " AND template_id=0") == 40,
                "full mailbox does not debit sender");
        on(target, () -> CS_Mail.handle(target.getNetConnection(), 0, 0, 0, null, null, null));
        wire.expect(frame -> mailCount(0, 40).test(frame) && frame.length > 16_000, "full Korean-title mail page");
        on(target, () -> CS_Mail.handle(target.getNetConnection(), 16, 91_220_301, 0, null, null, null));
        wire.expect(frame -> mailType(16).test(frame) && frame.length >= 4_008, "maximum Korean mail body");
        on(sender, () -> sender.setGm(false));
    }

    private static Predicate<byte[]> mailType(int type) {
        return frame -> frame.length >= 2 && opcode(frame) == Opcodes.S_MAIL_INFO && (frame[1] & 255) == type;
    }

    private static Predicate<byte[]> mailCount(int type, int count) {
        return frame -> mailType(type).test(frame) && frame.length >= 4
                && (frame[2] & 255) + ((frame[3] & 255) << 8) == count;
    }

    private void fieldCloseReloadCase(L1PcInstance player, L1PcInstance spectator, Peer wire,
            L1Map home, L1Map fieldMap) throws Exception {
        final var manager = CEventManager.getInstance();
        final var constructor = CFieldCycle.class.getDeclaredConstructor(
                String.class, short[].class, String.class, List.class);
        final var tick = CFieldCycle.class.getDeclaredMethod("DoTickAction", long.class);
        constructor.setAccessible(true);
        tick.setAccessible(true);
        final var now = java.time.ZonedDateTime.now(java.time.ZoneOffset.ofHours(9));
        final var begin = now.minusMinutes(2).withNano(0);
        final var maps = new short[] {(short) fieldMap.getId()};
        final String name = "field-reload-regression";
        final String adminField = "field-admin-regression";
        final var period = new TimePeriodInfo(127, begin.toLocalTime(), 600_000L, null, null);
        final var open = constructor.newInstance(name, maps, "field fixture", List.of(period));
        final var closed = constructor.newInstance(name, maps, "field fixture",
                List.of(new TimePeriodInfo(127, now.minusHours(2).toLocalTime(), 60_000L, null, null)));
        check(manager.Reload(open), "register field fixture");
        manager.Init();
        await(open::IsOpen, "field opened before reload fixture");

        final var blocked = new CountDownLatch(1);
        final var release = new CountDownLatch(1);
        try {
            wire.frames.clear();
            on(player, () -> check(player.TeleportImmediately(X + 17, Y + 17, fieldMap.getId(), false),
                    "move fixture into scheduled field"));
            wire.expect(map(fieldMap.getId()), "field fixture starts in the scheduled map");
            wire.frames.clear();
            check(cio.completeOnShard(player.getNetConnection().affinityShard(), () -> {
                blocked.countDown();
                try {
                    check(release.await(5, TimeUnit.SECONDS), "field fixture releases owner");
                } catch (InterruptedException failure) { Thread.currentThread().interrupt(); }
            }, failure -> {}), "pause fixture owner");
            check(blocked.await(3, TimeUnit.SECONDS), "fixture owner paused");

            tick.invoke(open, begin.toInstant().toEpochMilli() + period.durationMs());
            check(!open.IsOpen(), "field closes before the scheduled move");
            check(manager.Reload(closed) && manager.GetEvent(name) == closed, "reload closed field");
            check(player.getMap() == fieldMap, "field return is waiting for the session owner");
        } finally { release.countDown(); }
        try {
            wire.expect(map(home.getId()), "queued field return survives a hot reload of the closed field");
            check(player.getMap() == home && spectator.getMap() == home,
                    "field return completes and leaves the other map's player alone");
            final var enabled = constructor.newInstance(adminField, maps, "field fixture", List.of(period));
            check(manager.Reload(enabled), "install active field again");
            await(enabled::IsOpen, "field opened before disable");
            on(player, () -> check(player.TeleportImmediately(X + 17, Y + 17, fieldMap.getId(), false),
                    "enter field before temporary return failure"));
            wire.expect(map(fieldMap.getId()), "field arrival");
            check(player.getMap() == fieldMap, "receiver is on scheduled field");
            L1WorldMap.getInstance().removeMap(home.getId());
            try {
                check(manager.SetEventEnable(adminField, false) && !enabled.IsOpen(), "admin disable closes admission");
                wire.absent(map(home.getId()), "missing destination prevents both return attempts");
                check(player.getMap() == fieldMap, "failed returns remain pending");
            } finally {
                L1WorldMap.getInstance().addMap(home);
            }
            await(() -> {
                manager.RetryTimers();
                return player.getMap() == home;
            }, "field return retries after both destinations recover");
            wire.expect(map(home.getId()), "disabled field return publishes home map");

            check(manager.SetEventEnable(adminField, true), "re-enable field for compatibility reload");
            await(enabled::IsOpen, "re-enabled field accepts admission");
            final L1Map removed = installMap(91);
            final var both = constructor.newInstance(adminField, new short[] {(short) fieldMap.getId(), 91},
                    "field fixture", List.of(period));
            check(manager.Reload(both), "expand live field definition");
            final Object retained = both.OpenToken();
            check(retained != null && retained == enabled.OpenToken(), "valid opening retains its token");
            on(player, () -> check(player.TeleportImmediately(X + 17, Y + 17, removed.getId(), false),
                    "enter a secondary map that will be removed"));
            wire.expect(map(removed.getId()), "secondary field map arrival");
            final var narrowed = constructor.newInstance(adminField, maps, "field fixture", List.of(period));
            check(manager.Reload(narrowed) && narrowed.OpenToken() == retained
                    && !both.Accepts(retained, removed.getId()), "partial reload invalidates only the removed map");
            wire.expect(map(home.getId()), "removed map returns resident while the retained map stays open");

            latePaidFieldCase(player, wire, home, fieldMap, narrowed, manager, adminField);
            check(manager.SetEventEnable(adminField, true), "reopen before deletion");
            await(narrowed::IsOpen, "field reopens");
            on(player, () -> check(player.TeleportImmediately(X + 17, Y + 17, fieldMap.getId(), false),
                    "resident before event deletion"));
            wire.expect(map(fieldMap.getId()), "resident enters the field before deletion");
            check(manager.ReloadAll(adminField, List.of(), () -> {}), "delete running field event");
            wire.expect(map(home.getId()), "deleted registration still returns its resident");
        } finally {
            manager.ReloadAll(adminField, List.of(), () -> {});
            manager.ReloadAll(name, List.of(), () -> {});
        }
        System.out.println("PASS field return after close/reload, disable, failed move, map removal, late paid receipt and deletion");
    }

    private void latePaidFieldCase(L1PcInstance pc, Peer wire, L1Map home, L1Map fieldMap,
            CFieldCycle event, CEventManager manager, String source) throws Exception {
        final String balance = "SELECT SUM(count) FROM character_items WHERE item_id=" + ADENA
                + " AND char_id=" + pc.getId();
        final int before = queryCount(balance);
        check(before > 0, "paid field fixture has a fare");
        final Object token = event.OpenToken();
        final var refundPrompt = new AtomicBoolean();
        db.afterReceiptCommit.set(() -> refundPrompt.set(manager.SetEventEnable(source, false)));
        on(pc, () -> {
            final var request = pc.PreparePaidTeleport(X + 17, Y + 17, fieldMap.getId(), false);
            check(request != null, "late paid move prepared");
            check(TeleportItemPayment.chargeFieldEntry(pc, ADENA, 1, request,
                    () -> event.Accepts(token, fieldMap.getId()),
                    () -> { throw new AssertionError("closed paid field admitted a player"); }), "paid receipt submitted");
        });
        await(refundPrompt::get, "the receipt committed and the field closed");
        await(() -> !pc.isItemTransferBusy(), "refund receipt and session continuation finish");
        drainReceipts(pc);
        check(refundPrompt.get() && pc.getMap() == home && !pc.isItemTransferBusy(),
                "closure after debit commit prevents late arrival");
        check(queryCount(balance) == before, "durable refund restores the fare");
        wire.absent(map(fieldMap.getId()), "late debit does not publish the closed destination");
    }

    private void reconnectCase(CIOServer server, L1PcInstance previous, Peer player, L1Map home) throws Exception {
        final long previousIdentity = world.smartIdOf(previous);
        final L1Map source = previous.getMap();
        on(previous, () -> {
            check(previous.getSharedReuseDelaysOfItems().UseDelayShareItem(REUSE_GROUP, 60_000),
                    "old session has an active reuse group");
            previous.TeleportToLocation(X, Y, DESTINATION, 0, 169, false, false);
        });
        player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "old session armed a delayed move");
        player.close();
        await(() -> previous.isLogoutComplete() && world.smartIdOf(previous) == 0L, "old session retires");
        // The synthetic actor implements its own logout and skips production disposal.
        previous.dispose();
        check(previous.getSharedReuseDelaysOfItems().GetReuseRemainTime(REUSE_GROUP) == 0,
                "production disposal clears reuse groups");
        try (var rejoined = new Peer(server.localAddress())) {
            final var current = bind(server, rejoined, 0, home, X, Y);
            check(world.smartIdOf(current) != previousIdentity && current.getId() == previous.getId(),
                    "reconnected player receives a new world identity");
            check(current.getSharedReuseDelaysOfItems().GetReuseRemainTime(REUSE_GROUP) == 0,
                    "reuse groups do not carry into the next session");
            rejoined.absent(map(DESTINATION), "old timer cannot publish map to the reconnected player");
            check(previous.getMap() == source && current.getMap() == home && !current.get_teleport(),
                    "disconnect cancels pending movement across object id reuse");
        }
    }

    private void itemPaymentCases(L1PcInstance pc, Peer player, L1Map home) throws Exception {
        execute("DELETE FROM character_items WHERE id BETWEEN " + SCROLL_OBJECT + " AND " + ADENA_SECOND);
        final var item = storeItem(pc, SCROLL, SCROLL_OBJECT, 4);
        final var firstAdena = storeItem(pc, ADENA, ADENA_FIRST, 600);
        final var secondAdena = storeItem(pc, ADENA, ADENA_SECOND, 634);
        on(pc, () -> {
            final var items = List.of(item, firstAdena, secondAdena);
            pc.getInventory().loadItems(items);
            for (var stored : items)
                CacheD.getInstance().registerLoadedItemOwner(pc.getId(), stored.getId());
        });
        installMap(SCROLL_MAP, 32734, 32841);
        L1WorldMap.getInstance().removeMap(SCROLL_MAP);
        useTravelScroll(pc);
        drainReceipts(pc);
        player.absent(map(SCROLL_MAP), "missing item destination never publishes map");
        check(storedScrolls() == 4 && item.getCount() == 4 && pc.getMap() == home,
                "missing terrain never debits");

        final var firstTerrain = installMap(SCROLL_MAP, 32734, 32841);
        final var fieldChecks = new AtomicInteger();
        on(pc, () -> {
            final var entry = pc.PreparePaidTeleport(32734, 32841, SCROLL_MAP, false);
            check(entry != null && l1j.server.server.model.item.function.TeleportItemPayment.chargeFieldEntry(
                    pc, SCROLL, 1, entry, () -> fieldChecks.getAndIncrement() == 0,
                    () -> { throw new AssertionError("closed field admitted a player"); }), "field entry queued while open");
        });
        drainReceipts(pc);
        player.absent(map(SCROLL_MAP), "field closed before its DB debit");
        check(fieldChecks.get() == 2 && storedScrolls() == 4 && item.getCount() == 4 && pc.getMap() == home,
                "field closing at charge time preserves location and item");
        execute("CREATE TRIGGER fixture_teleport_debit BEFORE UPDATE ON character_items FOR EACH ROW "
                + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture rejects travel scroll debit'");
        try {
            useTravelScroll(pc);
            drainReceipts(pc);
            check(storedScrolls() == 4 && item.getCount() == 4 && pc.getMap() == home && !pc.get_teleport(),
                    "SQL rollback does not move the player or consume the scroll");
        } finally {
            execute("DROP TRIGGER fixture_teleport_debit");
        }

        try (var blocker = db.getConnection()) {
            blocker.setAutoCommit(false);
            try (var query = blocker.createStatement(); var rows = query.executeQuery(
                    "SELECT id FROM character_items WHERE id=" + SCROLL_OBJECT + " FOR UPDATE")) {
                check(rows.next(), "fixture holds the item row");
            }
            try {
                useTravelScroll(pc);
                await(pc::isItemTransferBusy, "receipt waiting for item row");
                L1WorldMap.getInstance().removeMap(SCROLL_MAP);
                check(installMap(SCROLL_MAP, 32734, 32841) != firstTerrain, "public map generation replaced");
            } finally {
                blocker.rollback();
            }
        }
        drainReceipts(pc);
        player.absent(map(SCROLL_MAP), "recycled map with same number never enters");
        check(storedScrolls() == 4 && item.getCount() == 4 && pc.getMap() == home,
                "preimage lock waits for map change before actual debit");

        try (var blocker = db.getConnection()) {
            blocker.setAutoCommit(false);
            try (var query = blocker.createStatement(); var rows = query.executeQuery(
                    "SELECT id FROM character_items WHERE id=" + SCROLL_OBJECT + " FOR UPDATE")) {
                check(rows.next(), "fixture holds the scroll before death");
            }
            try {
                useTravelScroll(pc);
                await(pc::isItemTransferBusy, "dying player's receipt waits for the item row");
                on(pc, () -> pc.setDead(true));
            } finally {
                blocker.rollback();
            }
        }
        drainReceipts(pc);
        player.absent(map(SCROLL_MAP), "the pending paid move cannot carry a corpse");
        check(storedScrolls() == 4 && item.getCount() == 4 && pc.getMap() == home,
                "death before the write aborts the receipt");
        on(pc, () -> pc.setDead(false));

        db.dropNextReceiptAck.set(true);
        on(pc, () -> {
            CS_ItemUse.handle(pc.getNetConnection(), SCROLL_OBJECT, 0, 0, 0, null, 0);
            CS_ItemUse.handle(pc.getNetConnection(), SCROLL_OBJECT, 0, 0, 0, null, 0);
        });
        drainReceipts(pc);
        player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "paid item starts only after the receipt");
        player.expect(map(SCROLL_MAP), "paid item publishes destination");
        player.expect(TeleportTransitionRegression::unlock, "paid teleport unlock");
        check(db.droppedReceiptAcks.get() == 1 && storedScrolls() == 3 && item.getCount() == 3
                && pc.getMapId() == SCROLL_MAP, "lost commit acknowledgement recovers one debit and move");
        player.absent(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "recovered receipt does not schedule a second move");

        on(pc, () -> check(pc.TeleportImmediately(X, Y, HOME, false), "return home before late map change"));
        player.expect(map(HOME), "returned after paid move");
        player.expect(TeleportTransitionRegression::unlock, "return unlock");
        useTravelScroll(pc);
        player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "confirmed debit starts delayed teleport");
        on(pc, () -> {
            L1WorldMap.getInstance().removeMap(SCROLL_MAP);
            try { installMap(SCROLL_MAP, 32734, 32841); }
            catch (ReflectiveOperationException e) { throw new AssertionError(e); }
        });
        player.expect(TeleportTransitionRegression::unlock, "post-commit refusal unlock");
        player.absent(map(SCROLL_MAP), "world change after debit still cannot send player to replacement map");
        check(storedScrolls() == 2 && item.getCount() == 2 && pc.getMap() == home && !pc.get_teleport(),
                "post-commit refusal leaves one settled debit and original location");
        on(pc, () -> {
            check(!TeleportItemPayment.chargePortal(pc, ADENA, 1500, 32734, 32841, SCROLL_MAP),
                    "cannot enter the paid portal without enough fare");
            check(TeleportItemPayment.chargePortal(pc, ADENA, 1000, 32734, 32841, SCROLL_MAP),
                    "valid paid portal uses the same durable guard");
        });
        drainReceipts(pc);
        player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "paid portal start");
        player.expect(map(SCROLL_MAP), "paid portal arrives");
        player.expect(TeleportTransitionRegression::unlock, "paid portal unlock");
        check(storedScrolls() == 2 && item.getCount() == 2
                && queryCount("SELECT SUM(count) FROM character_items WHERE id IN (" + ADENA_FIRST + "," + ADENA_SECOND + ")") == 234,
                "paid portal debits 1,000 adena across both stacks");
        on(pc, () -> TeleportItemPayment.useExact(pc, item, 2, X, Y, HOME, false));
        drainReceipts(pc);
        player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "fixed stack payment starts");
        player.expect(map(HOME), "fixed stack payment arrives");
        player.expect(TeleportTransitionRegression::unlock, "fixed stack payment unlock");
        check(queryCount("SELECT COUNT(*) FROM character_items WHERE id=" + SCROLL_OBJECT) == 0
                && pc.getInventory().GetByServerID(SCROLL_OBJECT) == null,
                "exact-stack payment removes the depleted item in DB and memory");
        System.out.println("PASS paid teleport: missing terrain, rollback, blocked row, map recycle, lost commit ACK, duplicate and post-commit refusal");
    }

    private void itemReuseCases(L1PcInstance pc, L1PcInstance other) throws Exception {
        final var first = storeItem(pc, 40879, REUSE_FIRST, 2);
        final var second = storeItem(pc, 40860, REUSE_SECOND, 1);
        final var reuse = pc.getSharedReuseDelaysOfItems();
        final var firstTemplate = (L1EtcItem) first.getItem();
        check(firstTemplate.get_delayid() == REUSE_GROUP && second.getItem().get_delayid() == REUSE_GROUP,
                "two actual item classes share a group");
        on(pc, () -> {
            pc.setMaxHp(100);
            pc.setCurrentHp(100);
            final var items = List.of(first, second);
            pc.getInventory().loadItems(items);
            for (var item : items) CacheD.getInstance().registerLoadedItemOwner(pc.getId(), item.getId());
        });
        // Also exercise the wall-clock last-used path without changing shipped item data.
        final int originalDelayEffect = firstTemplate.get_delayEffect();
        firstTemplate.set_delayEffect(60);
        try {
            execute("CREATE TRIGGER fixture_reuse_debit BEFORE UPDATE ON character_items FOR EACH ROW "
                    + "SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='fixture rejects grouped scroll debit'");
            try {
                on(pc, () -> useItem(pc, REUSE_FIRST));
                drainReceipts(pc);
                check(first.getCount() == 2 && first.getLastUsed() == null
                        && reuse.GetReuseRemainTime(REUSE_GROUP) == 0, "rollback leaves item, timestamp and group ready");
            } finally {
                execute("DROP TRIGGER fixture_reuse_debit");
            }

            final int acksDropped = db.droppedReceiptAcks.get();
            try (var blocker = db.getConnection()) {
                blocker.setAutoCommit(false);
                try (var query = blocker.createStatement(); var rows = query.executeQuery(
                        "SELECT id FROM character_items WHERE id=" + REUSE_FIRST + " FOR UPDATE")) {
                    check(rows.next(), "grouped scroll debit is locked");
                }
                try {
                    db.dropNextReceiptAck.set(true);
                    on(pc, () -> {
                        useItem(pc, REUSE_FIRST);
                        check(pc.isItemTransferBusy(), "first use awaits its DB result");
                        useItem(pc, REUSE_FIRST);
                        useItem(pc, REUSE_SECOND);
                        check(first.getCount() == 2 && second.getCount() == 1
                                && reuse.GetReuseRemainTime(REUSE_GROUP) == 0,
                                "pending receipt blocks both clicks before the cooldown starts");
                    });
                } finally {
                    blocker.rollback();
                }
            }
            drainReceipts(pc);
            on(pc, () -> {
                check(first.getCount() == 1 && first.getLastUsed() != null
                        && reuse.GetReuseRemainTime(REUSE_GROUP) > 0,
                        "commit replay publishes one debit, persistent last use and shared cooldown");
                useItem(pc, REUSE_SECOND);
            });
            drainReceipts(pc);
            check(db.droppedReceiptAcks.get() == acksDropped + 1 && second.getCount() == 1
                    && other.getSharedReuseDelaysOfItems().GetReuseRemainTime(REUSE_GROUP) == 0,
                    "lost ACK replays once and the restriction applies to both items of just this PC");
            check(queryCount("SELECT COUNT(*) FROM character_items WHERE id=" + REUSE_FIRST
                    + " AND count=1 AND last_used IS NOT NULL") == 1, "last-use field remains persisted");
        } finally {
            firstTemplate.set_delayEffect(originalDelayEffect);
        }
        await(() -> reuse.GetReuseRemainTime(REUSE_GROUP) == 0, "shared group expires");
        on(pc, () -> useItem(pc, REUSE_SECOND));
        drainReceipts(pc);
        check(pc.getInventory().GetByServerID(REUSE_SECOND) == null, "second item works after expiry");
        await(() -> reuse.GetReuseRemainTime(REUSE_GROUP) == 0, "last unit's group expires");
        on(pc, () -> {
            final int extraGroup = 7;
            check(reuse.UseDelayShareItem(extraGroup, 30_000), "start a long group for lifecycle checks");
            pc.setDead(true);
            useItem(pc, REUSE_FIRST);
            check(!pc.isItemTransferBusy() && reuse.GetReuseRemainTime(extraGroup) > 0 && first.getCount() == 1,
                    "dead player cannot use items and existing group stays active");
            pc.setDead(false);
            final int previousClass = pc.getClassId();
            pc.setClassId(L1PcInstance.CLASSID_ELF_MALE);
            check(reuse.GetReuseRemainTime(extraGroup) > 0, "class change preserves the active group");
            pc.setClassId(previousClass);
            check(pc.TeleportImmediately(X, Y, HOME) && reuse.GetReuseRemainTime(extraGroup) == 0,
                    "teleport still clears the reuse state as part of the owner reset");
        });
        System.out.println("PASS shared item reuse: two item classes, SQL rollback, pending duplicates, lost ACK, last used and owner reset");
    }

    private void potionAndCloakCases(L1PcInstance pc) throws Exception {
        final var potion = storeItem(pc, 40010, POTION_OBJECT, 1);
        final var cloak = storeItem(pc, 20077, CLOAK_OBJECT, 1);
        final var potionTable = L1HealingPotion.class.getDeclaredField("_dataMap");
        potionTable.setAccessible(true);
        final Object oldTable = potionTable.get(null);
        final var table = new Int2ObjectOpenHashMap<L1HealingPotion>();
        table.put(potion.getItemId(), new L1HealingPotion());
        potionTable.set(null, table);
        try {
            on(pc, () -> {
                final var items = List.of(potion, cloak);
                pc.getInventory().loadItems(items);
                for (var item : items) CacheD.getInstance().registerLoadedItemOwner(pc.getId(), item.getId());
                pc.setSkillEffect(L1SkillId.DECAY_POTION, 10_000);
                check(pc.hasSkillEffect(L1SkillId.DECAY_POTION), "potion-blocking effect active");
                useItem(pc, POTION_OBJECT);
                check(potion.getCount() == 1
                        && pc.getSharedReuseDelaysOfItems().GetReuseRemainTime(potion.getItem().get_delayid()) == 0,
                        "rejected healing potion has no item debit or cooldown");
                pc.killSkillEffectTimer(L1SkillId.DECAY_POTION);

                pc.setSkillEffect(L1SkillId.DESPERADO, 10_000);
                check(pc.hasSkillEffect(L1SkillId.DESPERADO), "invisibility-blocking effect active");
                useItem(pc, CLOAK_OBJECT);
                check(cloak.isEquipped() && !pc.isInvisble() && pc.isInvisDelay(), "cloak still sets its invisibility delay");
                useItem(pc, CLOAK_OBJECT);
                pc.killSkillEffectTimer(L1SkillId.DESPERADO);
                pc.clearInvisDelay();
            });
        } finally {
            potionTable.set(null, oldTable);
        }
        drainReceipts(pc);
        System.out.println("PASS healing potion refusal and equipped cloak invisibility delay");
    }

    private static void useItem(L1PcInstance pc, int objectId) {
        CS_ItemUse.handle(pc.getNetConnection(), objectId, 0, 0, 0, null, 0);
    }

    private static L1ItemInstance storeItem(L1PcInstance pc, int itemId, int objectId, int count) throws SQLException {
        final var item = new L1ItemInstance(CObjectDB.GetItem(itemId), count);
        item.setId(objectId);
        item.getLastStatus().updateAll();
        MySqlCharactersItemStorage.storeSnapshot(MySqlCharactersItemStorage.ItemSnapshot.capture(item, pc.getId()));
        return item;
    }

    private void useTravelScroll(L1PcInstance pc) throws Exception {
        on(pc, () -> CS_ItemUse.handle(pc.getNetConnection(), SCROLL_OBJECT, 0, 0, 0, null, 0));
    }

    private void drainReceipts(L1PcInstance pc) throws Exception {
        check(CacheD.getInstance().flushAll(5_000), "item receipt and replay drain");
        on(pc, () -> {});
    }

    private void execute(String sql) throws SQLException {
        try (var con = db.getConnection(); var query = con.createStatement()) { query.execute(sql); }
    }

    private int storedScrolls() throws SQLException {
        return queryCount("SELECT count FROM character_items WHERE id=" + SCROLL_OBJECT);
    }

    private int queryCount(String sql) throws SQLException {
        try (var con = db.getConnection(); var query = con.createStatement();
             var rows = query.executeQuery(sql)) {
            check(rows.next(), "paid item count returned by database");
            return rows.getInt(1);
        }
    }

    private void crowdedLanding(L1Map home, L1Map destination) {
        var occupants = new ArrayList<L1PcInstance>();
        var mover = occupant(881000, home, X, Y);
        try {
            for (int x = X - 2; x <= X + 2; x++) {
                for (int y = Y - 2; y <= Y + 2; y++) {
                    occupants.add(occupant(881001 + occupants.size(), destination, x, y));
                }
            }
            check(CCharacterTeleport.relocateForRestart(mover, X, Y, destination.getId()),
                    "shared portal can still land when the nearest 25 tiles are full");
            check(Math.max(Math.abs(mover.getX() - X), Math.abs(mover.getY() - Y)) == 3
                    && occupancy.getOccupier(destination.getId(), mover.getX(), mover.getY()) == mover.getId(),
                    "crowded portal claims the nearest available ring");
        } finally {
            occupants.forEach(world::removeObject);
            world.removeObject(mover);
        }
    }

    private L1PcInstance occupant(int id, L1Map map, int x, int y) {
        var pc = new L1PcInstance();
        pc.setId(id);
        pc.setName("teleporttest" + id);
        pc.setMap(map);
        pc.setX(x);
        pc.setY(y);
        world.storeAndEnterWorld(pc);
        return pc;
    }

    private void actionCases(L1PcInstance pc, L1PcInstance old, L1PcInstance next, Peer player,
            Peer oldViewer, Peer newViewer, L1Map home, L1Map destination) throws Exception {
        await(() -> old.knownsObject(pc), "original viewer knows player");
        final var followerTemplate = new L1Npc();
        followerTemplate.set_npcId(880770);
        followerTemplate.set_name("follower fixture");
        followerTemplate.set_hp(10);
        final var follower = new L1NpcInstance(followerTemplate);
        follower.setMaster(pc);
        follower.setId(880770);
        follower.setMap(home);
        follower.setX(X + 2);
        follower.setY(Y);
        world.storeAndEnterWorld(follower);
        pc.addPet(follower);
        try {
            Thread.sleep(75);
            player.frames.clear();
            oldViewer.frames.clear();
            newViewer.frames.clear();
            on(pc, () -> {
                pc.TeleportToLocation(-1, Y, DESTINATION, 5, 169, false, false);
                check(!pc.get_teleport() && pc.getMap() == home && pc.getEinhasadBlessper() == 0,
                        "invalid bounds leave the player and blessing unchanged");
                check(!pc.TeleportImmediately(X, Y, 32000), "missing terrain rejected");
            });
            player.expect(TeleportTransitionRegression::unlock, "unlock on invalid request");
            player.absent(map(DESTINATION), "failed request never publishes destination");
            check(old.knownsObject(pc) && follower.getMap() == home && occupancy.getOccupier(HOME, X, Y) == pc.getId(),
                    "failed request preserves source occupancy, follower, and viewer");

            final var members = world.getVisibleObjects(DESTINATION);
            final var conflict = new L1NpcInstance(followerTemplate);
            conflict.setId(pc.getId());
            members.put(pc.getId(), conflict);
            try {
                on(pc, () -> check(!pc.TeleportImmediately(X, Y, DESTINATION, false),
                        "destination registry refuses a conflicting identity"));
                player.expect(TeleportTransitionRegression::unlock, "registry refusal unlock");
                player.absent(map(DESTINATION), "registry refusal has no map reset");
                check(occupancy.getOccupier(DESTINATION, X, Y) == 0
                        && occupancy.getOccupier(HOME, X, Y) == pc.getId() && old.knownsObject(pc),
                        "registry refusal rolls back the claimed landing and preserves source");
            } finally {
                members.remove(pc.getId(), conflict);
            }

            on(pc, () -> {
                pc.TeleportToLocation(X + 1, Y, DESTINATION, 5, 169, false, true);
                int epoch = pc.teleportTimerEpoch();
                check(pc.get_teleport() && pc.getEinhasadBlessper() == 0, "admission leaves blessing unchanged");
                pc.OnTeleport(pc.getSessionStamp(), epoch - 1);
                pc.RejectTeleportRequest();
                check(pc.get_teleport() && pc.teleportTimerEpoch() == epoch, "stale completion cannot clear the new one");
            });
            player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "start packet");
            player.expect(map(DESTINATION), "map reset after successful relocation");
            player.expect(TeleportTransitionRegression::unlock, "unlock after map reset");
            await(() -> !pc.get_teleport() && follower.getMap() == destination, "player and pet finish relocation");
            oldViewer.expect(p -> removed(p, pc.getId()), "old viewer receives departure");
            await(() -> next.knownsObject(pc) && !old.knownsObject(pc), "destination viewer activation");
            check(pc.getMap() == destination && pc.getEinhasadBlessper() == 5 && pc.getClanBuffMap() == DESTINATION,
                    "destination blessing added once");
            check(occupancy.getOccupier(DESTINATION, X + 1, Y) == next.getId()
                    && occupancy.getOccupier(DESTINATION, pc.getX(), pc.getY()) == pc.getId()
                    && occupancy.getOccupier(HOME, X, Y) == 0,
                    "shared landing chooses free tile without disturbing another player");

            on(pc, () -> check(pc.TeleportImmediately(X + 12, Y + 12, DESTINATION), "immediate same map"));
            player.expect(map(DESTINATION), "same-map client reset");
            player.expect(TeleportTransitionRegression::unlock, "immediate completion unlock");
            check(pc.getEinhasadBlessper() == 5, "repeat teleport cannot stack clan blessing");

            on(pc, () -> {
                pc.TeleportToLocation(X, Y, HOME, 0, 169, false, false);
                final int obsolete = pc.teleportTimerEpoch();
                check(pc.TeleportImmediately(pc.getX(), pc.getY(), DESTINATION, false), "forced move supersedes timer");
                pc.OnTeleport(pc.getSessionStamp(), obsolete);
                check(!pc.get_teleport() && occupancy.getOccupier(DESTINATION, pc.getX(), pc.getY()) == pc.getId(),
                        "same-tile force keeps occupancy and invalidates the original deadline");
            });
            player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "superseded move start");
            player.expect(map(DESTINATION), "forced move reset");
            player.expect(TeleportTransitionRegression::unlock, "forced move unlock");
            player.absent(map(HOME), "superseded destination is never published");

            final int retiredId = 99;
            var retired = installMap(retiredId);
            on(pc, () -> {
                pc.TeleportToLocation(X, Y, retired.getId(), 0, 169, false, false);
                L1WorldMap.getInstance().removeMap(retiredId);
                try { installMap(retiredId); }
                catch (ReflectiveOperationException e) { throw new AssertionError(e); }
            });
            player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "stale attempt start");
            player.expect(TeleportTransitionRegression::unlock, "stale terrain rejection unlock");
            player.absent(map(retiredId), "recycled numeric map is not accepted");
            check(pc.getMap() == destination && pc.getEinhasadBlessper() == 5,
                    "recycled map keeps location and buff");

            var zones = new CInstantZoneManager<String>(1);
            var closing = zones.tryOpen(HOME, -1, 91, 91);
            check(closing != null, "fixture clone admission");
            closing.bind("test room");
            on(pc, () -> {
                pc.TeleportToLocation(X, Y, closing.mapId(), 0, 169, false, false);
                closing.close(() -> {});
            });
            player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "closing lease attempt start");
            player.expect(TeleportTransitionRegression::unlock, "closing lease rejection unlock");
            player.absent(map(HOME), "closed lease emits no base map reset");

            on(pc, () -> {
                pc.TeleportToLocation(X, Y, HOME, 0, 169, false, false);
                pc.setDead(true);
            });
            player.expect(p -> opcode(p) == Opcodes.S_REQUEST_SUMMON, "death race attempt start");
            player.expect(TeleportTransitionRegression::unlock, "death race releases pending move");
            player.absent(map(HOME), "delayed move cannot relocate the corpse");
            on(pc, () -> pc.setDead(false));

            var activeRoom = zones.tryOpen(HOME, -1, 92, 92);
            check(activeRoom != null, "next room remains usable");
            activeRoom.bind("active room");
            try {
                on(pc, () -> check(pc.TeleportImmediately(X, Y, activeRoom.mapId(), false), "live instance admission"));
                player.expect(map(HOME), "instance base map reset");
                player.expect(TeleportTransitionRegression::unlock, "instance entry unlock");
                await(() -> pc.getMap() == activeRoom.map() && follower.getMap() == activeRoom.map(),
                        "player and follower share the exact live instance");
            } finally {
                activeRoom.close(() -> {});
            }

            world.removeObject(follower);
            check(!CCharacterTeleport.TeleportNpc(follower, X, Y, home, 6) && follower.getHeading() != 6,
                    "retired NPC cannot change heading or enter another map");
            on(pc, () -> check(pc.TeleportImmediately(X, Y, HOME), "return home"));
            player.expect(map(HOME), "origin map reset");
            player.expect(TeleportTransitionRegression::unlock, "return unlock");
            check(pc.getMap() == home && pc.getEinhasadBlessper() == 0 && pc.getClanBuffMap() == -1
                    && (pc.groundSightEpoch() & 1) == 1, "return clears buff and restores ground sight");
        } finally {
            pc.removePet(follower);
            world.removeObject(follower);
        }
    }

    private static L1Map installMap(int id) throws ReflectiveOperationException {
        return installMap(id, X, Y);
    }

    @SuppressWarnings("unchecked")
    private static L1Map installMap(int id, int x, int y) throws ReflectiveOperationException {
        var field = L1WorldMap.class.getDeclaredField("_maps");
        field.setAccessible(true);
        var maps = (Map<Integer, L1Map>) field.get(L1WorldMap.getInstance());
        boolean home = id == HOME;
        var tiles = new byte[home ? 512 : 80][home ? 260 : 80];
        for (byte[] row : tiles) Arrays.fill(row, (byte) 3);
        var map = new L1V1Map(id, tiles, x - 20, y - (home ? 220 : 20),
                false, true, true, true, true, true, true, true, true, true, true, false);
        maps.put(id, map);
        return map;
    }

    private L1PcInstance bind(CIOServer server, Peer peer, int seat, L1Map map, int x, int y) throws Exception {
        final var field = CIOServer.class.getDeclaredField("sockets");
        field.setAccessible(true);
        final var endpoint = Class.forName("l1j.server.server.model.network.core.connection.CIOSocket")
                .getDeclaredMethod("transportAddress");
        endpoint.setAccessible(true);
        CUserSocket match = null;
        synchronized (server) {
            for (Object candidate : (Set<?>) field.get(server)) {
                var address = (InetSocketAddress) endpoint.invoke(candidate);
                if (address.getPort() == peer.socket.getLocalPort()) match = (CUserSocket) candidate;
            }
        }
        final CUserSocket socket = match;
        check(socket != null && socket.getActiveChar() == null && socket.isConnected(), "fixture transport publication");
        final var bound = new CompletableFuture<L1PcInstance>();
        cio.completeOnShard(socket.affinityShard(), () -> {
            var pc = population.bind(socket, seat);
            pc.setMap(map);
            pc.setX(x);
            pc.setY(y);
            world.addVisibleObject(pc);
            cio.registerPc(pc);
            bound.complete(pc);
        }, failure -> { if (failure != null) bound.completeExceptionally(failure); });
        return bound.get(5, TimeUnit.SECONDS);
    }

    private void on(L1PcInstance pc, Runnable action) throws Exception {
        final var done = new CompletableFuture<Void>();
        cio.completeSession(pc.getNetConnection(), action, failure -> {
            if (failure == null) done.complete(null);
            else done.completeExceptionally(failure);
        });
        done.get(5, TimeUnit.SECONDS);
    }

    private static int opcode(byte[] body) { return body[0] & 255; }
    private static boolean unlock(byte[] body) { return opcode(body) == Opcodes.S_PARALYSE && body.length > 1 && body[1] == 7; }
    private static boolean removed(byte[] body, int id) {
        return opcode(body) == Opcodes.S_REMOVE_OBJECT && body.length >= 5
                && ByteBuffer.wrap(body).order(ByteOrder.LITTLE_ENDIAN).getInt(1) == id;
    }
    private static Predicate<byte[]> map(int id) {
        byte[] expected = SC_MAP_ID.encodeFields(id, false);
        return bytes -> Arrays.equals(expected, bytes);
    }
    private static void await(BooleanSupplier condition, String description) throws InterruptedException {
        await(condition, 5, description);
    }

    private static void await(BooleanSupplier condition, int seconds, String description) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(seconds);
        while (!condition.getAsBoolean() && System.nanoTime() < deadline) Thread.sleep(5);
        check(condition.getAsBoolean(), description);
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }

    private static final class ReceiptPool extends HikariDataSource {
        private final AtomicBoolean dropNextReceiptAck = new AtomicBoolean();
        private final AtomicInteger droppedReceiptAcks = new AtomicInteger();
        private final AtomicInteger mailHeaderQueries = new AtomicInteger();
        private final AtomicInteger boardHeaders = new AtomicInteger();
        private final AtomicInteger boardBodies = new AtomicInteger();
        private final AtomicInteger boardSqlOnOwner = new AtomicInteger();
        private final AtomicReference<Runnable> beforeReceiptCommit = new AtomicReference<>();
        private final AtomicReference<Runnable> afterReceiptCommit = new AtomicReference<>();

        ReceiptPool(HikariConfig config) { super(config); }

        @Override public Connection getConnection() throws SQLException {
            final var delegate = super.getConnection();
            return (Connection) Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[] {Connection.class},
                    new java.lang.reflect.InvocationHandler() {
                        private boolean receipt;

                        @Override public Object invoke(Object proxy, java.lang.reflect.Method method, Object[] args)
                                throws Throwable {
                            final String name = method.getName();
                            if (name.equals("prepareStatement") && args[0] instanceof String sql) {
                                if (sql.stripLeading().startsWith("INSERT INTO cached_transaction_receipts")) receipt = true;
                                if (sql.startsWith("SELECT item_object_id,isCheck,date,sender,subject"))
                                    mailHeaderQueries.incrementAndGet();
                                if (sql.contains("board_posts") && CIOThreadCallback.currentShardIndex() >= 0)
                                    boardSqlOnOwner.incrementAndGet();
                                if (sql.startsWith("SELECT id,name,date,title FROM board_posts"))
                                    boardHeaders.incrementAndGet();
                                if (sql.startsWith("SELECT id,name,date,title,content FROM board_posts"))
                                    boardBodies.incrementAndGet();
                            }
                            final boolean completing = name.equals("commit") || name.equals("setAutoCommit")
                                    && Boolean.TRUE.equals(args[0]);
                            try {
                                if (completing && receipt) {
                                    final Runnable hook = beforeReceiptCommit.getAndSet(null);
                                    if (hook != null) hook.run();
                                }
                                final Object result = method.invoke(delegate, args);
                                if (completing && receipt) {
                                    final Runnable hook = afterReceiptCommit.getAndSet(null);
                                    if (hook != null) hook.run();
                                }
                                if (completing && receipt && dropNextReceiptAck.compareAndSet(true, false)) {
                                    droppedReceiptAcks.incrementAndGet();
                                    throw new SQLException("Fixture lost durable travel receipt acknowledgement", "08S01");
                                }
                                return result;
                            } catch (InvocationTargetException failure) {
                                throw failure.getCause();
                            }
                        }
                    });
        }
    }

    private static final class Peer implements AutoCloseable {
        final Socket socket = new Socket();
        final LinkedBlockingQueue<byte[]> frames = new LinkedBlockingQueue<>();
        final DataInputStream input;
        private final SelectorTransportTest.ScalarClient outbound;

        Peer(InetSocketAddress addr) throws Exception {
            socket.connect(addr, 4_000);
            socket.setSoTimeout(4_000);
            input = new DataInputStream(socket.getInputStream());
            check(Arrays.equals(Opcodes.S_KEYBYTES, read()), "cipher handshake");
            outbound = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
            socket.setSoTimeout(0);
            Thread.startVirtualThread(() -> {
                var codec = new SelectorTransportTest.ScalarClient(Opcodes.getSeed());
                try {
                    while (!socket.isClosed()) frames.add(codec.fromServer(read()));
                } catch (IOException e) {
                    if (!socket.isClosed() && !(e instanceof EOFException)) throw new IllegalStateException(e);
                }
            });
        }

        void boardRequest(int opcode, int board, int id) throws IOException {
            send(ByteBuffer.allocate(9).order(ByteOrder.LITTLE_ENDIAN)
                    .put((byte) opcode).putInt(board).putInt(id).array());
        }

        void writeArticle(int board, String title, String body) throws IOException {
            var ms949 = Charset.forName("MS949");
            byte[] titleBytes = title.getBytes(ms949), bodyBytes = body.getBytes(ms949);
            send(ByteBuffer.allocate(7 + titleBytes.length + bodyBytes.length).order(ByteOrder.LITTLE_ENDIAN)
                    .put((byte) Opcodes.C_BOARD_WRITE).putInt(board).put(titleBytes).put((byte) 0)
                    .put(bodyBytes).put((byte) 0).array());
        }

        private void send(byte[] body) throws IOException {
            byte[] data = outbound.toServer(body);
            byte[] frame = ByteBuffer.allocate(2 + data.length).order(ByteOrder.LITTLE_ENDIAN)
                    .putShort((short) (2 + data.length)).put(data).array();
            socket.getOutputStream().write(frame);
            socket.getOutputStream().flush();
        }

        private byte[] read() throws IOException {
            int length = (input.readUnsignedByte() | input.readUnsignedByte() << 8) - 2;
            if (length <= 0) throw new IOException("invalid frame");
            byte[] frame = input.readNBytes(length);
            if (frame.length != length) throw new EOFException("truncated frame");
            return frame;
        }

        void expect(Predicate<byte[]> predicate, String label) throws InterruptedException {
            check(find(predicate, 3500), label);
        }

        void absent(Predicate<byte[]> predicate, String label) throws InterruptedException {
            check(!find(predicate, 250), label);
        }

        private boolean find(Predicate<byte[]> predicate, int ms) throws InterruptedException {
            long until = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(ms);
            for (long left; (left = until - System.nanoTime()) > 0;) {
                byte[] frame = frames.poll(left, TimeUnit.NANOSECONDS);
                if (frame == null) return false;
                if (predicate.test(frame)) return true;
            }
            return false;
        }

        @Override public void close() throws IOException { socket.close(); }
    }
}
