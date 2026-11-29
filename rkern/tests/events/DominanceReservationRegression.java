package l1j.server.server.model.world.instance.dungeon.tower.bosscontroller;

import java.sql.SQLException;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.concurrent.CountDownLatch;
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
import l1j.server.server.model.map.L1V1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.instance.CInstanceEvents;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.model.world.instance.dungeon.tower.DominanceDataLoader;

/** Exercises the real schedule, worker admission, and world publication. */
public final class DominanceReservationRegression {
    private static final int FIRST = 45008, SECOND = 45009, CANCELLED = 45010;
    private static final int MAP_A = 1201, MAP_B = 1202, MAP_C = 1203;

    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Expected disposable Net.sql JDBC URL");
        Config.STANDBY_SERVER = true;
        Config.CACHE_MAP_FILES = true;
        final var config = new HikariConfig();
        config.setJdbcUrl(args[0]);
        config.setUsername("root");
        config.setMaximumPoolSize(5);
        try (var pool = new HikariDataSource(config)) {
            final var factory = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            factory.setAccessible(true);
            factory.set(null, pool);
            try {
                verify(pool);
            } finally {
                CEventManager.getInstance().Stop();
                CInstanceEvents.stop();
                check(CInstanceEvents.awaitTermination(5, TimeUnit.SECONDS), "encounter scripts drain");
                CInstanceWork.stopAccepting();
                CWorldWork.stopAccepting();
                check(CInstanceWork.awaitDrained(5, TimeUnit.SECONDS)
                        && CWorldWork.awaitDrained(5, TimeUnit.SECONDS), "world event work drains");
                final var cio = CIOThreadCallback.getInstance();
                cio.shutdown();
                check(cio.awaitTermination(5, TimeUnit.SECONDS), "CIO owners drain");
                factory.set(null, null);
            }
        }
        System.out.println("PASS Dominance queued reload, partial spawn retry, existing boss, malformed reload and cancelled encounter");
    }

    private static void verify(HikariDataSource pool) throws Exception {
        NpcSpeedData.do_load();
        addMap(MAP_A);
        addMap(MAP_C);
        final var time = LocalTime.now();
        final String slot = time.getHour() + ":" + time.getMinute();
        sql(pool, "INSERT INTO tower_of_dominance(boss_num,npc_id,map_id,map_x,map_y,spawn_time) VALUES "
                + "(1," + FIRST + "," + MAP_A + ",34,34,'" + slot + "'),"
                + "(2," + SECOND + "," + MAP_B + ",35,35,'" + slot + "'),"
                + "(3," + CANCELLED + "," + MAP_C + ",36,36,'" + slot + "')");
        final var manager = CEventManager.getInstance();
        final String id = "dominance-boss-calendar";
        check(DominanceDataLoader.Reload(), "calendar loads an entire valid snapshot");
        final var before = manager.GetEvent(id);
        final int workers = Math.clamp(Runtime.getRuntime().availableProcessors(), 4, 16);
        final var entered = new CountDownLatch(workers);
        final var release = new CountDownLatch(1);
        for (int i = 0; i < workers; i++) {
            CInstanceWork.execute(() -> {
                entered.countDown();
                try { release.await(); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            });
        }
        try {
            check(entered.await(4, TimeUnit.SECONDS), "hold existing instance workers");
            manager.Init();
            await(() -> outstanding(before) == 3, "calendar admitted three targets while workers are held");
            sql(pool, "DELETE FROM tower_of_dominance WHERE npc_id=" + CANCELLED);
            check(DominanceDataLoader.Reload() && manager.GetEvent(id) != before
                    && outstanding(manager.GetEvent(id)) == 2, "unchanged due transfers and removed target cancels");
            sql(pool, "UPDATE tower_of_dominance SET spawn_time='invalid' WHERE npc_id=" + SECOND);
            final var valid = manager.GetEvent(id);
            check(!DominanceDataLoader.Reload() && manager.GetEvent(id) == valid,
                    "malformed schedule leaves the current due installed");
            sql(pool, "UPDATE tower_of_dominance SET spawn_time='" + slot + "' WHERE npc_id=" + SECOND);
        } finally {
            release.countDown();
        }

        await(() -> live(FIRST) == 1, "valid queued boss survives reload");
        check(live(SECOND) == 0 && live(CANCELLED) == 0, "missing terrain and removed target publish nothing");
        final var first = CWorld.getInstance().getNpcsByTemplateId(FIRST).getFirst();
        final L1NpcInstance duplicate = CObjectDB.CreateNPC(FIRST);
        duplicate.setId(IdFactory.getInstance().nextId());
        duplicate.setMap(first.getMap());
        duplicate.setX(first.getX() + 1);
        duplicate.setY(first.getY());
        check(!CDominanceSpawn.EnterConfiguredOrRegular(duplicate), "ordinary boss entry shares uniqueness");
        duplicate.dispose();

        addMap(MAP_B);
        await(() -> live(SECOND) == 1, "only the failed target retries when terrain returns");
        check(live(FIRST) == 1 && live(CANCELLED) == 0
                && CWorld.getInstance().findObject(first.getId()) == first, "successful target identity survives retry");
        sql(pool, "DELETE FROM tower_of_dominance");
        check(DominanceDataLoader.Reload() && manager.GetEvent(id) == null, "empty definition retires the calendar");
        check(live(FIRST) == 1 && live(SECOND) == 1, "removing a schedule preserves published encounters");
    }

    private static int outstanding(Object event) {
        try {
            final var field = event.getClass().getDeclaredField("outstanding");
            field.setAccessible(true);
            return ((java.util.Map<?, ?>) field.get(event)).size();
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }

    private static long live(int id) {
        return CWorld.getInstance().getNpcsByTemplateId(id).stream().filter(npc -> !npc.isDead()).count();
    }

    private static void addMap(int id) {
        final byte[][] tiles = new byte[12][12];
        for (byte[] row : tiles) Arrays.fill(row, (byte) 3);
        L1WorldMap.getInstance().addMap(new L1V1Map(id, tiles, 30, 30,
                false, true, true, true, true, true, true, true, true, true, true, false));
    }

    private static void sql(HikariDataSource pool, String text) throws SQLException {
        try (var con = pool.getConnection(); var statement = con.createStatement()) { statement.executeUpdate(text); }
    }

    private static void await(BooleanSupplier condition, String description) throws InterruptedException {
        final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(25L);
        check(condition.getAsBoolean(), description);
    }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
