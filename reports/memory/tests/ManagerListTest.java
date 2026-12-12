package l1j.server.swing;

import java.awt.EventQueue;
import java.awt.Window;
import java.lang.reflect.Method;
import java.sql.DriverManager;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.JDialog;
import javax.swing.Timer;
import com.zaxxer.hikari.HikariDataSource;
import l1j.server.DatabaseFactory;
import l1j.server.server.datatables.IpTable;

public final class ManagerListTest {
    static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }
    public static void main(String[] args) throws Exception {
        boolean patched = Boolean.parseBoolean(args[0]);
        String url = "jdbc:h2:mem:manager;MODE=MySQL;DB_CLOSE_DELAY=-1";
        try (var pool = new HikariDataSource(); var db = DriverManager.getConnection(url); var statement = db.createStatement()) {
            pool.setJdbcUrl(url);
            var field = DatabaseFactory.class.getDeclaredField("DATABASE_POOL");
            field.setAccessible(true);
            field.set(null,pool);
            statement.execute("CREATE TABLE ban_ip(ip VARCHAR PRIMARY KEY)");
            statement.execute("INSERT INTO ban_ip VALUES ('keep-row')");
            AtomicReference<chocco> frame = new AtomicReference<>();
            EventQueue.invokeAndWait(() -> frame.set(new chocco(false)));
            var table = IpTable.getInstance();
            check(chocco.iplist.getItemCount() == 1,"initial");
            int cycles = 500;
            for (int i=0; i<cycles; ++i) {
                table.banIp("test-row");
                check(table.isBannedIp("test-row"),"inserted");
                check(table.liftBanIp("test-row"),"removed");
                check(!table.isBannedIp("test-row"),"missing");
            }
            EventQueue.invokeAndWait(()->{});
            try(var rows=statement.executeQuery("SELECT COUNT(*) FROM ban_ip")) {
                check(rows.next() && rows.getInt(1)==1,"db baseline");
            }
            int extra = chocco.iplist.getItemCount() - 1;
            check(extra == (patched ? 0 : cycles),"command lifecycle");
            System.out.printf("cycles=%d databaseRows=1 leftoverUiRows=%d%n",cycles,extra);
            Method remove = chocco.class.getDeclaredMethod("menu5ActionPerformed", java.awt.event.ActionEvent.class);
            remove.setAccessible(true);
            EventQueue.invokeAndWait(() -> {
                Timer timer = new Timer(10, x -> {
                    for (Window w : Window.getWindows())
                        if (w instanceof JDialog && w.isShowing()) w.dispose();
                });
                timer.start();
                try {
                    chocco.serverstart = true;
                    table.banIp("old-double-row");
                    chocco.iplist.add("old-double-row");
                    chocco.iplist.select(chocco.iplist.getItemCount()-1);
                    remove.invoke(frame.get(), new Object[]{null});
                    int remaining = chocco.iplist.getItemCount() - 1 - extra;
                    check(remaining == (patched ? 0 : 1),"legacy duplicate");
                    check(!table.isBannedIp("old-double-row"),"db and list");
                    table.banIp("already-hidden-row");
                    chocco.iplist.remove("already-hidden-row");
                    check(table.liftBanIp("already-hidden-row"),"hidden before remove");
                    check(chocco.iplist.getItem(0).equals("keep-row"),"unrelated row");
                    System.out.printf("managerRemoveRemaining=%d alreadyHidden=OK unrelatedRow=OK%n",remaining);
                } catch (Exception e) {
                    throw new RuntimeException(e);
                } finally {
                    timer.stop();
                    frame.get().dispose();
                }
            });
            check(pool.getHikariPoolMXBean().getActiveConnections()==0,"closed");
        }
    }
}
