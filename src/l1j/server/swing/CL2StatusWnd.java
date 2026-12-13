package l1j.server.swing;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.time.LocalTime;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import javax.swing.*;
import l1j.server.diagnostics.CCrashReport;
import l1j.server.diagnostics.CProfile;
import l1j.server.diagnostics.CQueryStat;
import l1j.server.diagnostics.CReport;
import l1j.server.diagnostics.CWorldReport;

/** One modeless window, a single bounded worker and no background UI polling of the world. */
final class CL2StatusWnd extends JDialog {
    private static final long serialVersionUID = 1L;
    static final int PERF = 0, WORLD = 1, MEMORY = 2, PACKETS = 3, QS = 4, INCIDENT = 5;
    private static final int REFRESH = 0, START = 1, STOP = 2, RESET = 3, SAVE = 4;
    private static final String[] NAMES = {"성능 순위", "월드 분포", "메모리 · GC", "패킷 · 전송 대기", "쿼리 통계", "장애 기록"};
    private final ThreadPoolExecutor worker = new ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS,
            new ArrayBlockingQueue<>(1), r -> {
                Thread t = new Thread(null, r, "RKern-Report", 0, false);
                t.setDaemon(true);
                t.setPriority(Thread.MIN_PRIORITY);
                return t;
            });
    private final JTabbedPane tabs = new JTabbedPane();
    private final JButton start = new JButton("60초 진단 시작");
    private final JButton stop = new JButton("측정 종료");
    private final JButton reset = new JButton("초기화");
    private final JButton refresh = new JButton("다시 읽기");
    private final JButton save = new JButton("보고서 저장");
    private final JLabel status = new JLabel();
    private final JLabel message = new JLabel(" ");
    private final JTextArea text = new JTextArea();
    private final Timer timer = new Timer(1000, e -> OnRefresh());
    private volatile boolean closed;
    private boolean busy, deferred, running;
    // These fields are owned by the report worker, never by a game thread.
    private long owner;
    private long[] classWork;
    private String before = "", comparison = "";

    CL2StatusWnd(chocco parent) {
        super(parent, "RKern  ·  서버 진단", false);
        worker.allowCoreThreadTimeOut(true);
        setDefaultCloseOperation(DISPOSE_ON_CLOSE);
        setMinimumSize(new Dimension(640, 390));
        setSize(900, 590);
        setLocationRelativeTo(parent);
        JPanel body = new JPanel(new BorderLayout(0, 8));
        body.setBorder(BorderFactory.createEmptyBorder(12, 14, 10, 14));
        setContentPane(body);
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.LEFT, 5, 0));
        actions.add(start);
        actions.add(stop);
        actions.add(reset);
        status.setFont(status.getFont().deriveFont(Font.BOLD));
        actions.add(status);
        body.add(actions, BorderLayout.NORTH);
        for (String label : NAMES) tabs.addTab(label, null);
        text.setEditable(false);
        text.setFont(new Font("Monospaced", Font.PLAIN, 13));
        text.setBackground(new Color(249, 251, 253));
        text.setForeground(new Color(27, 43, 62));
        text.setBorder(BorderFactory.createEmptyBorder(12, 12, 12, 12));
        JScrollPane scroll = new JScrollPane(text);
        JPanel center = new JPanel(new BorderLayout());
        center.add(tabs, BorderLayout.NORTH);
        center.add(scroll, BorderLayout.CENTER);
        body.add(center, BorderLayout.CENTER);
        JPanel footer = new JPanel(new BorderLayout(6, 0));
        JPanel right = new JPanel(new FlowLayout(FlowLayout.RIGHT, 4, 0));
        right.add(refresh);
        right.add(save);
        footer.add(message, BorderLayout.CENTER);
        footer.add(right, BorderLayout.EAST);
        body.add(footer, BorderLayout.SOUTH);
        save.setToolTipText("전체 진단 결과를 log/diagnostics/manual.txt에 덮어씁니다.");
        start.addActionListener(e -> Open(PERF, true));
        stop.addActionListener(e -> Request(STOP));
        reset.addActionListener(e -> Request(RESET));
        refresh.addActionListener(e -> Request(REFRESH));
        save.addActionListener(e -> Request(SAVE));
        tabs.addChangeListener(e -> Request(REFRESH));
        timer.setCoalesce(true);
        chocco.ConfigureResize(getRootPane());
    }

    void Open(int view, boolean begin) {
        if (closed) return;
        if (!isVisible()) setVisible(true);
        toFront();
        timer.start();
        if (begin && !busy) {
            // Select the tab without submitting two jobs.
            busy = true;
            tabs.setSelectedIndex(view);
            busy = deferred = false;
            Request(START);
        } else if (view == tabs.getSelectedIndex()) Request(REFRESH);
        else tabs.setSelectedIndex(view);
    }

    private void OnRefresh() {
        if (closed) return;
        int seconds = CProfile.GetRemainingSeconds();
        boolean completed = running && seconds == 0;
        running = seconds > 0;
        status.setText(running ? "  측정 중  ·  " + seconds + "초 남음" : "  측정 대기");
        status.setForeground(running ? new Color(0, 110, 82) : new Color(68, 82, 100));
        start.setEnabled(!busy && !running);
        stop.setEnabled(!busy && running);
        reset.setEnabled(!busy && !running);
        save.setEnabled(!busy);
        refresh.setEnabled(!busy);
        if (completed) Request(REFRESH);
    }

    private void Request(int action) {
        if (closed) return;
        if (busy) { deferred = true; return; }
        final int view = tabs.getSelectedIndex();
        busy = true;
        OnRefresh();
        message.setText("보고서 준비 중…");
        worker.execute(() -> {
            String result = "", info;
            try {
                info = Execute(action);
                result = Render(view);
            } catch (Exception | LinkageError failure) {
                info = "진단 실패 · " + failure.getClass().getSimpleName();
            }
            String report = result, note = info;
            SwingUtilities.invokeLater(() -> {
                if (closed) return;
                busy = false;
                if (view == tabs.getSelectedIndex()) {
                    text.setText(report);
                    text.setCaretPosition(0);
                }
                message.setText(note);
                if (deferred) {
                    deferred = false;
                    Request(REFRESH);
                } else OnRefresh();
            });
        });
    }

    private String Execute(int action) throws java.io.IOException {
        if (action == START && !closed && !CProfile.IsActive()) {
            String baseline = CReport.ReportMemory();
            classWork = CWorldReport.GetClassWork();
            if (!closed && CProfile.StartProfile()) {
                owner = CProfile.GetEpoch();
                before = baseline;
                comparison = "";
            }
        } else if (action == STOP) {
            CProfile.StopProfile();
        } else if (action == RESET && CProfile.ResetProfile()) {
            before = comparison = "";
            classWork = null;
            owner = 0;
        }
        if (!CProfile.IsActive() && !before.isEmpty()) {
            comparison = "\n\n" + CWorldReport.ReportClassWorkDelta(classWork)
                    + "\n측정 직전\n" + before + "\n측정 종료 후\n" + CReport.ReportMemory();
            classWork = null;
            before = "";
            owner = 0;
        }
        if (action == SAVE) return CCrashReport.SaveReport(CCrashReport.ReportStatus() + comparison);
        return LocalTime.now().withNano(0) + "   ·   " + (CProfile.IsActive()
                ? "화면은 다시 읽기 또는 종료 시 갱신됩니다." : "쓰기 대기량과 분포는 조회 시점 기준입니다.");
    }

    private String Render(int view) {
        return switch (view) {
            case WORLD -> CWorldReport.ReportClassWorkRefCount() + comparison;
            case MEMORY -> CReport.ReportMemory() + comparison;
            case PACKETS -> CReport.ReportPacketBufferUsage() + "\n\n" + CProfile.ReportProfile();
            case QS -> CQueryStat.QsReport();
            case INCIDENT -> "자동 기록   log/diagnostics/incident-0~3.txt   ·   분당 최대 한 번\n"
                    + CCrashReport.GetLastReport() + "\n\n" + CCrashReport.ReportStatus();
            default -> CProfile.ReportProfile() + comparison;
        };
    }

    @Override public void dispose() {
        if (!closed) {
            closed = true;
            timer.stop();
            if (getOwner() instanceof chocco parent) parent.ReleaseStatusWindow(this);
            worker.getQueue().clear();
            // A start may still be warming up JDBC proxies. Serialize cancellation
            // after that job and never wait for it on Swing's event thread.
            worker.execute(() -> CProfile.CancelProfile(owner));
            worker.shutdown();
            // CachedPainter may keep a button or scrollbar in a SoftReference.
            // Detach both the action callbacks and the parent chain on disposal.
            chocco.ReleaseButtons(start, stop, refresh, reset, save);
            for (var listener : tabs.getChangeListeners()) tabs.removeChangeListener(listener);
            text.setText("");
            getContentPane().removeAll();
        }
        super.dispose();
    }
}
