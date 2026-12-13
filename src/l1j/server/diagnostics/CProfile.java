package l1j.server.diagnostics;

import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLongArray;

/**
 * A single 60 s capture. No worker-local storage, event queues, stack walks,
 * application references or strings in the probes. Only the control path takes
 * the lifecycle monitor. Durations are elapsed time, including nested work.
 */
public final class CProfile {
    private CProfile() {}
    public static final int AI = 0, MOVE = 1, ATTACK = 2, SKILL = 3,
            RECEIVE = 4, SEND = 5, DB_WAIT = 6;
    private static final String[] NAMES = {"NPC AI", "이동", "공격", "스킬", "수신 처리", "송신 준비", "DB 연결 대기"};
    private static final int GROUPS = NAMES.length, LANES = 64, KEYS = 256;
    private static final int SERIES = KEYS + 1; // last row includes overflow
    private static final int ID = 0, COUNT = 1, TOTAL = 2, PEAK = 3,
            EXTRA = 4, MAX_EXTRA = 5, FRAMES = 6, ERRORS = 7, WIDTH = 8;
    private static final long SECOND = 1_000_000_000L, LIMIT = 60 * SECOND;
    private static final int SAMPLE_BUDGET = 2048;
    private static volatile Capture active;
    private static volatile Capture previous;
    private static long sequence;

    private static final class Timer {
        static final ScheduledThreadPoolExecutor executor = CreateTimer();

        static ScheduledThreadPoolExecutor CreateTimer() {
            ScheduledThreadPoolExecutor timer = new ScheduledThreadPoolExecutor(1, r -> {
                Thread worker = new Thread(null, r, "RKern-ProfileDeadline", 0, false);
                worker.setDaemon(true);
                return worker;
            });
            timer.setRemoveOnCancelPolicy(true);
            timer.setKeepAliveTime(5, TimeUnit.SECONDS);
            timer.allowCoreThreadTimeOut(true);
            return timer;
        }
    }

    private static final class Capture {
        static final java.util.function.LongBinaryOperator MAX = Math::max;
        final AtomicLongArray calls = new AtomicLongArray(8 * LANES);
        final AtomicLongArray rows = new AtomicLongArray(GROUPS * SERIES * WIDTH);
        final AtomicLongArray budgets = new AtomicLongArray(GROUPS * 60);
        final long epoch;
        final long started;
        volatile long elapsed;
        ScheduledFuture<?> deadline;
        Capture(long id) {
            epoch = id;
            started = System.nanoTime();
        }
    }

    public static synchronized boolean StartProfile() {
        if (active != null) return false;
        final long epoch = ++sequence;
        CQueryStat.ResetQsData(epoch);
        Capture s = new Capture(epoch);
        s.deadline = Timer.executor.schedule(() -> Expire(s), 60, TimeUnit.SECONDS);
        previous = null;
        active = s;
        return true;
    }

    private static synchronized void Expire(Capture s) {
        if (s != null && s == active) {
            s.elapsed = Math.max(1, Math.min(LIMIT, System.nanoTime() - s.started));
            previous = s;
            active = null;
            s.deadline.cancel(false);
        }
    }

    public static synchronized void CancelProfile(long epoch) {
        if (active != null && active.epoch == epoch) Expire(active);
    }

    public static synchronized String StopProfile() {
        Expire(active);
        return ReportProfile();
    }

    public static synchronized boolean ResetProfile() {
        if (active != null) return false;
        previous = null;
        CQueryStat.ResetQsData(0);
        return true;
    }

    public static boolean IsActive() { return GetEpoch() != 0; }
    public static long GetEpoch() {
        Capture s = active;
        return s == null || System.nanoTime() - s.started >= LIMIT ? 0 : s.epoch;
    }

    public static int GetRemainingSeconds() {
        Capture s = active;
        if (s == null) return 0;
        return (int)Math.max(0, (LIMIT - (System.nanoTime() - s.started) + SECOND - 1) / SECOND);
    }

    public static long Begin(int kind) {
        final Capture s = active;
        return s == null ? 0 : Sample(s, kind);
    }

    private static long Sample(Capture s, int kind) {
        if (kind < 0 || kind >= GROUPS) return 0;
        int lane = (int)Thread.currentThread().threadId() & (LANES - 1);
        long n = s.calls.getAndIncrement(lane * 8 + kind);
        // Jitter without perturbing the game thread's RNG. Include first call per lane.
        int hash = (int)n * 0x9e3779b9 + lane;
        if (n != 0 && ((hash ^ (hash >>> 16)) & (kind == DB_WAIT ? 15 : 63)) != 0) return 0;
        final long now = System.nanoTime();
        long age = now - s.started;
        if (active != s || age < 0 || age >= LIMIT) return 0;
        final int index = kind * 60 + (int)(age / SECOND);
        if (s.budgets.get(index) >= SAMPLE_BUDGET || s.budgets.getAndIncrement(index) >= SAMPLE_BUDGET)
            return 0;
        return now;
    }

    public static void End(int kind, int key, long stamp, int extra) {
        Record(kind, key, stamp, extra, 1, false);
    }
    public static void End(int kind, int key, long stamp, int bytes, int frames) {
        Record(kind, key, stamp, bytes, frames, false);
    }
    public static void Failed(int kind, int key, long stamp) {
        Record(kind, key, stamp, 0, 0, true);
    }

    private static void Record(int kind, int key, long stamp, int extra, int frames, boolean failed) {
        final Capture s = active;
        if (stamp == 0 || s == null || kind < 0 || kind >= GROUPS || stamp - s.started < 0) return;
        final long now = System.nanoTime();
        final long ns = now - stamp;
        if (ns < 0 || now - s.started >= LIMIT) return;
        AtomicLongArray a = s.rows;
        int base = kind * SERIES * WIDTH;
        int row = base + KEYS * WIDTH;
        int hash = key * 0x9e3779b9;
        long token = Integer.toUnsignedLong(key) + 1;
        // Bounded collision handling. Never spin on another writer.
        for (int i = 0; i < 4; i++) {
            int probe = base + (((hash ^ (hash >>> 16)) + i) & (KEYS - 1)) * WIDTH;
            long found = a.get(probe + ID);
            if (found == token || (found == 0 && (a.compareAndSet(probe + ID, 0, token)
                    || a.get(probe + ID) == token))) {
                row = probe;
                break;
            }
        }
        a.addAndGet(row + TOTAL, ns);
        a.getAndAccumulate(row + PEAK, ns, Capture.MAX);
        if (extra > 0) {
            a.addAndGet(row + EXTRA, extra);
            if (kind == AI) a.getAndAccumulate(row + MAX_EXTRA, extra, Capture.MAX);
        }
        if (kind == SEND || kind == RECEIVE) a.addAndGet(row + FRAMES, Math.max(0, frames));
        if (failed) a.incrementAndGet(row + ERRORS);
        a.incrementAndGet(row + COUNT);
    }

    private static long Calls(Capture s, int kind) {
        long total = 0;
        for (int lane = 0; lane < LANES; lane++) total += s.calls.get(lane * 8 + kind);
        return total;
    }

    /** At most ten rows per category, chosen by cumulative sample duration. */
    public static String ReportProfile() {
        Capture s = active;
        if (s == null) s = previous;
        if (s == null) return "기록된 프로파일이 없습니다. 60초 진단을 시작하세요.";
        long elapsed = s.elapsed;
        long ms = Math.max(1, Math.min(LIMIT, elapsed == 0 ? System.nanoTime() - s.started : elapsed) / 1_000_000);
        StringBuilder out = new StringBuilder(4096);
        out.append(elapsed == 0 ? "수집 중" : "수집 종료").append("   ").append(ms).append(" ms\n")
           .append("호출 수는 전체, 경과 시간은 표본 기준입니다. 중첩 작업을 포함합니다.\n")
           .append("각 작업 스레드 그룹의 첫 호출과 약 1/64, DB 연결은 약 1/16을 측정합니다.\n")
           .append("항목별 초당 최대 2,048건 · 누적 경과 시간 상위 10개 · 기타는 넘친 키입니다.\n");
        int[] top = new int[10];
        AtomicLongArray a = s.rows;
        for (int k = 0; k < GROUPS; k++) {
            long calls = Calls(s, k), samples = 0;
            int used = 0, full = 0;
            for (int b = 0; b < 60; b++) if (s.budgets.get(k * 60 + b) >= SAMPLE_BUDGET) full++;
            for (int slot = 0; slot < SERIES; slot++) {
                int row = (k * SERIES + slot) * WIDTH;
                long count = a.get(row + COUNT);
                if (count == 0) continue;
                samples += count;
                int pos = used;
                long time = a.get(row + TOTAL);
                while (pos > 0 && time > a.get(top[pos - 1] + TOTAL)) {
                    if (pos < top.length) top[pos] = top[pos - 1];
                    pos--;
                }
                if (pos < top.length) top[pos] = row;
                if (used < top.length) used++;
            }
            out.append("\n").append(NAMES[k]).append("   호출 ").append(calls)
               .append("건   초당 ").append(calls * 1000 / ms).append("건   완료 표본 ").append(samples);
            if (full != 0) out.append("   수집 한도 도달 ").append(full).append("초");
            out.append('\n');
            for (int i = 0; i < used; i++) {
                int row = top[i];
                long count = a.get(row + COUNT);
                long id = a.get(row + ID) - 1;
                out.append("  ");
                if (id < 0) out.append("기타");
                else if (k == SEND || k == RECEIVE) out.append("opcode ").append((int)id);
                else if (k == AI) out.append("NPC ").append((int)id);
                else if (k == SKILL) out.append("스킬 ").append((int)id);
                else out.append("구분 ").append((int)id);
                out.append("   ").append(count).append("건   합계 ").append(a.get(row + TOTAL) / 1000)
                   .append(" µs   평균 ").append(a.get(row + TOTAL) / count / 1000)
                   .append(" µs   최대 ").append(a.get(row + PEAK) / 1000).append(" µs");
                if (k == AI) out.append("   예약 지연 평균 ").append(a.get(row + EXTRA) / count)
                        .append(" ms   최대 ").append(a.get(row + MAX_EXTRA)).append(" ms");
                if (k == SEND || k == RECEIVE) out.append("   표본 ").append(a.get(row + FRAMES))
                        .append("프레임   ").append(a.get(row + EXTRA)).append(" B");
                if (a.get(row + ERRORS) != 0) out.append("   실패 ").append(a.get(row + ERRORS));
                out.append('\n');
            }
        }
        return out.toString();
    }
}
