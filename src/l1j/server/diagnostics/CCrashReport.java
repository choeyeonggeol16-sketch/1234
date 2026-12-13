package l1j.server.diagnostics;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.ThreadInfo;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/** Bounded incident records. No Throwable, Thread, actor or Swing object enters the worker. */
@SuppressWarnings("removal")
public final class CCrashReport {
    private CCrashReport() {}
    private static final Path DIR = Path.of("log", "diagnostics");
    private static final AtomicLong next = new AtomicLong(System.nanoTime());
    private static final int MAX_CHARS = 30_000;
    private static volatile String last = "자동 기록 없음";
    private static boolean installed;
    private static final ThreadPoolExecutor writer = new ThreadPoolExecutor(0, 1, 10, TimeUnit.SECONDS,
            new SynchronousQueue<>(), r -> {
                Thread t = new Thread(null, r, "RKern-Incident", 0, false);
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            }, new ThreadPoolExecutor.DiscardPolicy());

    public static synchronized void Init() {
        if (installed) return;
        try {
            var prior = Thread.getDefaultUncaughtExceptionHandler();
            Thread.setDefaultUncaughtExceptionHandler((thread, error) -> {
                try {
                    OnException(thread, error);
                } finally {
                    if (prior != null) prior.uncaughtException(thread, error);
                    else if (!(error instanceof ThreadDeath)) {
                        System.err.print("Exception in thread \"" + thread.getName() + "\" ");
                        error.printStackTrace(System.err);
                    }
                }
            });
            installed = true;
        } catch (SecurityException ignored) {
            last = "자동 기록 비활성 · 예외 처리기 등록 제한";
        }
    }

    public static void OnException(Thread thread, Throwable error) {
        if (error == null || error instanceof VirtualMachineError || error instanceof ThreadDeath) return;
        long now = System.nanoTime(), available = next.get();
        if (now - available < 0 || !next.compareAndSet(available, now + TimeUnit.MINUTES.toNanos(1))) return;
        try {
            final String cause = error.getClass().getName();
            final long id = thread.threadId();
            final long when = System.currentTimeMillis();
            writer.execute(() -> {
                try {
                    String header = "자동 기록   " + Instant.ofEpochMilli(when) + "\n예외 유형 " + cause
                            + "   스레드 번호 " + id + "\n";
                    last = SaveReport(header + ReportStatus(), (int)((when / 60_000) & 3));
                } catch (Exception | LinkageError unavailable) {
                    last = "자동 저장 실패 · " + unavailable.getClass().getSimpleName();
                }
            });
        } catch (RuntimeException | LinkageError ignored) {
            last = "자동 기록 요청 실패";
        }
    }

    public static String GetLastReport() { return last; }

    public static String ReportStatus() {
        StringBuilder out = new StringBuilder(4096);
        out.append("관측 시각   ").append(Instant.now()).append("\n\n").append(CReport.ReportInstance())
           .append("\n\n").append(CReport.ReportPacketBufferUsage())
           .append("\n\n").append(CQueryStat.QsReport()).append("\n\n").append(CProfile.ReportProfile());
        // No thread names, SQL, exception messages, locals or user data.
        var threads = ManagementFactory.getThreadMXBean();
        if (threads.getThreadCount() <= 256) {
            long[] ids = threads.getAllThreadIds();
            if (ids.length > 24) ids = java.util.Arrays.copyOf(ids, 24);
            out.append("\nJVM 스레드 표본 (최대 24개, 상위 3프레임)\n");
            for (ThreadInfo info : threads.getThreadInfo(ids, 3)) {
                if (info == null) continue;
                out.append('#').append(info.getThreadId()).append(' ').append(info.getThreadState()).append('\n');
                for (StackTraceElement element : info.getStackTrace())
                    out.append("  ").append(element.getClassName()).append('.')
                       .append(element.getMethodName()).append(' ').append(element.getLineNumber()).append('\n');
            }
        } else out.append("\n스레드가 256개를 넘어 스택 조회를 생략했습니다.\n");
        return Limit(out.toString());
    }

    private static String Limit(String text) {
        return text.length() <= MAX_CHARS ? text : text.substring(0, MAX_CHARS) + "\n길이 제한으로 일부 생략\n";
    }

    public static String SaveReport(String report) throws IOException {
        return SaveReport(report, -1);
    }

    private static String SaveReport(String report, int slot) throws IOException {
        Files.createDirectories(DIR);
        if (!Files.isDirectory(DIR, LinkOption.NOFOLLOW_LINKS)) throw new IOException("diagnostic directory");
        Path file = DIR.resolve(slot < 0 ? "manual.txt" : "incident-" + slot + ".txt");
        Path tmp = Files.createTempFile(DIR, ".rkern-", ".tmp");
        try {
            Files.writeString(tmp, Limit(report), StandardCharsets.UTF_8);
            Files.move(tmp, file, StandardCopyOption.REPLACE_EXISTING);
        } finally {
            Files.deleteIfExists(tmp);
        }
        return "저장 완료   " + file;
    }
}
