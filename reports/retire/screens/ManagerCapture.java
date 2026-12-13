package l1j.server.swing;

import java.awt.EventQueue;
import java.awt.Rectangle;
import java.awt.Robot;
import java.awt.Toolkit;
import java.awt.Window;
import java.nio.file.Path;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import javax.imageio.ImageIO;
import javax.swing.*;
import l1j.server.diagnostics.CProfile;

/** Isolated Xvfb capture of real RKern Swing controls with the game and DB offline. */
public final class ManagerCapture {
    private static chocco manager;
    private static CL2StatusWnd diagnostics;
    private static JMenu menu, options;
    private static JMenuItem settings;
    private static Robot robot;

    private static Object read(Object o, String field) {
        try {
            var f = o.getClass().getDeclaredField(field);
            f.setAccessible(true);
            return f.get(o);
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }

    private static void await(BooleanSupplier condition) throws Exception {
        long until = System.nanoTime() + 30_000_000_000L;
        AtomicBoolean success = new AtomicBoolean();
        while (System.nanoTime() < until) {
            EventQueue.invokeAndWait(() -> success.set(condition.getAsBoolean()));
            if (success.get()) return;
            Thread.sleep(80);
        }
        throw new AssertionError("UI did not reach the requested state");
    }

    private static void capture(Window w, String name) throws Exception {
        robot.waitForIdle();
        robot.delay(450);
        Rectangle r = new Rectangle();
        EventQueue.invokeAndWait(() -> {
            r.setBounds(w.getBounds());
            Toolkit.getDefaultToolkit().sync();
        });
        if (!ImageIO.write(robot.createScreenCapture(r), "png", Path.of(name).toFile())) {
            throw new AssertionError("PNG");
        }
        System.out.printf("Captured %s %dx%d%n", name, r.width, r.height);
    }

    private static void captureSettings() throws Exception {
        EventQueue.invokeAndWait(() -> options.doClick(0));
        await(() -> options.isPopupMenuVisible());
        capture(manager, "options.png");
        EventQueue.invokeAndWait(() -> {
            MenuSelectionManager.defaultManager().clearSelectedPath();
            // Only bypass the menu's running-state guard in this isolated JVM.
            // Do not start the game, load deployment config, edit fields or save.
            if (chocco.serverstart) throw new AssertionError("server already started");
            chocco.serverstart = true;
            try { settings.doClick(0); }
            finally { chocco.serverstart = false; }
        });
        await(() -> chocco.setting.isShowing());
        robot.waitForIdle();
        robot.delay(350);
        EventQueue.invokeAndWait(() -> {
            JFrame form = chocco.setting;
            if (!manager.getBounds().contains(form.getBounds())) throw new AssertionError("settings bounds " + form.getBounds() + " / " + manager.getBounds());
            for (String key : new String[]{"clearStartup", "saveStartup", "set"}) {
                JButton button = (JButton)read(manager, key);
                if (!button.isShowing() || !button.getVisibleRect().contains(0, 0, button.getWidth(), button.getHeight())
                        || button.getWidth() < button.getPreferredSize().width) throw new AssertionError(key + " clipped");
            }
            System.out.println("Settings visible. No clicks on save, clear or apply.");
        });
        capture(manager, "settings.png");
        EventQueue.invokeAndWait(() -> {
            chocco.setting.setVisible(false);
            manager.toFront();
        });
    }

    private static void run() throws Exception {
        robot = new Robot();
        robot.mouseMove(4, 4);
        EventQueue.invokeAndWait(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
                manager = new chocco(false);
                manager.setVisible(true);
                var start = chocco.class.getDeclaredMethod("startMonitoring");
                start.setAccessible(true);
                start.invoke(manager);
                JMenuBar bar = manager.getJMenuBar();
                for (int i = 0; i < bar.getMenuCount(); i++) {
                    if ("성능 분석".equals(bar.getMenu(i).getText())) menu = bar.getMenu(i);
                    if ("설정".equals(bar.getMenu(i).getText())) options = bar.getMenu(i);
                }
                if (menu == null || options == null) throw new AssertionError("manager menus");
                boolean connections = false;
                for (int i = 0; i < options.getItemCount(); i++) {
                    JMenuItem entry = options.getItem(i);
                    if (entry == null) continue;
                    if ("서버 설정".equals(entry.getText())) settings = entry;
                    if (entry instanceof JCheckBoxMenuItem && "신규 접속 출력".equals(entry.getText())) {
                        connections = entry.isEnabled();
                    }
                }
                if (settings == null || !connections) throw new AssertionError("settings menu");
            } catch (ReflectiveOperationException | UnsupportedLookAndFeelException e) {
                throw new AssertionError(e);
            }
        });
        await(() -> ((JTextArea)read(manager, "statusArea")).getText().contains("힙 확보"));
        // Wait for the window manager to finish applying the initial size hints.
        EventQueue.invokeAndWait(() -> {
            manager.setBounds(130, 130, 1010, 570);
            manager.validate();
        });
        await(() -> manager.getWidth() >= 1000 && manager.getHeight() >= 560);
        robot.waitForIdle();
        captureSettings();
        EventQueue.invokeAndWait(() -> menu.doClick(0));
        await(() -> menu.isPopupMenuVisible());
        capture(manager, "manager.png");
        EventQueue.invokeAndWait(() -> {
            MenuSelectionManager.defaultManager().clearSelectedPath();
            menu.getItem(0).doClick(0);
            diagnostics = (CL2StatusWnd)read(manager, "statusWindow");
        });
        await(() -> !(Boolean)read(diagnostics, "busy") && CProfile.IsActive());
        EventQueue.invokeAndWait(() -> {
            var tabs = (JTabbedPane)read(diagnostics, "tabs");
            if (tabs.getTabCount() != 6) throw new AssertionError("diagnostic tabs");
            tabs.setSelectedIndex(CL2StatusWnd.MEMORY);
        });
        await(() -> !(Boolean)read(diagnostics, "busy") && CProfile.IsActive()
                && ((JTextArea)read(diagnostics, "text")).getText().contains("JVM 스레드"));
        capture(diagnostics, "diagnostics.png");
        EventQueue.invokeAndWait(() -> manager.dispose());
        await(() -> !CProfile.IsActive());
        System.out.println("PASS no world, no DB, no generated traffic, profile closed");
    }

    public static void main(String[] args) {
        try { run(); }
        catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
