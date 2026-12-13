package l1j.server.swing;

import com.sun.management.ThreadMXBean;
import java.awt.EventQueue;
import java.awt.Toolkit;
import java.lang.management.ManagementFactory;
import java.lang.ref.WeakReference;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import javax.swing.JFrame;
import javax.swing.JTextArea;

/** Runs on a private display. All forced collections are confined to this test JVM. */
public final class ManagerMemoryCheck {
    private static final ThreadMXBean METER = ManagementFactory.getPlatformMXBean(ThreadMXBean.class);
    private static final int STEPS = 80;
    private static long edt;
    private static chocco frame;
    private static WeakReference<chocco> closed;
    private static ScheduledExecutorService scheduler;

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static void sync() throws Exception {
        EventQueue.invokeAndWait(() -> Toolkit.getDefaultToolkit().sync());
    }

    private static long used() {
        Runtime runtime = Runtime.getRuntime();
        return runtime.totalMemory() - runtime.freeMemory();
    }

    private static long settled() throws Exception {
        sync();
        Thread.sleep(75);
        sync();
        System.gc();
        return used();
    }

    private static void open() {
        edt = Thread.currentThread().threadId();
        frame = new chocco(false);
        // Xvfb has no window manager to transfer keyboard focus after closing the final window.
        // Isolate frame ownership from the toolkit's process-global last focused window.
        frame.setFocusableWindowState(false);
        frame.setBounds(0, 0, 660, 500);
        String row = "접속 테스트 1234 ".repeat(11) + "\n";
        String body = row.repeat(280);
        for (JTextArea area : new JTextArea[]{chocco.txtGlobalChat, chocco.txtClanChat,
                chocco.txtPartyChat, chocco.txtWhisper, chocco.txtShop, chocco.txtTrade,
                chocco.txtWarehouse, chocco.txtEnchant, chocco.txtPickup, chocco.txtHistory}) {
            area.setText(body);
            require(area.getDocument().getLength() == body.length(), "seed logs");
        }
        frame.setVisible(true);
    }

    private static int retries;
    private static boolean reached;
    private static void resize(int i) {
        int step = 20 - Math.abs(i % 40 - 20);
        int width = 660 + step * 29;
        int height = 500 + step * 22;
        frame.setSize(width, height);
        frame.validate();
        frame.getRootPane().paintImmediately(0, 0, width, height);
        require(frame.isShowing(),"window not visible");
        reached = frame.getWidth()==width && frame.getHeight()==height;
    }

    private static void sweep(int count) throws Exception {
        for (int i = 1; i <= count; ++i) {
            int step = i;
            // X11 can deliver an older ConfigureNotify during paint. Drain
            // it, then retry the same step. Every requested size must still
            // be painted, and measured retries stay in the allocation total.
            for (int attempt=0; attempt<5; ++attempt) {
                EventQueue.invokeAndWait(() -> resize(step));
                sync();
                if (reached) break;
                ++retries;
                Thread.sleep(20);
            }
            require(reached,"window did not resize");
            Thread.sleep(6);
        }
    }

    private static void close() {
        closed = new WeakReference<>(frame);
        JTextArea target = chocco.txtHistory;
        for (int i = 0; i < ManagerLogBuffer.MAX_PENDING * 2; i++) chocco.appendLog(target, "queued");
        long[] queue = ManagerLogBuffer.diagnostics();
        require(queue[0] == ManagerLogBuffer.MAX_PENDING && queue[1] <= ManagerLogBuffer.MAX_PENDING_CHARS
                && queue[2] >= ManagerLogBuffer.MAX_PENDING, "log queue limit");
        try {
            // Monitor shutdown is tested separately from resize allocation. No server starts.
            var method = chocco.class.getDeclaredMethod("startMonitoring");
            method.setAccessible(true);
            method.invoke(frame);
            var field = chocco.class.getDeclaredField("monitorScheduler");
            field.setAccessible(true);
            scheduler = (ScheduledExecutorService) field.get(frame);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
        frame.dispose();
        frame = null;
        chocco.appendLog(target, "late server-side publish");
        {
            require(chocco.first == null && chocco.label2 == null && chocco.stime == null
                    && chocco.setting == null && chocco.layout1 == null && chocco.userlist == null
                    && chocco.iplist == null && chocco.txtGlobalChat == null && chocco.txtHistory == null,
                    "disposed manager remains bound");
            require(ManagerLogBuffer.diagnostics()[0] == 0, "stale manager queue");
        }
    }

    private static void verifyReplacement() {
        chocco older = new chocco(false);
        JTextArea stale = chocco.txtGlobalChat;
        chocco current = new chocco(false);
        JFrame newerSettings = chocco.setting;
        JTextArea fresh = chocco.txtGlobalChat;
        chocco.appendLog(stale, "old");
        chocco.appendLog(fresh, "current");
        older.dispose();
        require(newerSettings.isDisplayable() && chocco.setting == newerSettings
                && chocco.txtGlobalChat == fresh, "old frame must not close the replacement");
        require(ManagerLogBuffer.diagnostics()[0] == 1, "lost the replacement log");
        current.dispose();
    }

    private static void run() throws Exception {
        require(METER.isThreadAllocatedMemorySupported(), "requires JVM thread allocation counters");
        if (!METER.isThreadAllocatedMemoryEnabled()) METER.setThreadAllocatedMemoryEnabled(true);
        EventQueue.invokeAndWait(ManagerMemoryCheck::open);
        sync();
        sweep(8);
        long baseline = settled();
        retries=0;
        long start = METER.getThreadAllocatedBytes(edt);
        sweep(STEPS);
        long allocated = METER.getThreadAllocatedBytes(edt) - start;
        long usedBeforeGc = used();
        System.out.println("OBSERVATION nativeResizeRetries="+retries);
        long after = settled();
        System.out.printf("OBSERVATION manager steps=%d edtBytes=%d baseline=%d beforeGc=%d afterGc=%d retainedDelta=%d%n",
                STEPS, allocated, baseline, usedBeforeGc, after, after - baseline);
        require(allocated > 0, "thread allocation unavailable");
        EventQueue.invokeAndWait(ManagerMemoryCheck::close);
        require(scheduler.awaitTermination(10, TimeUnit.SECONDS), "monitor did not terminate");
        scheduler = null;
        for (int i = 0; i < 20 && ManagerLogBuffer.diagnostics()[3] != 0; i++) sync();
        long[] log = ManagerLogBuffer.diagnostics();
        require(log[0] == 0 && log[1] == 0 && log[3] == 0, "pending logs after close");
        for (int i = 0; i < 12 && !closed.refersTo(null); i++) settled();
        System.out.println("OBSERVATION manager released=" + closed.refersTo(null));
        require(closed.refersTo(null), "unexpected manager lifetime");
        EventQueue.invokeAndWait(ManagerMemoryCheck::verifyReplacement);
        System.out.println("PASS manager resize, log queue, close, worker shutdown and lifetime expectations");
    }

    public static void main(String[] args) {
        try {
            run();
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
