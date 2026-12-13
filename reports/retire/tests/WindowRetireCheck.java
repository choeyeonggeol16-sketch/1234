package l1j.server.swing;

import java.awt.EventQueue;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.swing.*;

/** Repaint the same buttons and scrollbars on six separate windows. No server or DB. */
public final class WindowRetireCheck {
    private static final ArrayList<WeakReference<chocco>> parents = new ArrayList<>();
    private static final ArrayList<WeakReference<CL2StatusWnd>> children = new ArrayList<>();
    private static chocco manager;
    private static CL2StatusWnd report;
    private static JFrame desktop;
    private static boolean busy() {
        try {
            var f = CL2StatusWnd.class.getDeclaredField("busy");
            f.setAccessible(true);
            return f.getBoolean(report);
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }
    private static void await(BooleanSupplier condition) throws Exception {
        long deadline=System.nanoTime()+15_000_000_000L;
        AtomicBoolean ready = new AtomicBoolean();
        do {
            EventQueue.invokeAndWait(()->ready.set(condition.getAsBoolean()));
            if (ready.get()) return;
            Thread.sleep(40);
        } while(System.nanoTime()<deadline);
        throw new AssertionError("window did not settle");
    }
    private static void run(boolean after) throws Exception {
        for (int i=0;i<6;i++) {
            EventQueue.invokeAndWait(()->{
                manager = new chocco(false);
                manager.setVisible(true);
                report = new CL2StatusWnd(manager);
                report.Open(CL2StatusWnd.MEMORY,false);
            });
            await(()->!busy() && report.isShowing());
            EventQueue.invokeAndWait(()->{
                report.setSize(715,410);
                report.validate();
                report.getRootPane().paintImmediately(0,0,715,410);
                parents.add(new WeakReference<>(manager));
                children.add(new WeakReference<>(report));
                report.dispose();
                manager.dispose();
                report=null;
                manager=null;
            });
        }
        // Xvfb without a window manager may leave AWT focused on the last disposed peer.
        EventQueue.invokeAndWait(()->{
            desktop=new JFrame();
            desktop.setSize(180,90);
            desktop.setVisible(true);
            desktop.toFront();
            desktop.requestFocus();
        });
        await(desktop::isFocused);
        long p=0,c=0;
        for(int i=0;i<20;i++) {
            EventQueue.invokeAndWait(()->{});
            System.gc();
            Thread.sleep(100);
            p=parents.stream().filter(r->!r.refersTo(null)).count();
            c=children.stream().filter(r->!r.refersTo(null)).count();
            if (p==0 && c==0) break;
        }
        EventQueue.invokeAndWait(desktop::dispose);
        System.out.println("OBSERVATION disposedPairs=6 parentReferences="+p+" dialogReferences="+c);
        if(after && (p!=0 || c!=0)) throw new AssertionError("retained windows");
        System.out.println("PASS painted and closed 6 real window pairs, focus transferred before GC");
    }

    public static void main(String[] args) {
        try {
            if(args.length!=1 || !("before".equals(args[0])||"after".equals(args[0]))) throw new AssertionError();
            run(args[0].equals("after"));
        } catch(Throwable t) {t.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
