package l1j.server.swing;

import java.awt.BorderLayout;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.FlowLayout;
import java.awt.Font;
import java.awt.GridLayout;
import java.awt.Insets;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.management.ManagementFactory;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.prefs.Preferences;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.ImageIcon;
import javax.swing.JButton;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JMenu;
import javax.swing.JMenuBar;
import javax.swing.JMenuItem;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTabbedPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.UIManager;
import javax.swing.border.BevelBorder;

import com.sun.management.OperatingSystemMXBean;

import l1j.server.Config;
import l1j.server.Server;
import l1j.server.server.authd.CAccountContainer;
import l1j.server.server.GameServer;
import l1j.server.server.logd.CLogD;
import l1j.server.server.datatables.IpTable;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.utils.SystemUtil;


public class chocco extends JFrame {
    private static final long serialVersionUID = 1L;

    private static final Color WIN_FACE = new Color(212, 208, 200);
    private static final Color WIN_TEXT = Color.BLACK;
    private static final Color LOG_BG = Color.BLACK;
    private static final Color LOG_FG = new Color(210, 210, 210);
    private static final Font FIXED_FONT = new Font("Monospaced", Font.PLAIN, 12);
    private static final Font UI_FONT = new Font("Dialog", Font.PLAIN, 12);
    private static final DateTimeFormatter SERVER_CLOCK = DateTimeFormatter.ofPattern("HH:mm");
    private static final Preferences WINDOW_PREFS = Preferences.userRoot().node("Software/PROJECT_L1/LINEAGE_SERVER");

    public static boolean inf;
    public static String[] save_text = new String[7];
    public static boolean serverstart;
    public static int check = 0;
    public static int x_size = 0;
    public static int count = 0;
    public static boolean _isManagerCommands = false;
    public static long cpu;

    private long serverStartAt;

    // 기존 코드/외부 참조 호환 필드.
    private ImageIcon so = new ImageIcon("data/img/so.jpg");
    private ImageIcon in = new ImageIcon("data/img/in.jpg");

    private JButton set, saveStartup, clearStartup;
    private JLabel settingStatus;
    private boolean savingStartup;
    private String startupStatus = CManagerSettings.FILE;
    // Owned exclusively by the existing Swing event thread.
    private static boolean showConnections;
    private static long pendingConnections;

    public static void OnNewConnection() {
        if (showConnections) ++pendingConnections;
    }

    private void DisplayConnections(String clock) {
        if (showConnections && pendingConnections != 0 && setting == settingsWindow) {
            long admissions = pendingConnections;
            pendingConnections = 0;
            appendLog(txtHistory, "[" + clock + "] 신규 접속 " + admissions + "건 · 유저 목록 등록 기준");
        }
    }
    public static volatile JLabel first, label2, stime;
    private JLabel label1, label4, lblThread, lblCPU;
    public static javax.swing.JLayeredPane layout1;
    private JTextField chat, name, exp, lawful, karma, adena, item, weightlimit, chatlvl, maxuser;
    private JTabbedPane tabframe, chocco;
    private JScrollPane spGlobalChat, spClanChat, spPartyChat, spWhisper, spShop, spTrade, spWarehouse, spEnchant, spPickup, spUserList;

    public static volatile JTextArea txtGlobalChat, txtClanChat, txtPartyChat, txtWhisper, txtShop, txtTrade, txtWarehouse, txtEnchant, txtPickup;
    public static volatile JTextArea txtHistory;
    public static volatile java.awt.List userlist, iplist;
    private javax.swing.JPopupMenu popmenu1, popmenu2;
    private JMenuItem menu1, menu2, menu3, menu4, menu5, menu6, menu7;

    public static JFrame setting;
    private JLabel exp1, lawful1, karma1, adena1, item1, weightlimit1, chatlvl1, maxuser1;

    private JFrame userFrame;
    private JFrame settingsWindow;
    private javax.swing.SwingWorker<String, Void> networkWorker;
    private javax.swing.Timer poolTimer;
    private JTextArea statusArea;
    private CL2StatusWnd statusWindow;
    private long nextCommonUpdate;
    private String commonStatus = "진단 대기";

    void ReleaseStatusWindow(CL2StatusWnd window) {
        if (statusWindow == window) statusWindow = null;
    }

    private void ShowStatusWindow(int view, boolean begin) {
        if (managerDisposed) return;
        if (statusWindow == null || !statusWindow.isDisplayable()) statusWindow = new CL2StatusWnd(this);
        statusWindow.Open(view, begin);
    }

    // Status worker only. A new detail snapshot is limited to once every five seconds.
    private String DisplayCommon() {
        final long now = System.nanoTime();
        if (nextCommonUpdate == 0 || now - nextCommonUpdate >= 0) {
            nextCommonUpdate = now + TimeUnit.SECONDS.toNanos(5);
            String backlog = l1j.server.diagnostics.CNetworkReport.ReportPacketBufferUsage();
            int split = backlog.indexOf("  ·  소켓");
            if (split > 0) backlog = backlog.substring(0, split) + (backlog.contains("(일부)") ? " (일부)" : "");
            commonStatus = l1j.server.diagnostics.CWorldReport.GetNpcCount().replace(" · 아이템", "\n아이템")
                    + (serverstart ? "\n예약 NPC " + l1j.server.server.model.npc.ai.CNPCServer.GetScheduledCount() : "")
                    + "\n" + l1j.server.diagnostics.CReport.GetGCStatus()
                    + "\nI/O 대기 진입 " + Server.GetSleepCount() + "회\n" + backlog;
        }
        return commonStatus;
    }

    private ScheduledExecutorService monitorScheduler;
    private final java.util.concurrent.atomic.AtomicBoolean statusUpdatePending = new java.util.concurrent.atomic.AtomicBoolean();
    private volatile boolean managerDisposed;
    private volatile Runnable latestStatus;
    private javax.swing.JDialog poolWindow;

    public chocco() {
        this(true);
    }

    // A real UI can be exercised without booting a game server or database.
    chocco(boolean autoStart) {
        initComponents();
        ConfigureResize(getRootPane());
        restoreWindowBounds();
        x_size = getHeight();

        addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent e) {
                onCloseRequest();
            }
        });

        if (autoStart) { startMonitoring(); stMouseClicked(); }
    }

    // A software back buffer can be recreated at each new window size. Descendant
    // panels may also request growing buffers when only the root is disabled.
    // Paint this manager directly. Never change the process-wide RepaintManager.
    static void ConfigureResize(java.awt.Component component) {
        if (component instanceof javax.swing.JComponent view && view.isDoubleBuffered()) {
            view.setDoubleBuffered(false);
        }
        if (component instanceof java.awt.Container group) {
            for (java.awt.Component child : group.getComponents()) ConfigureResize(child);
        }
    }

    static void ReleaseButtons(JButton... buttons) {
        for (JButton button : buttons) {
            for (var action : button.getActionListeners()) button.removeActionListener(action);
        }
    }

    @Override public void dispose() {
        if (!SwingUtilities.isEventDispatchThread()) {
            try { SwingUtilities.invokeAndWait(this::dispose); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
            catch (java.lang.reflect.InvocationTargetException failure) { throw new IllegalStateException(failure.getCause()); }
            return;
        }
        if (!managerDisposed) {
            managerDisposed = true;
            if (statusWindow != null) { statusWindow.dispose(); statusWindow = null; }
            latestStatus = null;
            if (monitorScheduler != null) monitorScheduler.shutdownNow();
            if (poolTimer != null) poolTimer.stop();
            if (poolWindow != null) poolWindow.dispose();
            if (networkWorker != null) networkWorker.cancel(false);
            if (userFrame != null) userFrame.dispose();
            if (settingsWindow != null) {
                ReleaseButtons(set, saveStartup, clearStartup);
                settingsWindow.getContentPane().removeAll();
                settingsWindow.dispose();
            }

            // Some Swing themes retain the painted menu bar in a soft image
            // cache. Break both parent and command-listener paths to this frame.
            JMenuBar menuBar = getJMenuBar();
            if (menuBar != null) {
                setJMenuBar(null);
                menuBar.removeAll();
            }

            // The legacy fields are entry points for server-side UI callbacks.
            // Never clear a newer manager's targets when an older frame closes.
            if (setting == settingsWindow) {
                showConnections = false;
                pendingConnections = 0;
                setting = null;
                first = label2 = stime = null;
                layout1 = null;
                userlist = iplist = null;
                txtGlobalChat = txtClanChat = txtPartyChat = txtWhisper = null;
                txtShop = txtTrade = txtWarehouse = txtEnchant = txtPickup = txtHistory = null;
            }
            for (int i = 0; i < tabframe.getTabCount(); i++) {
                if (tabframe.getComponentAt(i) instanceof JScrollPane pane
                        && pane.getViewport().getView() instanceof JTextArea log) {
                    ManagerLogBuffer.Retire(log);
                    pane.setViewportView(null);
                }
            }
            tabframe.removeAll();
        }
        super.dispose();
    }

    private void publishStatus(Runnable update) {
        if (managerDisposed) return;
        latestStatus = update;
        if (statusUpdatePending.compareAndSet(false, true)) SwingUtilities.invokeLater(() -> {
            try { Runnable current = latestStatus; if (!managerDisposed && current != null) current.run(); }
            finally { latestStatus = null; statusUpdatePending.set(false); }
        });
    }

    private void initComponents() {
        setDefaultCloseOperation(javax.swing.WindowConstants.DO_NOTHING_ON_CLOSE);
        setTitle("Lineage Server");
        setName("LineageServer");
        setResizable(true);
        setMinimumSize(new Dimension(640, 480));
        setSize(640, 480);

        getContentPane().setBackground(WIN_FACE);
        getContentPane().setLayout(new BorderLayout(2, 2));

        // Preserve the public compatibility field without creating unused toolbars.
        layout1 = new javax.swing.JLayeredPane();
        setJMenuBar(buildMenuBar());

        // -----------------------------------------------------------------
        // Left: existing L1J logs, kept because they are genuinely useful.
        // Styled like an old fixed-font server console.
        // -----------------------------------------------------------------
        tabframe = new JTabbedPane();
        tabframe.setFont(UI_FONT);
        tabframe.setBackground(WIN_FACE);
        tabframe.setTabLayoutPolicy(JTabbedPane.SCROLL_TAB_LAYOUT);

        spGlobalChat = addLogTab("전체", txtGlobalChat = createLogArea());
        spClanChat = addLogTab("혈맹", txtClanChat = createLogArea());
        spPartyChat = addLogTab("파티", txtPartyChat = createLogArea());
        spWhisper = addLogTab("귓속말", txtWhisper = createLogArea());
        spShop = addLogTab("NPC 상점", txtShop = createLogArea());
        spTrade = addLogTab("거래", txtTrade = createLogArea());
        spWarehouse = addLogTab("창고", txtWarehouse = createLogArea());
        spEnchant = addLogTab("인챈트", txtEnchant = createLogArea());
        spPickup = addLogTab("아이템", txtPickup = createLogArea());
        addLogTab("기록", txtHistory = createLogArea());

        JPanel logPanel = new JPanel(new BorderLayout());
        logPanel.setBackground(WIN_FACE);
        logPanel.setBorder(BorderFactory.createBevelBorder(BevelBorder.LOWERED));
        logPanel.add(tabframe, BorderLayout.CENTER);

        JPanel statusPanel = buildStatusPanel();
        statusPanel.setPreferredSize(new Dimension(300, 0));

        JPanel center = new JPanel(new BorderLayout(3, 0));
        center.setBackground(WIN_FACE);
        center.setBorder(BorderFactory.createEmptyBorder(2, 2, 0, 2));
        center.add(logPanel, BorderLayout.CENTER);
        center.add(statusPanel, BorderLayout.EAST);
        getContentPane().add(center, BorderLayout.CENTER);

        // -----------------------------------------------------------------
        // Bottom: God's Voice / whisper line. Empty name = world broadcast.
        // -----------------------------------------------------------------
        JPanel commandBar = new JPanel(new BorderLayout(3, 0));
        commandBar.setBackground(WIN_FACE);
        commandBar.setBorder(BorderFactory.createEmptyBorder(3, 3, 3, 3));

        name = new JTextField();
        name.setFont(UI_FONT);
        name.setToolTipText("캐릭터명 (비워두면 전체 공지)");
        name.setPreferredSize(new Dimension(95, 22));

        chat = new JTextField();
        chat.setFont(UI_FONT);
        chat.addKeyListener(new java.awt.event.KeyAdapter() {
            @Override
            public void keyPressed(java.awt.event.KeyEvent evt) {
                chatKeyPressed(evt);
            }
        });

        JLabel voice = new JLabel("전체 공지");
        voice.setFont(UI_FONT);
        voice.setPreferredSize(new Dimension(72, 22));

        stime = new JLabel("--:--", SwingConstants.RIGHT);
        stime.setFont(FIXED_FONT);
        stime.setPreferredSize(new Dimension(52, 22));

        commandBar.add(name, BorderLayout.WEST);

        JPanel voicePanel = new JPanel(new BorderLayout(3, 0));
        voicePanel.setBackground(WIN_FACE);
        voicePanel.add(voice, BorderLayout.WEST);
        voicePanel.add(chat, BorderLayout.CENTER);
        commandBar.add(voicePanel, BorderLayout.CENTER);
        commandBar.add(stime, BorderLayout.EAST);
        getContentPane().add(commandBar, BorderLayout.SOUTH);

        // Existing user/IP manager is retained, but moved behind Report > User.
        initUserManager();
        initServerSetting();
    }


    private void restoreWindowBounds() {
        int x = WINDOW_PREFS.getInt("posx", 0);
        int y = WINDOW_PREFS.getInt("posy", 0);
        int w = Math.max(640, WINDOW_PREFS.getInt("sizex", 640));
        int h = Math.max(480, WINDOW_PREFS.getInt("sizey", 480));
        java.awt.Rectangle screen = getGraphicsConfiguration().getBounds();
        for (java.awt.GraphicsDevice device : java.awt.GraphicsEnvironment.getLocalGraphicsEnvironment().getScreenDevices()) {
            java.awt.Rectangle candidate = device.getDefaultConfiguration().getBounds();
            if (candidate.contains(x, y)) { screen = candidate; break; }
        }
        w = Math.min(w, Math.max(640, screen.width)); h = Math.min(h, Math.max(480, screen.height));
        x = Math.max(screen.x, Math.min(x, screen.x + screen.width - w));
        y = Math.max(screen.y, Math.min(y, screen.y + screen.height - h));
        setBounds(x, y, w, h);
    }

    private void saveWindowBounds() {
        WINDOW_PREFS.putInt("posx", getX());
        WINDOW_PREFS.putInt("posy", getY());
        WINDOW_PREFS.putInt("sizex", getWidth());
        WINDOW_PREFS.putInt("sizey", getHeight());
    }

    private JMenuBar buildMenuBar() {
        JMenuBar bar = new JMenuBar();
        bar.setFont(UI_FONT);
        bar.setBackground(WIN_FACE);

        JMenu file = menu("파일");
        addItem(file, "장애 기록 및 보고", () -> ShowStatusWindow(CL2StatusWnd.INCIDENT, false));
        file.addSeparator();
        addItem(file, "종료", this::onCloseRequest);

        JMenu diagnostics = menu("성능 분석");
        addItem(diagnostics, "60초 정밀 진단", () -> ShowStatusWindow(CL2StatusWnd.PERF, true));
        addItem(diagnostics, "프로파일 · 처리 시간", () -> ShowStatusWindow(CL2StatusWnd.PERF, false));
        addItem(diagnostics, "패킷 · 전송 대기", () -> ShowStatusWindow(CL2StatusWnd.PACKETS, false));
        addItem(diagnostics, "DB · 느린 쿼리", () -> ShowStatusWindow(CL2StatusWnd.QS, false));
        addItem(diagnostics, "객체 수명 · 월드 분포", () -> ShowStatusWindow(CL2StatusWnd.WORLD, false));

        JMenu report = menu("보고서");
        addItem(report, "메모리", () -> ShowStatusWindow(CL2StatusWnd.MEMORY, false));
        addItem(report, "인스턴스", () -> ShowStatusWindow(CL2StatusWnd.WORLD, false));
        JMenu creature = menu("크리처 분포");
        addItem(creature, "유저 분포", this::showUserManager);
        addItem(creature, "NPC 분포", () -> ShowStatusWindow(CL2StatusWnd.WORLD, false));
        report.add(creature);
        addItem(report, "아이템 분포", () -> ShowStatusWindow(CL2StatusWnd.WORLD, false));
        addItem(report, "유저가 있는 맵의 몬스터", () -> ShowStatusWindow(CL2StatusWnd.WORLD, false));
        addItem(report, "NPC AI 지연", () -> ShowStatusWindow(CL2StatusWnd.PERF, false));
        addItem(report, "소켓", () -> showNetworkReport("소켓", this::networkSockets));
        addItem(report, "유저", this::showUserManager);
        addItem(report, "참조·수명 상태", () -> showNetworkReport("참조·수명 상태", this::networkReferences));
        addItem(report, "풀·회수 진단", this::showPoolReport);
        addItem(report, "서버 시간", this::ReportTime);
        addItem(report, "경로 · NPC 대화 데이터", () -> showNetworkReport("경로 · NPC 대화 데이터", () ->
                l1j.server.server.model.ai.core.PathNodeWorld.ReportPathNodes() + "\n\n"
                + l1j.server.server.model.npc.dialog.NPCTalkDataTable.ReportNpcTalk()));
        addItem(report, "공유 팩토리 보고", () -> ShowStatusWindow(CL2StatusWnd.WORLD, false));

        JMenu broadcast = menu("방송");
        addItem(broadcast, "서버 종료", () -> exMouseClicked(null));
        addItem(broadcast, "전체 공지", this::showGodsVoiceDialog);
        broadcast.addSeparator();
        addItem(broadcast, "이벤트 / 버프", () -> bufMouseClicked(null));

        JMenu setMenu = menu("설정");
        addDisabledItem(setMenu, "유저 공격 차단");
        addItem(setMenu, "시간 조회", this::ReportTime);
        var connections = new javax.swing.JCheckBoxMenuItem("신규 접속 출력");
        connections.setToolTipText("기록 탭에 신규 접속 건수만 모아서 표시합니다.");
        connections.addActionListener(e -> {
            if (managerDisposed || setting != settingsWindow) return;
            showConnections = connections.isSelected();
            pendingConnections = 0;
            appendLog(txtHistory, "신규 접속 집계 " + (showConnections ? "시작" : "종료"));
        });
        setMenu.add(connections);
        addDisabledItem(setMenu, "HTML 캐시");
        addItem(setMenu, "접속 인원 제한", this::openServerSetting);
        addDisabledItem(setMenu, "유저 길찾기");
        addDisabledItem(setMenu, "월드 충돌");
        addDisabledItem(setMenu, "파티 매칭");
        setMenu.addSeparator();
        addItem(setMenu, "서버 설정", this::openServerSetting);

        JMenu log = menu("로그");
        addItem(log, "LogD 상태", () -> showNetworkReport("LogD 상태", () -> {
            long[] ui = ManagerLogBuffer.diagnostics();
            return CLogD.ReportStatus() + "\n\n화면 로그   대기 " + ui[0] + "건   "
                    + ui[1] + "자   생략 " + ui[2] + "건";
        }));
        log.addSeparator();
        addItem(log, "로컬 로그 지우기", () -> logclMouseClicked(null));

        JMenu reload = menu("리로드");
        addDisabledItem(reload, "이동체");
        addDisabledItem(reload, "패스노드");
        reload.addSeparator();
        addItem(reload, "매니저 명령", () -> openManagerCommands(getX() + 80, getY() + 80));

        JMenu help = menu("도움말");
        addItem(help, "정보...", () -> JOptionPane.showMessageDialog(
                this,
                "Lineage Server\nL1J Server Manager",
                "Lineage Server",
                JOptionPane.INFORMATION_MESSAGE));

        JMenu petition = menu("청원");
        addDisabledItem(petition, "연결");
        addDisabledItem(petition, "닫기");

        bar.add(file);
        bar.add(report);
        bar.add(diagnostics);
        bar.add(broadcast);
        bar.add(setMenu);
        bar.add(log);
        bar.add(reload);
        bar.add(help);
        bar.add(petition);
        return bar;
    }

    private JMenu menu(String text) {
        JMenu m = new JMenu(text);
        m.setFont(UI_FONT);
        return m;
    }

    private void addItem(JMenu menu, String text, Runnable action) {
        JMenuItem item = new JMenuItem(text);
        item.setFont(UI_FONT);
        item.addActionListener(e -> action.run());
        menu.add(item);
    }

    private void showNetworkReport(String title, java.util.function.Supplier<String> read) {
        if (managerDisposed || networkWorker != null) return;
        networkWorker = new javax.swing.SwingWorker<String, Void>() {
            protected String doInBackground() { return read.get(); }
            protected void done() {
                networkWorker = null;
                if (managerDisposed || isCancelled()) return;
                try { showSimpleReport(title, get()); }
                catch (InterruptedException failure) { Thread.currentThread().interrupt(); showSimpleReport(title, "조회가 중단되었습니다."); }
                catch (java.util.concurrent.ExecutionException failure) { showSimpleReport(title, "서버가 시작/종료 중이거나 조회할 수 없습니다: " + failure.getCause()); }
            }
        };
        networkWorker.execute();
    }
    private String networkSockets() {
        long[][] rows = Server.ReportSocket(513);
        StringBuilder text = new StringBuilder("소켓 표본 (최대 512개) ").append(Math.min(512, rows.length))
                .append("\n[id,number,socket,closing,terminal,packetLease,readPosted,writePosted,approxPendingBytes,addressFamily,ipv4,port]\n");
        for (int i = 0; i < Math.min(rows.length, 512); i++) text.append(java.util.Arrays.toString(rows[i])).append('\n');
        if (rows.length > 512) text.append("최대 512개 표시\n");
        return text.toString();
    }
    private String networkReferences() {
        return "[보유 번호 소켓,로그인 소켓,진입 계정,중복 진입 거절]\n"
                + java.util.Arrays.toString(l1j.server.Server.networkAccountRegistryDiagnostics())
                + "\n" + networkSockets();
    }

    private void ReportTime() {
        int seconds = l1j.server.server.model.gametime.CGameTime.getSecondOfDay();
        String phase = seconds < 6 * 3600 || seconds >= 18 * 3600 ? "밤" : "낮";
        var wall = java.time.ZonedDateTime.now(java.time.ZoneId.of("Asia/Seoul"));
        String uptime = serverStartAt > 0L ? formatElapsed(Math.max(0L, System.currentTimeMillis() - serverStartAt)) : "시작 전";
        showSimpleReport("서버 시간", "한국 시각   " + wall.format(DateTimeFormatter.ofPattern("uuuu-MM-dd HH:mm:ss"))
                + "\n서버 현지 시각   " + LocalTime.now().withNano(0) + "  " + java.time.ZoneId.systemDefault()
                + "\n게임 시각   " + LocalTime.ofSecondOfDay(seconds) + "  " + phase
                + "\n가동 시간   " + uptime);
    }

    private void showPoolReport() {
        if (poolWindow != null && poolWindow.isDisplayable()) { poolWindow.toFront(); return; }
        javax.swing.JDialog dialog = new javax.swing.JDialog(this, "풀·회수 진단", false);
        dialog.setDefaultCloseOperation(javax.swing.WindowConstants.DISPOSE_ON_CLOSE);
        JTextArea area = new JTextArea(24, 85); area.setEditable(false); area.setFont(FIXED_FONT);
        dialog.add(new JScrollPane(area));
        ConfigureResize(dialog.getRootPane());
        dialog.pack(); dialog.setLocationRelativeTo(this); poolWindow = dialog;
        java.util.concurrent.atomic.AtomicBoolean busy = new java.util.concurrent.atomic.AtomicBoolean();
        Runnable refresh = () -> {
            if (!dialog.isDisplayable() || !busy.compareAndSet(false, true)) return;
            new javax.swing.SwingWorker<String, Void>() {
                protected String doInBackground() {
                    Runtime r = Runtime.getRuntime();
                    StringBuilder text = new StringBuilder("JVM heap 사용/확보/최대 bytes=")
                            .append(r.totalMemory()-r.freeMemory()).append('/').append(r.totalMemory()).append('/').append(r.maxMemory()).append('\n');
                    for (java.lang.management.BufferPoolMXBean p : ManagementFactory.getPlatformMXBeans(java.lang.management.BufferPoolMXBean.class))
                        if (p.getName().equals("direct")) text.append("JVM direct 전체 bytes=").append(p.getMemoryUsed()).append('\n');
                    text.append("프로세스/Native 메모리는 위 JVM 수치와 범위가 다릅니다.\n")
                        .append(Server.ReportBufferPool()).append("\n화면로그 [대기건수,대기글자,생략건수,갱신예약]=")
                        .append(java.util.Arrays.toString(ManagerLogBuffer.diagnostics()))
                        .append("\nLogD ").append(CLogD.ReportStatus());
                    return text.toString();
                }
                protected void done() {
                    try { if (dialog.isDisplayable()) { area.setText(get()); area.setCaretPosition(0); } }
                    catch (Exception failure) { if (dialog.isDisplayable()) area.setText("진단을 조회할 수 없습니다: " + failure); }
                    finally { busy.set(false); }
                }
            }.execute();
        };
        javax.swing.Timer timer = new javax.swing.Timer(2000, e -> refresh.run());
        poolTimer = timer;
        dialog.addWindowListener(new WindowAdapter() {
            @Override public void windowClosed(WindowEvent e) {
                timer.stop();
                dialog.getContentPane().removeAll();
                if (poolWindow == dialog) { poolWindow = null; poolTimer = null; }
            }
        });
        dialog.setVisible(true); refresh.run(); timer.start();
    }

    private void addDisabledItem(JMenu menu, String text) {
        JMenuItem item = new JMenuItem(text);
        item.setFont(UI_FONT);
        item.setEnabled(false);
        menu.add(item);
    }

    private JScrollPane addLogTab(String title, JTextArea area) {
        JScrollPane sp = new JScrollPane(area);
        sp.getViewport().setBackground(LOG_BG);
        tabframe.addTab(title, sp);
        return sp;
    }

    private JPanel buildStatusPanel() {
        JPanel outer = new JPanel();
        outer.setLayout(new BoxLayout(outer, BoxLayout.Y_AXIS));
        outer.setBackground(WIN_FACE);
        outer.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createBevelBorder(BevelBorder.LOWERED),
                BorderFactory.createEmptyBorder(5, 7, 5, 7)));

        JLabel title = new JLabel("Release-1(최고속), [서버상태]");
        title.setFont(FIXED_FONT);
        title.setForeground(WIN_TEXT);
        title.setAlignmentX(LEFT_ALIGNMENT);

        first = new JLabel("상태 : 준비");
        first.setFont(FIXED_FONT);
        first.setForeground(new Color(0, 0, 128));
        first.setAlignmentX(LEFT_ALIGNMENT);

        statusArea = new JTextArea();
        statusArea.setEditable(false);
        statusArea.setFocusable(false);
        statusArea.setOpaque(false);
        statusArea.setFont(FIXED_FONT);
        statusArea.setForeground(WIN_TEXT);
        statusArea.setLineWrap(false);
        statusArea.setText("서버 시작 대기\n\n성능 분석 메뉴에서 60초 진단을 시작하세요.");
        statusArea.setAlignmentX(LEFT_ALIGNMENT);

        JPanel javaStats = new JPanel(new GridLayout(4, 1, 0, 1));
        javaStats.setBackground(WIN_FACE);
        javaStats.setAlignmentX(LEFT_ALIGNMENT);
        javaStats.setBorder(BorderFactory.createTitledBorder("서버 상태"));

        label1 = statLabel("접속자        :");
        label2 = statLabel(" 0명");
        label4 = statLabel("메모리        : 0 MB");
        lblThread = statLabel("스레드        : 0");
        lblCPU = statLabel("CPU          : 0%");

        JPanel connected = new JPanel(new BorderLayout());
        connected.setBackground(WIN_FACE);
        connected.add(label1, BorderLayout.WEST);
        connected.add(label2, BorderLayout.CENTER);

        javaStats.add(connected);
        javaStats.add(label4);
        javaStats.add(lblThread);
        javaStats.add(lblCPU);

        outer.add(title);
        outer.add(Box.createVerticalStrut(3));
        outer.add(first);
        outer.add(Box.createVerticalStrut(8));
        outer.add(statusArea);
        outer.add(Box.createVerticalGlue());
        outer.add(javaStats);
        return outer;
    }

    private JLabel statLabel(String text) {
        JLabel label = new JLabel(text);
        label.setFont(FIXED_FONT);
        label.setForeground(WIN_TEXT);
        return label;
    }

    private void initUserManager() {
        userlist = new java.awt.List();
        iplist = new java.awt.List();
        userlist.setFont(FIXED_FONT);
        iplist.setFont(FIXED_FONT);

        popmenu1 = new javax.swing.JPopupMenu();
        popmenu2 = new javax.swing.JPopupMenu();
        menu1 = new JMenuItem("강제종료");
        menu2 = new JMenuItem("아이피차단");
        menu3 = new JMenuItem("캐릭터정보");
        menu4 = new JMenuItem("아이피 삭제(List)");
        menu5 = new JMenuItem("아이피 삭제(dB, List)");
        menu6 = new JMenuItem("선물 주기");
        menu7 = new JMenuItem("귓속말");

        menu1.setIcon(in); menu1.addActionListener(e -> menu1ActionPerformed(e)); popmenu1.add(menu1);
        menu2.setIcon(in); menu2.addActionListener(e -> menu2ActionPerformed(e)); popmenu1.add(menu2);
        menu7.setIcon(in); menu7.addActionListener(e -> menu7ActionPerformed(e)); popmenu1.add(menu7);
        menu3.setIcon(in); menu3.addActionListener(e -> menu3ActionPerformed(e)); popmenu1.add(menu3);
        menu6.setIcon(in); menu6.addActionListener(e -> menu6ActionPerformed(e)); popmenu1.add(menu6);
        menu4.setIcon(in); menu4.addActionListener(e -> menu4ActionPerformed(e)); popmenu2.add(menu4);
        menu5.setIcon(in); menu5.addActionListener(e -> menu5ActionPerformed(e)); popmenu2.add(menu5);

        userlist.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent evt) { userlistMouseClicked(evt); }
        });
        iplist.addMouseListener(new java.awt.event.MouseAdapter() {
            @Override public void mouseClicked(java.awt.event.MouseEvent evt) { iplistMouseClicked(evt); }
        });
        userlist.addActionListener(e -> userlistActionPerformed(e));

        chocco = new JTabbedPane();
        chocco.setFont(UI_FONT);
        chocco.addTab("유저", so, userlist);
        chocco.addTab("IP", so, iplist);

        userFrame = new JFrame("유저 관리");
        userFrame.setDefaultCloseOperation(JFrame.HIDE_ON_CLOSE);
        userFrame.setSize(300, 420);
        userFrame.setLocation(getX() + 80, getY() + 80);
        userFrame.getContentPane().setLayout(new BorderLayout());
        userFrame.getContentPane().add(chocco, BorderLayout.CENTER);
        ConfigureResize(userFrame.getRootPane());
    }

    private void showUserManager() {
        if (userFrame == null) return;
        if (!userFrame.isVisible()) {
            userFrame.setLocation(getX() + 80, getY() + 80);
        }
        userFrame.setVisible(true);
        userFrame.toFront();
    }

    private void initServerSetting() {
        showConnections = false;
        pendingConnections = 0;
        setting = settingsWindow = new JFrame("서버 설정");
        setting.setDefaultCloseOperation(JFrame.HIDE_ON_CLOSE);
        setting.setResizable(false);

        chatlvl = new JTextField("", 5);
        maxuser = new JTextField("", 5);
        exp = new JTextField("", 5);
        adena = new JTextField("", 5);
        item = new JTextField("", 5);
        weightlimit = new JTextField("", 5);
        lawful = new JTextField("", 5);
        karma = new JTextField("", 5);
        set = new JButton("지금 적용");

        chatlvl1 = new JLabel(" 채팅 레벨");
        maxuser1 = new JLabel(" 최대 인원 (다음 시작)");
        exp1 = new JLabel("경험치 배율");
        adena1 = new JLabel("아데나 배율");
        item1 = new JLabel("아이템 배율");
        weightlimit1 = new JLabel("무게 배율");
        lawful1 = new JLabel("라우풀 배율");
        karma1 = new JLabel("카르마 배율");

        JPanel panel = new JPanel(new GridLayout(0, 2, 5, 3));
        panel.setBackground(WIN_FACE);
        panel.setBorder(BorderFactory.createEmptyBorder(8, 8, 8, 8));
        panel.add(chatlvl1); panel.add(chatlvl);
        panel.add(maxuser1); panel.add(maxuser);
        panel.add(exp1); panel.add(exp);
        panel.add(adena1); panel.add(adena);
        panel.add(item1); panel.add(item);
        panel.add(weightlimit1); panel.add(weightlimit);
        panel.add(lawful1); panel.add(lawful);
        panel.add(karma1); panel.add(karma);

        set.setMargin(new Insets(2, 8, 2, 8));
        set.addActionListener(e -> setMouseClicked(null));

        saveStartup = new JButton("다음 시작용 저장");
        clearStartup = new JButton("저장 해제");
        saveStartup.addActionListener(e -> SaveSettings(false));
        clearStartup.addActionListener(e -> SaveSettings(true));
        JPanel actions = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        actions.add(clearStartup);
        actions.add(saveStartup);
        actions.add(set);
        JPanel bottom = new JPanel(new GridLayout(0, 1));
        bottom.setBorder(BorderFactory.createEmptyBorder(0, 8, 4, 8));
        bottom.add(new JLabel("지금 적용은 현재 실행에만 반영됩니다. 최대 인원은 시작할 때만 바뀝니다."));
        bottom.add(new JLabel("다음 시작용 저장은 8개 항목을 별도로 저장합니다. 현재 값은 유지됩니다."));
        settingStatus = new JLabel(CManagerSettings.FILE);
        bottom.add(settingStatus);
        bottom.add(actions);
        setting.getContentPane().setLayout(new BorderLayout());
        setting.getContentPane().add(panel, BorderLayout.CENTER);
        setting.getContentPane().add(bottom, BorderLayout.SOUTH);
        setting.pack();
    }

    private CManagerSettings ReadSettings() {
        return CManagerSettings.Parse(chatlvl.getText(), maxuser.getText(), exp.getText(),
                adena.getText(), item.getText(), weightlimit.getText(), lawful.getText(), karma.getText());
    }

    private void SetSaving(boolean saving, String result) {
        savingStartup = saving;
        for (JTextField field : new JTextField[]{chatlvl, maxuser, exp, adena, item, weightlimit, lawful, karma})
            field.setEnabled(!saving);
        set.setEnabled(!saving);
        saveStartup.setEnabled(!saving);
        clearStartup.setEnabled(!saving);
        settingStatus.setText(result);
    }

    private void SaveSettings(boolean clear) {
        if (savingStartup || managerDisposed || setting != settingsWindow) return;
        final CManagerSettings values;
        try {
            values = clear ? null : ReadSettings();
        } catch (IllegalArgumentException invalid) {
            settingStatus.setText(invalid.getMessage());
            return;
        }
        String message = clear ? "다음 시작부터 원래 설정 파일을 사용할까요?"
                : "다음 시작부터 8개 항목을 원래 설정 파일보다 우선 적용할까요?";
        if (JOptionPane.showConfirmDialog(settingsWindow, message, "다음 시작용 설정",
                JOptionPane.YES_NO_OPTION) != JOptionPane.YES_OPTION || managerDisposed) return;
        SetSaving(true, "저장 중…");
        try {
            WriteSettings(new java.lang.ref.WeakReference<>(this), values);
        } catch (RuntimeException failure) {
            SetSaving(false, "저장 작업을 시작할 수 없습니다.");
        }
    }

    // One write per confirmed request. Do not retain a disposed frame during a slow filesystem operation.
    private static void WriteSettings(java.lang.ref.WeakReference<chocco> owner, CManagerSettings values) {
        Thread.ofPlatform().daemon().name("RKern-SaveSettings").start(() -> {
            String outcome;
            try {
                CManagerSettings.SaveStartup(values);
                outcome = (values == null ? "저장 해제 완료" : "다음 시작용 저장 완료") + " · 현재 실행은 유지됩니다.";
            } catch (java.io.IOException | RuntimeException failure) {
                outcome = "저장 실패 · 파일과 쓰기 권한을 확인하세요. 현재 실행은 유지됩니다.";
            }
            String result = outcome;
            SwingUtilities.invokeLater(() -> {
                chocco frame = owner.get();
                if (frame != null && !frame.managerDisposed && setting == frame.settingsWindow)
                    frame.SetSaving(false, frame.startupStatus = result);
            });
        });
    }

    private void openServerSetting() {
        if (!serverstart) {
            JOptionPane.showMessageDialog(this, "서버가 실행되지 않았습니다.", "Lineage Server", JOptionPane.ERROR_MESSAGE);
            return;
        }

        if (managerDisposed || setting != settingsWindow) return;
        if (savingStartup || settingsWindow.isVisible()) {
            settingsWindow.setVisible(true);
            settingsWindow.toFront();
            return;
        }
        settingStatus.setText(startupStatus);
        chatlvl.setText(String.valueOf(Config.GLOBAL_CHAT_LEVEL));
        maxuser.setText(String.valueOf(Config.MAX_ONLINE_USERS));
        exp.setText(String.valueOf(Config.RATE_XP));
        adena.setText(String.valueOf(Config.RATE_DROP_ADENA));
        item.setText(String.valueOf(Config.RATE_DROP_ITEMS));
        weightlimit.setText(String.valueOf(Config.RATE_WEIGHT_LIMIT));
        lawful.setText(String.valueOf(Config.RATE_LAWFUL));
        karma.setText(String.valueOf(Config.RATE_KARMA));

        setting.setLocation(getX() + 120, getY() + 100);
        setting.setVisible(true);
        setting.toFront();
    }

    private void showGodsVoiceDialog() {
        if (!serverstart) {
            JOptionPane.showMessageDialog(this, "서버가 실행되지 않았습니다.", "Lineage Server", JOptionPane.ERROR_MESSAGE);
            return;
        }

        String message = JOptionPane.showInputDialog(this, "", "전체 공지", JOptionPane.PLAIN_MESSAGE);
        if (message == null) return;
        message = message.trim();
        if (message.isEmpty()) return;

        appendLog(txtTrade, "[******]  :  " + message);
        CWorld.getInstance().broadcastServerMessage("[******] " + message);
    }

    private void showSimpleReport(String title, String text) {
        JTextArea area = new JTextArea(text, 10, 42);
        area.setEditable(false);
        area.setFont(FIXED_FONT);
        area.setBackground(WIN_FACE);
        JOptionPane.showMessageDialog(this, new JScrollPane(area), title, JOptionPane.INFORMATION_MESSAGE);
    }

    // Fixed-font, low-overhead log area close to the original Win32 server log.
    private JTextArea createLogArea() {
        JTextArea area = new ManagerLogBuffer.CLogArea();
        area.setEditable(false);
        area.setColumns(20);
        area.setRows(5);
        area.setFont(FIXED_FONT);
        area.setBackground(LOG_BG);
        area.setForeground(LOG_FG);
        area.setCaretColor(Color.WHITE);
        area.setMargin(new Insets(3, 4, 3, 4));
        ManagerLogBuffer.install(area);
        return area;
    }

    public static void appendLog(JTextArea textArea, String msg) {
        ManagerLogBuffer.append(textArea, msg);
    }

	private void onCloseRequest() {
		int a = JOptionPane.showConfirmDialog(this, "매니저를 종료할까요?", " ", JOptionPane.YES_NO_OPTION);
		if (a != JOptionPane.YES_OPTION) return;

		saveWindowBounds();

		if (serverstart) {
			try {
				GameServer.getInstance().shutdownWithCountdown(0);
			} catch (Throwable t) {
				t.printStackTrace();
				dispose();
				System.exit(0);
			}
		} else {
			dispose();
			System.exit(0);
		}
	}

	private void stMouseClicked() {
		if (!serverstart) {
			first.setText("상태 : 로딩중");
			first.setForeground(new Color(128, 0, 0));
			serverStartAt = System.currentTimeMillis();
			serverstart = true;
			new Thread(() -> {
				try {
					new Server();
				} catch (IllegalStateException failure) {
					java.util.logging.Logger.getLogger(chocco.class.getName())
							.log(java.util.logging.Level.SEVERE, "서버 준비 실패", failure);
					SwingUtilities.invokeLater(() -> {
						serverstart = false;
						serverStartAt = 0L;
						if (!managerDisposed && setting == settingsWindow) first.setText("서버 준비 실패 · DB 확인 후 재시도");
					});
					return;
				}
				new ServerStart();
			}, "Lineage Server-Boot").start();
		} else {
			JOptionPane.showMessageDialog(this, "이미 서버가 실행중입니다.", "Lineage Server", JOptionPane.ERROR_MESSAGE);
		}
	}

	private void exMouseClicked(java.awt.event.MouseEvent evt) {
		if (serverstart) {
			int a = JOptionPane.showConfirmDialog(this, "확인: 서버종료", " ", JOptionPane.YES_NO_OPTION, JOptionPane.INFORMATION_MESSAGE);
			if (a == JOptionPane.YES_OPTION) {
				String[] _opts = {"10초 후 종료", "30초 후 종료", "5분 후 종료", "취소"};
				int _sel = JOptionPane.showOptionDialog(this, "서버 종료 대기시간을 선택하세요.", "서버 종료", JOptionPane.DEFAULT_OPTION, JOptionPane.QUESTION_MESSAGE, null, _opts, _opts[0]);
				int _sec = (_sel == 0) ? 10 : (_sel == 1) ? 30 : (_sel == 2) ? 300 : -1;
				if (_sec > 0) { GameServer.getInstance().shutdownWithCountdown(_sec); }
			}
		} else {
			if (monitorScheduler != null) monitorScheduler.shutdownNow();
			System.exit(0);
		}
	}

	private void openManagerCommands(int x, int y) {
		if (serverstart) {
			if (!_isManagerCommands) {
				_isManagerCommands = true;
				new ManagerCommands(x, y);
			} else {
				MessageBox.show(this, "이미 창이 활성화 되어 있습니다.", false);
			}
		} else {
			MessageBox.show(this, "서버가 실행중이지 않습니다.", false);
		}
	}

	private static final int[] ALL_BUFF_SKILLS = {
			26, 42, 48, 57, 68, 79, 158, 163, 168
	};

	private void bufMouseClicked(java.awt.event.MouseEvent evt) {
		if (serverstart) {
			Object smallList[] = { "올버프", "버그경주", "무한대전", "전체채금", "채금해제" };
			String value = (String) JOptionPane.showInputDialog(this, "이벤트를 시작하시겠습니까?", " Server Message", JOptionPane.QUESTION_MESSAGE, null, smallList, smallList[0]);
			if (value != null) {
				if (value.equals("올버프")) {
					for (User pc : CWorld.getInstance().getAllPlayers()) {
						if (pc == null) {
							continue;
						}

						for (int skillId : ALL_BUFF_SKILLS) {
							CSkillUse.cast(
									pc,
									skillId,
									pc.getId(),
									pc.getX(),
									pc.getY(),
									null,
									0,
									CSkillUse.TYPE_GMBUFF);
						}
					}
				} else if (value.equals("전체채금")) {
					CWorld.getInstance().set_worldChatElabled(false);
					appendLog(txtGlobalChat, "전체채금 실행");
				} else if (value.equals("채금해제")) {
					CWorld.getInstance().set_worldChatElabled(true);
					appendLog(txtGlobalChat, "채금해제 실행");
				} else {
					JOptionPane.showMessageDialog(this, "준비중인 서비스 입니다..", " Server Message", JOptionPane.INFORMATION_MESSAGE);
				}
			}
		} else {
			JOptionPane.showMessageDialog(this, "서버가 실행되지 않았습니다.", " Server Message", JOptionPane.ERROR_MESSAGE);
		}
	}


	private void logclMouseClicked(java.awt.event.MouseEvent evt) {
		if (serverstart) {
			txtGlobalChat.setText(""); txtClanChat.setText(""); txtPartyChat.setText("");
			txtWhisper.setText(""); txtShop.setText(""); txtTrade.setText("");
			txtWarehouse.setText(""); txtEnchant.setText(""); txtPickup.setText(""); txtHistory.setText("");
		} else JOptionPane.showMessageDialog(this, "서버가 실행되지 않았습니다.", "Server Message", JOptionPane.ERROR_MESSAGE);
	}

    private void setMouseClicked(java.awt.event.MouseEvent evt) {
        if (savingStartup || managerDisposed || setting != settingsWindow || !serverstart) return;
        try {
            CManagerSettings values = ReadSettings();
            values.ApplyLive();
            appendLog(txtGlobalChat, "[서버 설정] 현재 실행에 적용 · 채팅 레벨 " + values.chat()
                    + " · 경험치 " + values.xp() + " · 아데나 " + values.adena() + " · 아이템 " + values.items()
                    + " · 무게 " + values.weight() + " · 라우풀 " + values.lawful() + " · 카르마 " + values.karma());
            settingsWindow.setVisible(false);
        } catch (IllegalArgumentException invalid) {
            settingStatus.setText(invalid.getMessage());
        }
    }

	private void chatKeyPressed(java.awt.event.KeyEvent evt) {
		if (evt.getKeyCode() == java.awt.event.KeyEvent.VK_ENTER) {
			if (serverstart) {
				String message = chat.getText().trim();
				if (!message.isEmpty()) {
					if (name.getText().trim().isEmpty()) {
						appendLog(txtTrade, "[******]  :  " + message);
						CWorld.getInstance().broadcastServerMessage("[******] " + message);
					} else {
						User pc = CWorld.getInstance().getPlayer(name.getText().trim());
						if (pc != null) {
							appendLog(txtWhisper, "[******] -> [" + name.getText() + "]  :  " + message);
							SC_SystemMessage.send(pc, "[******] -> " + message);
						} else {
							JOptionPane.showMessageDialog(this, "월드내에 " + name.getText() + " (은)는 존재하지않습니다.", "Server Message", JOptionPane.ERROR_MESSAGE);
						}
					}
					chat.setText("");
				}
			} else {
				JOptionPane.showMessageDialog(this, "서버가 실행되지 않았습니다.", "Server Message", JOptionPane.ERROR_MESSAGE);
				chat.setText("");
			}
		}
	}

	private void userlistActionPerformed(java.awt.event.ActionEvent evt) {
		if (!evt.getActionCommand().isEmpty()) name.setText(evt.getActionCommand());
	}

	private void userlistMouseClicked(java.awt.event.MouseEvent evt) {
		if (evt.getButton() == java.awt.event.MouseEvent.BUTTON3) popmenu1.show(userlist, evt.getX(), evt.getY());
	}

	private void iplistMouseClicked(java.awt.event.MouseEvent evt) {
		if (evt.getButton() == java.awt.event.MouseEvent.BUTTON3) popmenu2.show(iplist, evt.getX(), evt.getY());
	}

	private void menu1ActionPerformed(java.awt.event.ActionEvent evt) {
		if (serverstart && userlist.getSelectedItem() != null) {
			User players = CWorld.getInstance().getPlayer(userlist.getSelectedItem());
			if (players != null) {
				GameServer.disconnectChar(userlist.getSelectedItem());
				JOptionPane.showMessageDialog(this, players.getName() + "를 강제추방 하였습니다.", "Server Message", JOptionPane.INFORMATION_MESSAGE);
				userlist.remove(userlist.getSelectedItem());
			} else {
				JOptionPane.showMessageDialog(this, "월드내에 " + userlist.getSelectedItem() + " (은)는 존재하지않습니다.", "Server Message", JOptionPane.ERROR_MESSAGE);
			}
		}
	}

	private void menu2ActionPerformed(java.awt.event.ActionEvent evt) {
		if (serverstart && userlist.getSelectedItem() != null) {
			User pc = CWorld.getInstance().getPlayer(userlist.getSelectedItem());
			if (pc != null && pc.getNetConnection() != null) {
				IpTable.getInstance().banIp(pc.getNetConnection().getIp());
				GameServer.disconnectChar(pc);
				userlist.remove(userlist.getSelectedItem());
				JOptionPane.showMessageDialog(this, pc.getName() + "를 강제추방, 밴 하였습니다.", "Server Message", JOptionPane.INFORMATION_MESSAGE);
			}
		}
	}

	private void menu3ActionPerformed(java.awt.event.ActionEvent evt) {
		if (serverstart && !inf && userlist.getSelectedItem() != null) {
			User pc = CWorld.getInstance().getPlayer(userlist.getSelectedItem());
			if (pc != null) new infomation(pc);
		}
	}

	private void menu4ActionPerformed(java.awt.event.ActionEvent evt) {
		if (serverstart && iplist.getSelectedItem() != null) {
			String selectedIp = iplist.getSelectedItem();
			iplist.remove(selectedIp);
			JOptionPane.showMessageDialog(this, "차단리스트(List) 삭제:" + selectedIp, "Server Message", JOptionPane.INFORMATION_MESSAGE);
		}
	}

	private void menu5ActionPerformed(java.awt.event.ActionEvent evt) {
		if (serverstart && iplist.getSelectedItem() != null) {
			String selectedIp = iplist.getSelectedItem();
			IpTable.getInstance().liftBanIp(selectedIp);
			JOptionPane.showMessageDialog(this, "차단리스트(dB, List) 삭제:" + selectedIp, "Server Message", JOptionPane.INFORMATION_MESSAGE);
		}
	}

	private void menu7ActionPerformed(java.awt.event.ActionEvent evt) {
		if (serverstart && userlist.getSelectedItem() != null) {
			User pc = CWorld.getInstance().getPlayer(userlist.getSelectedItem());
			if (pc != null) name.setText(pc.getName());
		}
	}

	private void menu6ActionPerformed(java.awt.event.ActionEvent evt) {
		if (serverstart && !inf && userlist.getSelectedItem() != null) {
			User pc = CWorld.getInstance().getPlayer(userlist.getSelectedItem());
			if (pc != null) new Give(pc);
		}
	}

	// 모니터링 전용 단일 스케줄러
	private void startMonitoring() {
		monitorScheduler = Executors.newSingleThreadScheduledExecutor(r -> {
			Thread t = new Thread(r, "Lineage Server-Status");
			t.setDaemon(true);
			return t;
		});

		OperatingSystemMXBean osBean =
				(OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

		 CAccountContainer lc = CAccountContainer.getInstance();

		monitorScheduler.scheduleWithFixedDelay(() -> {
			if (managerDisposed || statusUpdatePending.get()) return;
			try {
				final long mem = SystemUtil.getUsedMemoryMB();
				final int thread = ManagementFactory.getThreadMXBean().getThreadCount();
                final String common = DisplayCommon();
				double cpuLoad = osBean.getSystemCpuLoad();
				int cpuVal = (int) (cpuLoad * 100D);
				if (cpuVal < 0) cpuVal = 0;
				if (cpuVal > 100) cpuVal = 100;

				final int finalCpu = cpuVal;
				final int players = lc.getOnlinePlayerCount();
				final long now = System.currentTimeMillis();
				final long uptime = serverstart && serverStartAt > 0L ? now - serverStartAt : 0L;
				final String elapsed = formatElapsed(uptime);
				final String serverClock = SERVER_CLOCK.format(LocalTime.now());

				cpu = finalCpu;
				count = players;

				publishStatus(() -> {
					label2.setText(" "+ String.valueOf(players));
					label4.setText("JVM 힙 사용   : " + mem + " MB");
					lblThread.setText("스레드        : " + thread);
					lblCPU.setText("시스템 CPU    : " + finalCpu + "%");
					stime.setText(serverClock);
                    DisplayConnections(serverClock);

					statusArea.setText(
                            "힙 확보 " + Runtime.getRuntime().totalMemory() / 1048576 + " MiB\n"
                            + "플레이 " + players + " / " + Config.MAX_ONLINE_USERS + "명\n"
                            + "가동 " + elapsed + "\n서버 시간 " + serverClock + "\n\n" + common);

                    if (serverstart) {
						first.setText("상태 : 실행중");
						first.setForeground(new Color(0, 96, 0));
					}
				});
			} catch (Throwable ignored) {
			}
		}, 1000, 1000, TimeUnit.MILLISECONDS);
	}


	private static String formatElapsed(long ms) {
		long total = Math.max(0L, ms / 1000L);
		long days = total / 86400L;
		total %= 86400L;
		long hours = total / 3600L;
		total %= 3600L;
		long minutes = total / 60L;
		long seconds = total % 60L;
		return String.format("%d일 %02d시간 %02d분 %02d초", days, hours, minutes, seconds);
	}

	public static void main(String args[]) {
		SwingUtilities.invokeLater(() -> {
			try {
				UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
			} catch (Exception ignored) {
			}
            Config.load();
            String startup = CManagerSettings.LoadStartup();
            new chocco().setVisible(true);
            appendLog(txtHistory, "[서버 설정] " + startup);
		});
	}
}
