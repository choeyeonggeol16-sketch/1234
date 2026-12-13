package l1j.server.swing;

import java.awt.*;
import java.lang.reflect.Field;
import java.nio.file.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.*;
import l1j.server.Config;
import l1j.server.server.logd.CLogD;
import l1j.server.server.model.gametime.CGameTime;

/** Launch only an offline Swing fixture. Never run the game server or connect any users. */
public final class ManagerMenuCheck {
    private static chocco frame;
    private static final Path next = Path.of(CManagerSettings.FILE);

    static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }
    static Object read(String field) {
        try {
            var f = chocco.class.getDeclaredField(field);
            f.setAccessible(true);
            return f.get(frame);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    static void waitFor(BooleanSupplier condition, String what) throws Exception {
        long end = System.nanoTime() + 12_000_000_000L;
        var pass = new AtomicBoolean(false);
        while (System.nanoTime() < end) {
            EventQueue.invokeAndWait(() -> pass.set(condition.getAsBoolean()));
            if (pass.get()) return;
            Thread.sleep(20);
        }
        throw new AssertionError(what);
    }
    static JMenuItem item(String title, String action) {
        var bar = frame.getJMenuBar();
        for (int i=0; i<bar.getMenuCount(); ++i) {
            var m = bar.getMenu(i);
            if (title.equals(m.getText())) {
                for (int j=0; j<m.getItemCount(); ++j) {
                    var key = m.getItem(j);
                    if (key != null && action.equals(key.getText())) return key;
                }
            }
        }
        throw new AssertionError(title+" "+action);
    }
    static String content(Container c) {
        if (c instanceof JTextArea text) return text.getText();
        StringBuilder result = new StringBuilder();
        for (var part : c.getComponents()) if (part instanceof Container child) result.append(content(child));
        return result.toString();
    }
    static JDialog dialog(String title) {
        for (Window w:Window.getWindows()) if (w instanceof JDialog d && d.isShowing()
                && d.getTitle().equals(title)) return d;
        return null;
    }
    static void report(String group, String label, String title, String... needles) throws Exception {
        EventQueue.invokeLater(() -> item(group, label).doClick(0));
        waitFor(() -> dialog(title) != null, title);
        EventQueue.invokeAndWait(() -> {
            JDialog d=dialog(title);
            String text=content(d);
            d.dispose();
            for(String n:needles) check(text.contains(n),text);
        });
    }
    static void confirm(String button, int choice) throws Exception {
        EventQueue.invokeLater(()->((JButton)read(button)).doClick(0));
        String title="다음 시작용 설정";
        waitFor(()->dialog(title)!=null,title);
        EventQueue.invokeAndWait(()->{
            var pane=(JOptionPane)dialog(title).getContentPane().getComponent(0);
            pane.setValue(choice);
        });
        waitFor(()->dialog(title)==null && !(boolean)read("savingStartup"),"save completed");
    }
    static void input(String field,String value) { ((JTextField)read(field)).setText(value); }
    static void pulse() {
        try {
            var tick=chocco.class.getDeclaredMethod("DisplayConnections",String.class);
            tick.setAccessible(true);
            tick.invoke(frame,"12:34");
        } catch(ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    static void test() throws Exception {
        Files.createDirectory(Path.of("config"));
        check(CLogD.ReportStatus().contains("미시작") && CGameTime.getInstance()==null,"cold");
        EventQueue.invokeAndWait(()->{
            frame=new chocco(false);
            frame.setVisible(true);
            for(String label:new String[]{"유저 공격 차단","HTML 캐시","유저 길찾기","월드 충돌","파티 매칭"})
                check(!item("설정",label).isEnabled(),label);
            check(!item("리로드","패스노드").isEnabled()&&!item("리로드","이동체").isEnabled(),"reloads");
            check(!item("청원","연결").isEnabled(),"petition");
        });
        report("설정","시간 조회","서버 시간","한국 시각","게임 시각","가동 시간");
        report("로그","LogD 상태","LogD 상태","미시작","화면 로그");
        report("보고서","경로 · NPC 대화 데이터","경로 · NPC 대화 데이터","적재된 맵 없음","미초기화");
        check(CLogD.ReportStatus().contains("미시작") && CGameTime.getInstance()==null,"inspection started a service");
        check(!Files.exists(Path.of("logDB")) && !Files.exists(Path.of("data")),"inspection wrote files");
        System.out.println("PASS time, cold LogD, paths, NPC dialogues and disabled commands, no service started");
        EventQueue.invokeAndWait(()->{
            var box=item("설정","신규 접속 출력");
            check(!box.isSelected(),"initial state");
            for(int i=0;i<100_000;i++)chocco.OnNewConnection();
            pulse();
            check((long)read("pendingConnections")==0&&chocco.txtHistory.getText().isEmpty(),"disabled");
            box.doClick(0);
            for(int i=0;i<100_000;i++)chocco.OnNewConnection();
            check(ManagerLogBuffer.diagnostics()[0]==1,"per-user messages");
            pulse(); pulse();
            check(ManagerLogBuffer.diagnostics()[0]==2,"expected toggle and one summary");
            box.doClick(0);
        });
        waitFor(()->chocco.txtHistory.getText().contains("100000건"),"summary");
        System.out.println("PASS 100000 UI callbacks disabled, 100000 enabled coalesced into one summary");
        EventQueue.invokeAndWait(()->{
            // Enable the menu only. No server starts in this JVM.
            chocco.serverstart=true;
            Config.GLOBAL_CHAT_LEVEL=30;
            Config.MAX_ONLINE_USERS=300;
            Config.RATE_XP=Config.RATE_LAWFUL=Config.RATE_KARMA=Config.RATE_WEIGHT_LIMIT=1;
            Config.RATE_DROP_ADENA=Config.RATE_DROP_ITEMS=1;
            item("설정","서버 설정").doClick(0);
            input("chatlvl","23"); input("karma","NaN");
            ((JButton)read("set")).doClick(0);
            check(Config.GLOBAL_CHAT_LEVEL==30,"partial change");
            input("karma","2");input("maxuser","500");
            ((JButton)read("set")).doClick(0);
            check(Config.GLOBAL_CHAT_LEVEL==30 && Config.MAX_ONLINE_USERS==300,"listener limit");
        });
        confirm("saveStartup",JOptionPane.NO_OPTION);
        check(!Files.exists(next),"declined save");
        confirm("saveStartup",JOptionPane.YES_OPTION);
        check(CManagerSettings.ReadStartup().capacity()==500 && Config.MAX_ONLINE_USERS==300
                && Config.GLOBAL_CHAT_LEVEL==30,"startup vs live");
        confirm("clearStartup",JOptionPane.YES_OPTION);
        check(!Files.exists(next),"reset");
        Files.writeString(next,"UNRELATED");
        confirm("saveStartup",JOptionPane.YES_OPTION);
        check(Files.readString(next).equals("UNRELATED"),"foreign file replaced");
        EventQueue.invokeAndWait(()->{
            check(((JLabel)read("settingStatus")).getText().contains("실패"),"failure feedback");
            input("maxuser","300");
            ((JButton)read("set")).doClick(0);
            check(Config.GLOBAL_CHAT_LEVEL==23 && Config.RATE_KARMA==2,"valid live");
            frame.dispose();
            chocco.serverstart=false;
            check(!(boolean)read("showConnections") && (long)read("pendingConnections")==0,"stale option");
        });
        System.out.println("PASS live validation, startup-only capacity, save confirmation, reset, I/O failure, close");
        CLogD writer=CLogD.getInstance();
        String status=CLogD.ReportStatus();
        check(status.contains("실행 중") && status.contains("감사 로그") && status.contains("일반 로그"),status);
        writer.shutdown();
        check(CLogD.ReportStatus().contains("종료"),"LogD shutdown");
        System.out.println("PASS explicit isolated LogD start and shutdown states");
    }
    public static void main(String[] args) {
        try { test(); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
