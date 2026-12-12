import java.awt.*;
import java.lang.reflect.*;
import javax.swing.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.companion.basic.classinfo.CompanionClassInfo;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.swing.Give;

public class GiveUiTest {
    static class UiPc extends GrantTest.Owner {
        final GrantTest.Inventory testInventory = new GrantTest.Inventory(this);
        @Override public CUserInventory getInventory() { return testInventory; }
    }
    static Object component(Give frame, String name) throws Exception {
        Field f = Give.class.getDeclaredField(name);
        f.setAccessible(true);
        return f.get(frame);
    }
    static void click(UiPc pc) throws Exception {
        Give frame = new Give(pc);
        ((JTextField)component(frame,"ItemNum")).setText("40308");
        ((JTextField)component(frame,"ItemCount")).setText("5");
        ((JButton)component(frame,"GiveOk")).doClick(0);
        if (frame.isDisplayable()) ((JButton)component(frame,"GiveCancel")).doClick(0);
        if (frame.isDisplayable()) throw new AssertionError("undisposed");
    }
    public static void main(String[] args) throws Exception {
        boolean baseline = args[0].equals("before");
        CompanionClassInfo.do_load();
        CWorld w = CWorld.getInstance();
        UiPc pc = new UiPc();
        pc.setName("GiveTest");
        pc.setId(12345);
        w.storeObject(pc);
        int start = w.objectCount();
        EventQueue.invokeAndWait(()->{
            Timer timer = new Timer(15,e->{
                for (Window window : Window.getWindows())
                    if (window instanceof JDialog && window.isShowing()) window.dispose();
            });
            timer.start();
            try {
                for (int i = 0; i < 10; ++i) click(pc);
                int merged = w.objectCount()-start;
                GrantTest.eq(pc.testInventory.GetItemAmount(40308),50,"amount");
                GrantTest.eq(pc.testInventory.getSize(),1,"rows");
                GrantTest.eq(merged,baseline?10:1,"registered after merge");
                pc.testInventory.maxAllowed=0;
                for (int i = 0; i < 10; ++i) click(pc);
                int rejected = w.objectCount()-start-merged;
                GrantTest.eq(rejected,baseline?20:0,"registered on rejection");
                pc.testInventory.clearItems();
                GrantTest.eq(w.objectCount()-start,baseline?29:0,"post cleanup");
                System.out.println(args[0]+" Swing Give clicks=20 mergedGrants=10 count=50 rows=1 mergeOrphans="+(merged-1)+" refusedGrants=10 refusedOrphans="+rejected+" worldDeltaAfterInventoryClear="+(w.objectCount()-start));
            } catch (Exception failure) {
                throw new RuntimeException(failure);
            } finally {
                timer.stop();
                for (Window window : Window.getWindows()) window.dispose();
            }
        });
        System.exit(0);
    }
}
