package l1j.server.server.model;

import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.TimeZone;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.character.action.CAttackAction.AttackTargetDataType;
import l1j.server.server.model.world.index.StampIndex;
import l1j.server.server.model.world.town.CResidenceSettlement;

/** Strict JDBC binding fixture and real NPC constructor/lazy publication regression. */
public final class TownStampAndAttackDataRegression {
    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static final class StampDb {
        final Map<Integer, Timestamp> rows = new HashMap<>();
        int updates;
        boolean fail;
        final Connection connection = (Connection) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{Connection.class}, (proxy, method, args) -> {
            if (!method.getName().equals("prepareStatement")) throw new AssertionError(method);
            String sql = (String) args[0];
            boolean insert = sql.equals("INSERT INTO tb_index_stamp (idx) VALUES (?) ON DUPLICATE KEY UPDATE idx=idx");
            check(insert || sql.equals("UPDATE tb_index_stamp SET stamp=? WHERE idx=? AND (stamp IS NULL OR stamp<?)"), "SQL contract");
            final Object[] bind = new Object[4];
            return Proxy.newProxyInstance(getClass().getClassLoader(), new Class<?>[]{PreparedStatement.class},
                    (ps, call, values) -> switch (call.getName()) {
                case "setInt", "setTimestamp" -> {
                    bind[(Integer) values[0]] = values[1];
                    yield null;
                }
                case "executeUpdate" -> {
                    if (insert) {
                        rows.putIfAbsent((Integer) bind[1], null);
                        yield 1;
                    }
                    if (fail) throw new SQLException("fixture");
                    check(bind[1] instanceof Timestamp && bind[3] instanceof Timestamp
                            && bind[1].equals(bind[3]), "typed and identical DATETIME boundaries");
                    int id = (Integer) bind[2];
                    Timestamp next = (Timestamp) bind[1], previous = rows.get(id);
                    check(rows.containsKey(id), "stamp row not ensured");
                    if (previous == null || previous.before(next)) {
                        rows.put(id, next);
                        updates++;
                        yield 1;
                    }
                    yield 0;
                }
                case "close" -> null;
                default -> throw new AssertionError("Unsupported JDBC binding: " + call.getName());
            });
        });
    }

    private static boolean advance(Method method, StampDb db, StampIndex index, LocalDate date)
            throws Exception {
        try {
            return (boolean) method.invoke(null, db.connection, index, date);
        } catch (InvocationTargetException ex) {
            if (ex.getCause() instanceof SQLException sql) throw sql;
            throw ex;
        }
    }

    private static void verifyStamps() throws Exception {
        Method method = CResidenceSettlement.class.getDeclaredMethod(
                "advanceStamp", Connection.class, StampIndex.class, LocalDate.class);
        method.setAccessible(true);
        TimeZone original = TimeZone.getDefault();
        try {
            for (String zone : new String[]{"Asia/Seoul", "UTC"}) {
                TimeZone.setDefault(TimeZone.getTimeZone(zone));
                StampDb db = new StampDb();
                LocalDate date = LocalDate.of(1974, 5, 24);
                StampIndex daily = StampIndex.SIDX_TOWN_DAILY_CLOSE, monthly = StampIndex.SIDX_TOWN_MONTHLY_SETTLEMENT;
                check(advance(method, db, daily, date), "first daily");
                check(db.rows.get(2).toLocalDateTime().equals(date.atStartOfDay()), "civil midnight");
                check(!advance(method, db, daily, date), "duplicate daily");
                check(!advance(method, db, daily, date.minusDays(1)), "stale daily");
                check(advance(method, db, daily, date.plusDays(1)), "next daily");
                check(advance(method, db, monthly, date.withDayOfMonth(1)), "first monthly");
                check(!advance(method, db, monthly, date.withDayOfMonth(1)), "duplicate monthly");
                check(advance(method, db, monthly, date.plusMonths(1).withDayOfMonth(1)), "next monthly");
                check(advance(method, db, daily, LocalDate.of(2028, 2, 29)), "leap day");
                db.fail = true;
                try {
                    advance(method, db, daily, LocalDate.of(2028, 3, 1));
                    throw new AssertionError("SQL failure swallowed");
                } catch (SQLException expected) { }
                check(db.updates == 5, "only forward updates");
            }
        } finally {
            TimeZone.setDefault(original);
        }
    }

    private static void verifyNpcData() throws Exception {
        Field field = L1NpcInstance.class.getDeclaredField("m_TargetData");
        field.setAccessible(true);
        L1NpcInstance[] actors = new L1NpcInstance[34525];
        for (int i = 0; i < actors.length; i++) {
            actors[i] = new L1NpcInstance(null);
            check(field.get(actors[i]) == null, "idle NPC has combat data");
        }
        try (var workers = Executors.newFixedThreadPool(8)) {
            for (int round = 0; round < 256; round++) {
                L1NpcInstance npc = actors[round];
                CountDownLatch gate = new CountDownLatch(1);
                ArrayList<Future<AttackTargetDataType>> jobs = new ArrayList<>();
                for (int t = 0; t < 8; t++) jobs.add(workers.submit(() -> {
                    gate.await();
                    return npc.GetAttackTargetData();
                }));
                gate.countDown();
                AttackTargetDataType first = jobs.getFirst().get(5, TimeUnit.SECONDS);
                check(first != null, "first use");
                for (var job : jobs) check(job.get(5, TimeUnit.SECONDS) == first, "publication identity");
                for (int n = 0; n < 1000; n++) check(npc.GetAttackTargetData() == first, "reuse identity");
            }
        }
        int allocated = 0;
        for (var npc : actors) if (field.get(npc) != null) allocated++;
        check(allocated == 256, "only active test NPCs retain combat data");
    }

    public static void main(String[] args) throws Exception {
        verifyStamps();
        verifyNpcData();
        System.out.println("PASS typed timestamp daily/monthly/duplicate/stale/leap/error (KST/UTC); 34525 NPCs, 2048 racing calls, 256000 reuse checks");
    }
}
