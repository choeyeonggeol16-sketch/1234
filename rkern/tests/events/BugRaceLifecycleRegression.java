package l1j.server.server.model.world.event.bugrace;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.IdFactory;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.character.animation.NpcSpeedData;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.shop.ShopTable;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.storage.CacheD;

/** A disposable Net.sql database and the production runner timers. */
public final class BugRaceLifecycleRegression {
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected disposable Net.sql JDBC URL");
        Config.STANDBY_SERVER = true;
        Config.CACHE_MAP_FILES = true;
        final var config = new HikariConfig();
        config.setJdbcUrl(args[0]);
        config.setUsername("root");
        config.setMaximumPoolSize(6);
        try (var pool = new HikariDataSource(config)) {
            final Field factory = field(DatabaseFactory.class, "DATABASE_POOL");
            factory.set(null, pool);
            try {
                race(pool);
            } finally {
                CInstanceWork.stopAccepting();
                check(CInstanceWork.awaitDrained(5, TimeUnit.SECONDS), "race workers drain");
                check(CacheD.getInstance().shutdown(5_000), "race persistence drains");
                final var cio = CIOThreadCallback.getInstance();
                cio.shutdown();
                check(cio.awaitTermination(5, TimeUnit.SECONDS), "CIO owners drain");
                factory.set(null, null);
            }
        }
        System.out.println("PASS BugRace partial initialization, sale fence, five runners, exact finish, pause and rejected admission");
    }

    private static void race(HikariDataSource pool) throws Exception {
        NpcSpeedData.do_load();
        check(CSpriteTimingTable.getInstance().reloadSprites(), "load racer sprite timings");
        final byte[][] terrain = new byte[128][128];
        for (byte[] row : terrain) java.util.Arrays.fill(row, (byte) 3);
        L1WorldMap.getInstance().addMap(new L1V1Map(4, terrain, 33460, 32800,
                false, true, true, true, true, true, true, true, true, true, true, false));
        final CBugRace race = CBugRace.getInstance();
        final Field settings = field(CBugRace.class, "settings");
        final var settingsType = settings.getType().getDeclaredConstructor(
                int.class, double.class, double[].class, boolean.class, int.class);
        settingsType.setAccessible(true);
        settings.set(null, settingsType.newInstance(250, 1.2, new double[]{10, 9, 8, 7, 6}, false, 100));
        race.Init(System.currentTimeMillis());
        field(CBugRace.class, "_nextRaceTime").setLong(race, 0L);
        final Field phase = field(CBugRace.class, "_executeStatus");
        final Field currentId = field(IdFactory.class, "_curId");
        final IdFactory ids = IdFactory.getInstance();
        final int originalId = currentId.getInt(ids);
        final int objects = CWorld.getInstance().objectCount();
        final int previousRound = race._round;
        try {
            currentId.setInt(ids, Integer.MAX_VALUE - 2);
            tick(race);
            check(race._round == previousRound && phase.getInt(race) == CBugRace.EXECUTE_STATUS_NONE
                    && CWorld.getInstance().objectCount() == objects, "partial setup cleans NPCs and keeps the round number");
        } finally {
            currentId.setInt(ids, originalId + 2);
        }
        tick(race);
        check(race._round == previousRound + 1 && phase.getInt(race) == CBugRace.EXECUTE_STATUS_PREPARE,
                "retry initializes one complete round");
        tick(race);
        check(race.getBugState() == 0 && race.getTotalTicketCount() == 100, "successful setup opens five lanes");

        final int pack = ShopTable.getInstance().get(70035).getSellingItems().get(5).getItemId();
        final int ticketId = ShopTable.getInstance().get(70035).getSellingItems().getFirst().getItemId();
        final var ticket = CObjectDB.GetItem(ticketId);
        check(race.ReserveSale(new int[]{pack}, new int[]{Integer.MAX_VALUE}) == null, "overflow refused before debit");
        final var reservation = race.ReserveSale(new int[]{pack}, new int[]{20_000});
        check(reservation != null, "already expanded bundle quantity is reserved");
        field(CBugRace.class, "_ticketSellRemainTime").setInt(race, 0);
        tick(race);
        check(phase.getInt(race) == CBugRace.EXECUTE_STATUS_READY && race.getBugState() == 1
                && race.ReserveSale(new int[]{pack}, new int[]{20_000}) == null,
                "closing denies new buys while an earlier receipt remains pending");
        reservation.Complete(true);
        reservation.Complete(true);
        check(race.getTotalTicketCount() == 20_100, "confirmed bundle counts actual units once");
        tick(race);
        check(phase.getInt(race) == CBugRace.EXECUTE_STATUS_STANDBY, "settled receipts allow start");

        field(CBugRace.class, "_raceWatingTime").setInt(race, 0);
        for (int lane = 0; lane < 5; lane++) race.setSpeed(lane, 1);
        tick(race);
        final var actors = (L1NpcInstance[]) field(CBugRace.class, "_littleBugBear").get(race);
        race.Deactivate();
        final int pausedX = actors[0].getX(), pausedY = actors[0].getY();
        Thread.sleep(225L);
        check(actors[0].getX() == pausedX && actors[0].getY() == pausedY, "disable fences queued movement");
        final Method finish = method(CBugRace.class, "GoalIn", int.class, int.class);
        synchronized (race) { finish.invoke(race, 0, previousRound); }
        check(race._ranking == 0, "old race cannot finish the new lane");
        race.Init(System.currentTimeMillis());
        await(() -> {
            synchronized (race) { return race._complete; }
        }, "five resumed runners finish");
        synchronized (race) {
            for (int lane = 0; lane < 5; lane++) finish.invoke(race, lane, race._round);
            check(race._ranking == 5, "duplicate arrivals leave the result unchanged");
        }
        check(race.awaitPersistence(8_000), "results reach CacheD");
        try (var con = pool.getConnection(); var sql = con.createStatement();
                var row = sql.executeQuery("SELECT total_ticket_count,total_price FROM bug_history WHERE round=" + race._round)) {
            check(row.next() && row.getInt(1) == 20_100 && row.getInt(2) == 10_050_000 && !row.next(),
                    "one durable result with the settled stake");
        }
        for (int i = 0; i < 7; i++) tick(race);
        check(phase.getInt(race) == CBugRace.EXECUTE_STATUS_NONE
                && CWorld.getInstance().objectCount() == objects, "round retirement removes the five actors");
        CObjectDB.ReloadItem();
        check(ticket != null && CObjectDB.GetItem(ticketId) == ticket && CObjectDB.GetItem(pack) == null,
                "hot reload keeps issued cash-out tickets and releases the display-only bundle");

        CInstanceWork.stopAccepting();
        final long now = System.currentTimeMillis();
        field(CBugRace.class, "nextRunAtMs").setLong(race, now);
        check(race.DoTickAction(now) == now + 1_000L, "rejected race work backs off by one second");
        race.Stop();
    }

    private static void tick(CBugRace race) throws Exception {
        field(CBugRace.class, "nextRunAtMs").setLong(race, 0L);
        final int epoch = field(CBugRace.class, "clockEpoch").getInt(race);
        method(CBugRace.class, "TimerCalled", int.class).invoke(race, epoch);
    }

    private static void await(BooleanSupplier ready, String description) throws InterruptedException {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(18);
        while (!ready.getAsBoolean() && System.nanoTime() < end) Thread.sleep(25L);
        check(ready.getAsBoolean(), description);
    }

    private static Method method(Class<?> type, String name, Class<?>... parameters) throws ReflectiveOperationException {
        final var method = type.getDeclaredMethod(name, parameters);
        method.setAccessible(true);
        return method;
    }

    private static Field field(Class<?> type, String name) throws ReflectiveOperationException {
        final var field = type.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
