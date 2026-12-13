package l1j.server.diagnostics;

import java.lang.reflect.Proxy;
import java.sql.CallableStatement;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.AtomicLongArray;
import java.util.function.Supplier;

/**
 * A sample of newly acquired JDBC connections. The query path only updates
 * primitive counters. A report never borrows a connection or runs a query.
 */
public final class CQueryStat {
    private CQueryStat() {}

    private static final int SLOTS = 128, PROBES = 8, STRIDE = 8;
    private static final int COUNT = 1, TOTAL = 2, MAX = 3, SLOW = 4, ERRORS = 5;
    private static final long SLOW_NS = 20_000_000L;
    private static final long INTERVAL_NS = 1_000_000_000L / 64;
    private static final String[] TYPES = {"기타", "SELECT", "INSERT", "UPDATE", "DELETE", "REPLACE", "CALL", "일괄"};
    private static volatile Supplier<String> pool;
    private static volatile Window current;
    private static volatile boolean unavailable;
    private static boolean ready;

    /** Static method reference only. Never keep a Hikari pool or a checked-out connection here. */
    public static void BindPoolReport(Supplier<String> source) {
        pool = source;
    }

    private static final class Window {
        final long epoch;
        final AtomicLong next = new AtomicLong(System.nanoTime() - 7 * INTERVAL_NS);
        final AtomicLong samples = new AtomicLong();
        final AtomicLongArray data = new AtomicLongArray((SLOTS + 1) * STRIDE);
        Window(long epoch) { this.epoch = epoch; }
    }

    /** Called by the diagnostics worker before publishing a new profile. */
    public static void ResetQsData(long epoch) {
        current = null;
        if (epoch == 0) return;
        if (!ready) {
            // Generate proxy bytecode here, never on the first checkout thread.
            try {
                for (Class<?> type : new Class<?>[]{Connection.class, Statement.class,
                        PreparedStatement.class, CallableStatement.class}) {
                    Proxy.newProxyInstance(CQueryStat.class.getClassLoader(),
                            new Class<?>[]{type}, (proxy, method, args) -> null);
                }
                ready = true;
                unavailable = false;
            } catch (RuntimeException | LinkageError cannotWrap) {
                unavailable = true;
                return;
            }
        }
        current = new Window(epoch);
    }

    /** Additional token bucket for SQL wrappers. A losing worker skips its sample. */
    public static boolean TakeSample(long epoch) {
        Window window = current;
        if (window == null || epoch == 0 || window.epoch != epoch || CProfile.GetEpoch() != epoch) return false;
        long now = System.nanoTime(), next = window.next.get();
        long elapsed = now - next;
        if (elapsed < 0 || !window.next.compareAndSet(next, now - Math.min(elapsed, 7 * INTERVAL_NS) + INTERVAL_NS))
            return false;
        window.samples.incrementAndGet();
        return true;
    }

    /**
     * A bounded grouping hint, not a statement identity. Raw SQL, arguments,
     * comments and quoted text are not stored. Stop at the first literal,
     * placeholder or comment to avoid parsing database-specific SQL syntax.
     */
    public static int QueryId(String sql) {
        if (sql == null) return 7 << 28;
        int limit = Math.min(sql.length(), 192), i = 0;
        while (i < limit && sql.charAt(i) <= ' ') i++;
        int type = 0;
        for (int t = 1; t <= 6; t++) {
            if (sql.regionMatches(true, i, TYPES[t], 0, TYPES[t].length())) {
                type = t;
                break;
            }
        }
        int hash = 1;
        for (; i < limit; i++) {
            char ch = sql.charAt(i);
            if (ch <= ' ') continue;
            if (ch >= 'a' && ch <= 'z') ch -= 32;
            if (!(ch >= 'A' && ch <= 'Z') && ch != '_' && ch != ',' && ch != '.' &&
                    ch != '(' && ch != ')' && ch != '*' && ch != '=') break;
            hash = 31 * hash + ch;
        }
        int key = (type << 28) | (hash & 0x0fffffff);
        return key == 0 ? 1 : key;
    }

    /** Keep eight probes at most. Excess shapes share the last bucket. */
    public static void RecordQuery(long epoch, int id, long nanos, boolean failure) {
        Window window = current;
        if (id <= 0 || nanos < 0 || window == null || epoch == 0 || window.epoch != epoch
                || CProfile.GetEpoch() != epoch) return;
        AtomicLongArray data = window.data;
        int slot = SLOTS * STRIDE;
        int hash = id * 0x9e3779b9;
        for (int i = 0; i < PROBES; i++) {
            int p = (((hash >>> 16) + i) & (SLOTS - 1)) * STRIDE;
            long old = data.get(p);
            if (old == id || (old == 0 && (data.compareAndSet(p, 0, id) || data.get(p) == id))) {
                slot = p;
                break;
            }
        }
        data.addAndGet(slot + TOTAL, nanos);
        if (nanos >= SLOW_NS) data.incrementAndGet(slot + SLOW);
        if (failure) data.incrementAndGet(slot + ERRORS);
        data.getAndAccumulate(slot + MAX, nanos, Math::max);
        data.incrementAndGet(slot + COUNT);
    }

    private record Row(int id, long count, long total, long max, long slow, long errors) {
        String label() {
            return id == 0 ? "초과 그룹" : TYPES[id >>> 28] + " #" + Integer.toHexString(id);
        }
    }

    public static String QsReport() {
        Supplier<String> reader = pool;
        String status = reader == null ? "DB 풀 미시작" : reader.get();
        Window window = current;
        if (unavailable) return status + "\nJDBC 표본 수집을 준비할 수 없습니다.";
        if (window == null) return status + "\n60초 정밀 진단을 시작하면 새 연결에서 SQL 실행을 표본 수집합니다.";
        AtomicLongArray data = window.data;
        ArrayList<Row> rows = new ArrayList<>();
        long count = 0, total = 0, slow = 0, errors = 0;
        for (int p = 0; p < data.length(); p += STRIDE) {
            long n = data.get(p + COUNT);
            if (n == 0) continue;
            Row row = new Row((int) data.get(p), n, data.get(p + TOTAL), data.get(p + MAX),
                    data.get(p + SLOW), data.get(p + ERRORS));
            rows.add(row);
            count += n;
            total += row.total;
            slow += row.slow;
            errors += row.errors;
        }
        StringBuilder text = new StringBuilder(status);
        text.append("\n\nSQL 실행 표본  ·  스레드 그룹별 첫 대여와 이후 약 1/16, 초당 64개에 순간 여유 8개")
            .append("\n연결 ").append(window.samples.get()).append("개   실행 ").append(count)
            .append("회   누적 ").append(total / 1_000_000).append(" ms   20 ms 이상 ").append(slow)
            .append("회   실패 ").append(errors).append("회")
            .append("\n배치는 실행 1회로 집계합니다. ID는 SQL 앞부분을 묶은 값이라 다른 쿼리도 합쳐질 수 있습니다.");
        if (rows.isEmpty()) return text.toString();
        text.append("\n\n누적 시간 상위 8개");
        rows.sort(Comparator.comparingLong(Row::total).reversed());
        appendRows(text, rows);
        if (slow > 0) QsSlowReport(text, rows);
        return text.toString();
    }

    private static void QsSlowReport(StringBuilder text, ArrayList<Row> rows) {
        text.append("\n\n최장 실행 상위 8개  ·  20 ms 이상");
        rows.removeIf(row -> row.slow == 0);
        rows.sort(Comparator.comparingLong(Row::max).reversed());
        appendRows(text, rows);
    }

    private static void appendRows(StringBuilder text, ArrayList<Row> rows) {
        for (int i = 0; i < Math.min(rows.size(), 8); i++) {
            Row row = rows.get(i);
            text.append("\n  ").append(row.label()).append("   ").append(row.count).append("회   누적 ")
                    .append(row.total / 1000).append(" µs   최대 ").append(row.max / 1000).append(" µs   지연 ")
                    .append(row.slow).append("회   실패 ").append(row.errors).append("회");
        }
    }
}
