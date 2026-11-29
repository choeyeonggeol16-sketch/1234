package l1j.server.server.model.world.event;

import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import l1j.server.Config;
import l1j.server.DatabaseFactory;
import l1j.server.server.model.character.action.listener.ActionListenerLoader;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;

public final class EventManagerRegression {
    public static void main(String[] args) throws Exception {
        verifyWindows();
        verifyFieldOpeningIdentity();
        verifyTimerReload();
        if (args.length > 0) verifyDatabaseReload(args[0]);
        verifyDispatch();
        System.out.println("PASS event windows, generation cancellation, dispatch isolation, and shutdown");
    }

    private static void verifyTimerReload() {
        final Runnable action = () -> {};
        final var old = new CEventTimer("periodic", CEvent.Type.ET_ANNOUNCE, 100, 1_000, action);
        check(old.Init(1_000) == 1_100L && old.DoTickAction(1_100) == 2_100L, "first periodic deadline");
        final var same = new CEventTimer("periodic", CEvent.Type.ET_ANNOUNCE, 100, 1_000, action);
        same.Reload(old);
        check(same.Init(1_500) == 2_100L, "same definition keeps the next due");
        final var changed = new CEventTimer("periodic", CEvent.Type.ET_ANNOUNCE, 100, 2_000, action);
        changed.Reload(old);
        check(changed.Init(1_500) == 1_600L, "changed interval starts a fresh cycle");
    }

    private static void verifyWindows() {
        var first = new TimePeriodInfo(1, LocalTime.of(23, 30), 3_600_000L, "open", "close");
        var second = new TimePeriodInfo(2, LocalTime.MIDNIGHT, 3_600_000L, "open", "close");
        var event = new CEvent_World("calendar", CEvent.Type.ET_WORLD, List.of(first, second)) {
            @Override protected long DoTickAction(long now) { return InEventTime(now).next(); }
        };
        long sunday = ms("2026-11-29T14:30:00Z");
        long midnight = ms("2026-11-29T15:00:00Z");
        long finalClose = ms("2026-11-29T16:00:00Z");
        check(!event.InEventTime(sunday - 1).open(), "opening is exclusive before the hour");
        check(event.InEventTime(sunday).open(), "opens at the exact second");
        check(event.InEventTime(midnight).openUntil() == finalClose, "overlap holds through the last close");
        check(event.InEventTime(midnight + 1_800_000).open(), "earlier close keeps the overlapping week window active");
        check(!event.InEventTime(finalClose).open(), "closed at the final boundary");
        var dst = new TimePeriodInfo(1, LocalTime.of(2, 30), 3_600_000L, null, null);
        long spring = ms("2026-03-08T07:30:00Z");
        check(dst.windowAt(spring, ZoneId.of("America/New_York")).contains(spring), "DST gap advances in local time");
    }

    private static void verifyFieldOpeningIdentity() {
        final long sunday = ms("2026-11-29T14:30:00Z");
        final long midnight = ms("2026-11-29T15:00:00Z");
        final var first = new TimePeriodInfo(1, LocalTime.of(23, 30), 3_600_000L, null, null);
        final var adjacent = new TimePeriodInfo(2, LocalTime.MIDNIGHT, 3_600_000L, null, null);
        final var separate = new TimePeriodInfo(2, LocalTime.of(2, 0), 3_600_000L, null, null);
        final var field = new CFieldCycle("field-generation-fixture", new short[0], "fixture",
                List.of(first, adjacent, separate));
        field.DoTickAction(sunday);
        final Object original = field.openTokenAt(sunday);
        check(original != null, "first interval admits players");
        field.DoTickAction(midnight + 3_000_000L);
        check(field.openTokenAt(midnight + 3_000_000L) == original,
                "delayed timer across overlapping windows retains the admission token");
        field.DoTickAction(midnight + 7_200_000L);
        final Object reopened = field.openTokenAt(midnight + 7_200_000L);
        check(reopened != null && reopened != original, "missed closure invalidates the previous opening");
    }

    private static void verifyDatabaseReload(String url) throws Exception {
        Config.CACHE_MAP_FILES = true;
        var config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername("root");
        try (var data = new HikariDataSource(config)) {
            var pool = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            pool.setAccessible(true);
            pool.set(null, data);
            try {
                var loader = ActionListenerLoader.getInstance();
                var original = loader.findListener(70086, "a");
                var manager = CEventManager.getInstance();
                check(original != null && !manager.GetEvents(CEvent.Type.ET_WORLD).isEmpty(), "seed field registrations");
                var begin = java.time.ZonedDateTime.now(java.time.ZoneOffset.ofHours(9)).minusMinutes(2);
                try (var con = data.getConnection(); var sql = con.createStatement()) {
                    sql.executeUpdate("DELETE FROM tb_act_listener_npc_time_teleporter WHERE npc_id=70086 "
                            + "AND opened_date='1,2,3,4,5,6,7'");
                    sql.executeUpdate("INSERT INTO tb_act_listener_npc_time_teleporter "
                            + "(npc_id,action_name,opened_date,opened_hour,opened_minute,opened_second,remain_type,remain_time) "
                            + "VALUES (70086,'a','1,2,3,4,5,6,7'," + begin.getHour() + "," + begin.getMinute() + ",0,'분',10)");
                }
                check(loader.updateNpcActionListener(), "fixture field reload");
                final var activeListener = loader.findListener(70086, "a");
                manager.Init();
                final long wait = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (!loader.isFieldOpen(70086) && System.nanoTime() < wait) Thread.sleep(5);
                final var field = loader.getOpenField(70086);
                check(field != null, "recovery inside a running window");
                final Object token = field.OpenToken();
                check(token != null, "published admission token");
                try (var con = data.getConnection(); var sql = con.createStatement()) {
                    sql.executeUpdate("RENAME TABLE tb_act_listener_npc_time_teleporter TO event_test_hidden");
                    try {
                        check(!loader.updateNpcActionListener(), "failed definition load");
                        check(loader.findListener(70086, "a") == activeListener, "failed reload preserves current actions");
                    } finally {
                        sql.executeUpdate("RENAME TABLE event_test_hidden TO tb_act_listener_npc_time_teleporter");
                    }
                }
                check(loader.updateNpcActionListener() && loader.findListener(70086, "a") != activeListener,
                        "valid reload publishes a new definition set");
                check(loader.getOpenField(70086).OpenToken() == token,
                        "valid hot reload keeps the current admission generation");
                manager.ReloadAll("npc-actions", List.of(), () -> {});
            } finally { pool.set(null, null); }
        }
        System.out.println("PASS real Net.sql action load, rejected SQL reload and valid replacement");
    }

    private static void verifyDispatch() throws Exception {
        var manager = CEventManager.getInstance();
        final var fired = new CountDownLatch(3);
        final var unexpected = new AtomicInteger();
        manager.Reload(new CEventTimer("replace", CEvent.Type.ET_WORLD, 300, 0, unexpected::incrementAndGet));
        manager.Reload(new CEventTimer("replace", CEvent.Type.ET_WORLD, 15, 0, fired::countDown));
        manager.Reload(new CEventTimer("disabled", CEvent.Type.ET_WORLD, 0, 0, unexpected::incrementAndGet));
        check(manager.SetEventEnable("disabled", false), "disable before initialization");
        manager.Reload(new CEventTimer("failure", CEvent.Type.ET_WORLD, 0, 0,
                () -> { throw new IllegalStateException("expected event fixture failure"); }));
        final var initAttempts = new AtomicInteger();
        manager.Reload(new CEvent("init-retry", CEvent.Type.ET_WORLD, false) {
            @Override protected long Init(long now) {
                if (initAttempts.getAndIncrement() == 0) throw new IllegalStateException("expected initial failure");
                return now;
            }

            @Override protected long DoTickAction(long now) {
                fired.countDown();
                return DONE;
            }
        });
        manager.Reload(new CEventTimer("independent", CEvent.Type.ET_ANNOUNCE, 5, 0, fired::countDown));
        try {
            final var old = new CountDownLatch(1);
            final var oldEvent = new CEventTimer("publication", CEvent.Type.ET_WORLD, 400, 0, old::countDown);
            manager.ReloadAll("publication-source", List.of(oldEvent), () -> {});
            manager.Init();
            try {
                manager.ReloadAll("publication-source", List.of(new CEventTimer("publication",
                        CEvent.Type.ET_WORLD, 1, 0, unexpected::incrementAndGet)),
                        () -> { throw new IllegalStateException("fixture rejected publication"); });
                throw new AssertionError("publication failure must propagate");
            } catch (IllegalStateException expected) {
                check(expected.getMessage().equals("fixture rejected publication"), "expected publication failure");
            }
            check(manager.GetEvent("publication") == oldEvent && old.await(3, TimeUnit.SECONDS),
                    "failed publication preserves the original event and its due callback");
            check(fired.await(5, TimeUnit.SECONDS) && initAttempts.get() == 2,
                    "independent events fire while a failed event retries initialization");
            final var recovered = new CountDownLatch(1);
            manager.Reload(new CEventTimer("discarded", CEvent.Type.ET_WORLD, 500, 0, recovered::countDown));
            final var registry = CEventManager.class.getDeclaredField("events");
            registry.setAccessible(true);
            final Object registration = ((java.util.Map<?, ?>) registry.get(manager)).get("discarded");
            final var timerField = registration.getClass().getDeclaredField("timer");
            timerField.setAccessible(true);
            final var discard = CServerTimer.class.getDeclaredMethod("discard");
            discard.setAccessible(true);
            discard.invoke(timerField.get(registration));
            manager.RetryTimers();
            check(recovered.await(3, TimeUnit.SECONDS), "discarded admitted timer is rearmed at the retained due");
            Thread.sleep(350);
            check(unexpected.get() == 0, "replacement and disable fence the old callbacks");
            manager.Stop();
            check(!manager.Reload(new CEventTimer("late", CEvent.Type.ET_WORLD, 0, 0, unexpected::incrementAndGet)),
                    "shutdown refuses new registrations");
        } finally {
            manager.Stop();
            CWorldWork.stopAccepting();
            check(CWorldWork.awaitDrained(5, TimeUnit.SECONDS), "world work drained");
            CIOThreadCallback.getInstance().shutdown();
        }
    }

    private static long ms(String value) { return Instant.parse(value).toEpochMilli(); }

    private static void check(boolean condition, String description) {
        if (!condition) throw new AssertionError(description);
    }
}
