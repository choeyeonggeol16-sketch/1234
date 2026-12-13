package l1j.server.diagnostics;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLongArray;

/** White-box invariants for bounded sampling. No sockets, datasets or database required. */
public final class ProfileCheck {
    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    private static Object field(Class<?> type, Object owner, String name) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(owner);
    }

    private static Object capture() throws Exception {
        return field(CProfile.class, null, "active");
    }

    private static AtomicLongArray counter(Object capture, String name) throws Exception {
        return (AtomicLongArray)field(capture.getClass(), capture, name);
    }

    private static void deadline(Object capture) throws Exception {
        // Deterministically deliver a cancelled job. The UI test separately waits sixty seconds.
        Method callback = CProfile.class.getDeclaredMethod("Expire", capture.getClass());
        callback.setAccessible(true);
        callback.invoke(null, capture);
    }

    private static void checkLifecycle() throws Exception {
        check(!CProfile.IsActive() && CProfile.GetRemainingSeconds() == 0, "cold");
        check(CProfile.Begin(CProfile.MOVE) == 0 && CProfile.GetEpoch() == 0, "idle");
        check(CProfile.StartProfile(), "first start");
        Object oldCapture = capture();
        long epoch = CProfile.GetEpoch();
        long oldStamp = CProfile.Begin(CProfile.SKILL);
        check(oldStamp != 0 && epoch != 0, "first sample");
        check(CProfile.GetRemainingSeconds() > 0 && CProfile.GetRemainingSeconds() <= 60, "deadline");
        check(!CProfile.StartProfile() && !CProfile.ResetProfile(), "overlap");
        check(epoch == CProfile.GetEpoch(), "no replacement");
        String first = CProfile.StopProfile();
        CProfile.End(CProfile.SKILL, 1729981, oldStamp, 0);
        check(first.equals(CProfile.StopProfile()) && !first.contains("1729981"), "late completion");
        check(CProfile.StartProfile(), "restart");
        long nextEpoch = CProfile.GetEpoch();
        check(nextEpoch != 0 && nextEpoch != epoch, "epoch");
        deadline(oldCapture);
        CProfile.CancelProfile(epoch);
        check(CProfile.GetEpoch() == nextEpoch, "expired job cancelled another session");

        // Begin read active just before Stop, then resumed inside Sample after a restart.
        Method sample = CProfile.class.getDeclaredMethod("Sample", oldCapture.getClass(), int.class);
        sample.setAccessible(true);
        long delayed = (long)sample.invoke(null, oldCapture, CProfile.AI);
        check(delayed == 0, "delayed Begin used a stale session");
        CProfile.End(CProfile.SKILL, 1729981, oldStamp, 0);
        CProfile.Failed(CProfile.DB_WAIT, 1729981, oldStamp);
        check(CProfile.Begin(-1) == 0 && CProfile.Begin(Integer.MAX_VALUE) == 0, "invalid kind");
        for (int kind = CProfile.AI; kind <= CProfile.DB_WAIT; kind++) {
            long stamp = CProfile.Begin(kind);
            check(stamp != 0, "first sample per category");
            if (kind == CProfile.DB_WAIT) CProfile.Failed(kind, 9, stamp);
            else if (kind == CProfile.SEND) CProfile.End(kind, 118, stamp, 3456, 24);
            else CProfile.End(kind, 1200 + kind, stamp, 19);
        }
        String running = CProfile.ReportProfile();
        check(!running.contains("1729981") && running.contains("NPC 1200")
                && running.contains("19 ms") && running.contains("실패 1")
                && running.contains("opcode 118") && running.contains("24프레임")
                && running.contains("3456 B"), running);
        deadline(capture());
        check(!CProfile.IsActive() && CProfile.Begin(CProfile.SEND) == 0, "deadline callback");
        check(CProfile.StopProfile().contains("NPC 1200"), "last result retained");
        check(CProfile.ResetProfile() && !CProfile.ReportProfile().contains("NPC 1200"), "reset");
        System.out.println("PASS idle, single-session ownership, restart, stale sample and deadline isolation, delay, frames and failures");
    }

    private static void concurrentCapture() throws Exception {
        final int workers = 8, events = 125_000;
        try (var executor = Executors.newFixedThreadPool(workers)) {
            CountDownLatch start = new CountDownLatch(1);
            @SuppressWarnings("unchecked")
            Future<Boolean>[] starts = new Future[workers];
            for (int i = 0; i < workers; i++) starts[i] = executor.submit(() -> {
                start.await();
                return CProfile.StartProfile();
            });
            start.countDown();
            int owners = 0;
            for (Future<Boolean> task : starts) if (task.get(20, TimeUnit.SECONDS)) owners++;
            check(owners == 1, "multiple sessions won");
            Object window = capture();
            AtomicLongArray rows = counter(window, "rows");
            AtomicLongArray budgets = counter(window, "budgets");
            AtomicLongArray calls = counter(window, "calls");
            int reserved = rows.length() + budgets.length() + calls.length();
            check(reserved * Long.BYTES <= 160 * 1024, "unexpected primitive payload");
            CountDownLatch begin = new CountDownLatch(1);
            @SuppressWarnings("unchecked")
            Future<Long>[] counts = new Future[workers];
            for (int i = 0; i < workers; i++) {
                int base = i * events;
                counts[i] = executor.submit(() -> {
                    begin.await();
                    long accepted = 0;
                    for (int n = 0; n < events; n++) {
                        long stamp = CProfile.Begin(CProfile.SEND);
                        if (stamp == 0) continue;
                        CProfile.End(CProfile.SEND, base + n, stamp, 128, 2);
                        accepted++;
                    }
                    return accepted;
                });
            }
            begin.countDown();
            for (int i = 0; i < 4; i++)
                check(CProfile.ReportProfile().length() < 16_384, "unbounded live report");
            long accepted = 0;
            for (Future<Long> result : counts) accepted += result.get(20, TimeUnit.SECONDS);
            String result = CProfile.StopProfile();
            check(accepted > 256, "insufficient samples");
            long budgetSum = 0;
            for (int i = 0; i < budgets.length(); i++) budgetSum += Math.min(2048, budgets.get(i));
            check(accepted == budgetSum, "sample budget");
            long total = 0;
            for (int i = 0; i < calls.length(); i++) total += calls.get(i);
            check(total == (long)workers * events, "lost call counts");
            check(result.contains("호출 " + total + "건") && result.contains("완료 표본 " + accepted),
                    "concurrent sample loss\n" + result);
            check(result.lines().filter(s -> s.startsWith("  opcode ") || s.startsWith("  기타")).count() <= 10,
                    "unbounded ranking");
            check(counter(window,"rows") == rows && counter(window,"calls") == calls &&
                    counter(window,"budgets") == budgets, "backing arrays replaced");
            check(result.length() < 16_384, "unbounded result");
            System.out.println("PASS concurrent start, 8 writers, 1000000 calls with distinct input keys, bounded ranking and budgets");
            System.out.printf("OBSERVATION samples=%d primitiveCaptureBytes=%d reportChars=%d%n",
                    accepted, reserved * Long.BYTES, result.length());
        }
        for (int i = 0; i < 32; i++) {
            check(CProfile.StartProfile(), "start cycle");
            if (i % 2 == 0) CProfile.CancelProfile(CProfile.GetEpoch());
            else CProfile.StopProfile();
            check(!CProfile.IsActive(), "failed to stop");
        }
        check(CProfile.ResetProfile(), "release");
        Class<?> timer = Class.forName(CProfile.class.getName() + "$Timer");
        ScheduledThreadPoolExecutor scheduler = (ScheduledThreadPoolExecutor)field(timer, null, "executor");
        check(scheduler.getQueue().isEmpty() && scheduler.getPoolSize() <= 1, "cancelled timer retained");
        check(capture() == null && field(CProfile.class, null, "previous") == null, "session retained");
        System.out.println("PASS 32 restart cycles, no waiting timers or saved sessions after reset");
    }

    public static void main(String[] args) throws Exception {
        checkLifecycle();
        concurrentCapture();
    }
}
