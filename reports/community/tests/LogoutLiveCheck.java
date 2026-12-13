import java.awt.*;
import java.awt.event.InvocationEvent;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.logging.*;
import javax.swing.*;
import l1j.server.server.model.Instance.User;
import l1j.server.swing.chocco;

/** Delay only the logout notification. Stop before saving or notifying the game. */
public final class LogoutLiveCheck {
    static final boolean updated = Boolean.getBoolean("rkern.community");
    static final Error STOP = new Error("stop after queuing the UI change");
    static class Player extends User {
        @Override public void remove_companion() {}
        @Override public boolean isFishing() { throw STOP; }
    }
    static class Queue extends EventQueue {
        final Thread caller = Thread.currentThread();
        final ArrayList<InvocationEvent> held = new ArrayList<>();
        volatile boolean trap;
        @Override public void postEvent(AWTEvent e) {
            if (trap && Thread.currentThread()==caller && e instanceof InvocationEvent call) {
                held.add(call);
                return;
            }
            super.postEvent(e);
        }
    }
    static void test() throws Exception {
        Logger.getLogger("java.util.prefs").setLevel(Level.OFF);
        Queue queue = new Queue();
        Toolkit.getDefaultToolkit().getSystemEventQueue().push(queue);
        Player pc = new Player();
        SwingUtilities.invokeAndWait(() -> {
            chocco.count = 3;
            chocco.label2 = new JLabel(" 3");
            chocco.userlist = new java.awt.List();
            for (String n : new String[]{"one","two","other"}) chocco.userlist.add(n);
        });
        var field = InvocationEvent.class.getDeclaredField("runnable");
        field.setAccessible(true);
        int players = 0, names = 0;
        for (String name : new String[]{"one","two"}) {
            pc.setName(name);
            queue.trap = true;
            try { pc.quitGame(); throw new AssertionError("missed stop"); }
            catch (Error e) { if (e != STOP) throw e; }
            finally { queue.trap = false; }
            if (queue.held.size()!=1) throw new AssertionError(queue.held.size());
            var event = queue.held.removeFirst();
            var task = field.get(event);
            for (var f : task.getClass().getDeclaredFields()) {
                if (Modifier.isStatic(f.getModifiers())) continue;
                f.setAccessible(true);
                Object value = f.get(task);
                if (value == pc) players++;
                else if (name.equals(value)) names++;
                else throw new AssertionError(f);
            }
            if ("two".equals(name)) pc.setName("other");
            SwingUtilities.invokeAndWait(() -> {
                event.dispatch();
                boolean ordinary = "one".equals(name);
                int expected = ordinary ? 2 : 1;
                String[] remaining = ordinary ? new String[]{"two","other"}
                        : new String[]{updated ? "other" : "two"};
                if (chocco.count != expected || !(" "+expected).equals(chocco.label2.getText())
                    || !Arrays.equals(remaining,chocco.userlist.getItems())) throw new AssertionError();
            });
        }
        if (players != (updated?0:2) || names != (updated?2:0)) throw new AssertionError();
        System.out.printf("OBSERVATION twoQueuedEvents capturedUsers=%d capturedNames=%d%n",players,names);
        System.out.println("PASS Swing logout captures, ordinary removal, delayed rename and displayed count");
    }
    public static void main(String[] args) {
        try { test(); } catch (Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
