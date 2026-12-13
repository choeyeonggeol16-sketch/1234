package l1j.server.swing;

import java.awt.EventQueue;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import javax.swing.*;
import l1j.server.diagnostics.*;

public final class ManagerProfileCheck {
    static chocco main;
    static CL2StatusWnd dialog;
    static WeakReference<CL2StatusWnd> old;
    static WeakReference<chocco> parent;
    static final AtomicInteger forwarded = new AtomicInteger();
    static int countBefore;
    static void require(boolean b, String message) {
        if (!b) throw new AssertionError(message);
    }
    static Object value(Object obj, String key) {
        try {
            Field f=obj.getClass().getDeclaredField(key);
            f.setAccessible(true);
            return f.get(obj);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    static boolean ready() { return !(Boolean)value(dialog,"busy"); }
    static String report() { return ((JTextArea)value(dialog,"text")).getText(); }
    static void waitFor(BooleanSupplier condition, int timeoutSeconds, String why) throws Exception {
        long end = System.nanoTime() + timeoutSeconds * 1_000_000_000L;
        var done = new AtomicBoolean();
        while (System.nanoTime()<end) {
            EventQueue.invokeAndWait(()->done.set(condition.getAsBoolean()));
            if (done.get()) return;
            Thread.sleep(65);
        }
        throw new AssertionError(why);
    }
    static void click(String key) throws Exception {
        EventQueue.invokeAndWait(()->((JButton)value(dialog,key)).doClick(0));
        waitFor(ManagerProfileCheck::ready,20,key);
    }
    static void open() {
        JMenuBar bar=main.getJMenuBar();
        for(int i=0;i<bar.getMenuCount();i++) if("성능 분석".equals(bar.getMenu(i).getText())) {
            bar.getMenu(i).getItem(0).doClick(0);
            dialog=(CL2StatusWnd)value(main,"statusWindow");
            return;
        }
        throw new AssertionError("menu");
    }
    static void test() throws Exception {
        Thread.setDefaultUncaughtExceptionHandler((t,err)->forwarded.incrementAndGet());
        CCrashReport.Init();
        CCrashReport.Init();
        Thread crashing = new Thread(()->{throw new IllegalStateException("DO_NOT_PERSIST_MESSAGE");});
        crashing.start();
        crashing.join();
        require(forwarded.get()==1,"uncaught handler forwarding");
        waitFor(()->CCrashReport.GetLastReport().contains("저장 완료"),30,"incident file");
        CCrashReport.OnException(Thread.currentThread(),new IllegalArgumentException("DO_NOT_PERSIST"));
        try (var files=Files.list(Path.of("log/diagnostics"))) {
            var paths=files.toList();
            require(paths.size()==1,"incident throttling");
            String record=Files.readString(paths.get(0));
            require(record.contains("IllegalStateException") && !record.contains("DO_NOT_PERSIST")
                    && record.contains("JVM 스레드"),"bounded redacted report");
        }
        System.out.println("PASS asynchronous exception handler, bounded file and throttle, no exception message, previous handler preserved");
        EventQueue.invokeAndWait(()->{
            main=new chocco(false);
            main.setVisible(true);
            open();
        });
        waitFor(()->ready()&&CProfile.IsActive(),30,"start");
        long epoch=CProfile.GetEpoch();
        long time=System.nanoTime();
        require(!CProfile.StartProfile(),"overlap");
        for(int i=0;i<10000;i++){
            long stamp=CProfile.Begin(CProfile.AI);
            if(stamp!=0)CProfile.End(CProfile.AI,31990,stamp,52);
        }
        for(int page=0;page<6;page++) {
            int view=page;
            EventQueue.invokeAndWait(()->{dialog.Open(view,false);dialog.setSize(710+view*18,430+view*16);});
            waitFor(()->ready()&&!report().isBlank()&&!((JLabel)value(dialog,"message")).getText().contains("실패"),20,"tab "+view);
        }
        click("save");
        String saved=Files.readString(Path.of("log/diagnostics/manual.txt"));
        require(saved.contains("31990")&&saved.contains("10000건")&&!saved.contains("DO_NOT_PERSIST"),"saved diagnostic content");
        require(epoch==CProfile.GetEpoch(),"changed session");
        System.out.println("PASS live Swing six views, bounded manual save including 10000 AI calls, single session");
        Thread.sleep(Math.max(0,57500-(System.nanoTime()-time)/1_000_000));
        require(CProfile.IsActive(),"premature expiry");
        waitFor(()->!CProfile.IsActive()&&ready()&&report().contains("수집 종료"),12,"real expiry");
        long elapsed=(System.nanoTime()-time)/1_000_000;
        require(CProfile.Begin(CProfile.AI)==0&&CProfile.GetEpoch()==0,"post-deadline probe");
        EventQueue.invokeAndWait(()->dialog.Open(0,false));
        waitFor(()->ready()&&report().contains("측정 종료 후")&&report().contains("31990"),15,"final snapshot");
        System.out.println("PASS 60 second timer expiry and final before/after report");
        System.out.println("OBSERVATION uiElapsedMs="+elapsed);
        click("reset");
        require(!CProfile.ReportProfile().contains("31990"),"clear");
        click("start");
        require(CProfile.IsActive(),"second start");
        click("stop");
        require(!CProfile.IsActive(),"stop button");
        click("start");
        EventQueue.invokeAndWait(()->{
            old=new WeakReference<>(dialog);
            dialog.dispose();
            dialog=null;
        });
        waitFor(()->!CProfile.IsActive(),10,"dialog cancel");
        EventQueue.invokeAndWait(()->{open();});
        waitFor(()->ready()&&CProfile.IsActive(),15,"reopen");
        EventQueue.invokeAndWait(()->{
            for(int i=0;i<120;i++)dialog.Open(i%6,false);
            parent=new WeakReference<>(main);
            main.dispose();
            main=null; dialog=null;
        });
        waitFor(()->!CProfile.IsActive(),10,"parent cancel");
        // A bare Xvfb display can hold the last focused peer forever. Transfer
        // focus to an unrelated frame, like closing the window on a desktop.
        JFrame desktop = new JFrame();
        try {
            EventQueue.invokeAndWait(()->{
                desktop.setSize(200,100); desktop.setVisible(true); desktop.toFront(); desktop.requestFocus();
            });
            waitFor(desktop::isFocused,10,"transfer native focus");
            for(int i=0;i<24 && (!parent.refersTo(null)||!old.refersTo(null));i++){
                EventQueue.invokeAndWait(()->{});
                System.gc();
                Thread.sleep(120);
            }
            require(parent.refersTo(null)&&old.refersTo(null),"disposed diagnostic retained");
        } finally {
            EventQueue.invokeAndWait(desktop::dispose);
        }
        require(forwarded.get()==1,"unexpected worker exception");
        System.out.println("PASS reset, manual stop, cancellation on child and parent close, 120 tab changes, no retained window");
    }
    public static void main(String[] args) {
        try {test();}catch(Throwable t){t.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
