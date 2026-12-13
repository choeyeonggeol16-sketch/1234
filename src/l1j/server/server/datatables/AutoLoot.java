// 자동 획득 대상 아이템을 판별한다.
package l1j.server.server.datatables;

import java.util.ArrayList;
import java.util.logging.Logger;

public class AutoLoot {
    private static final class Holder {
        static final AutoLoot INSTANCE = new AutoLoot();
    }
    private final ItemRestrictionTable restrictions =
            new ItemRestrictionTable("autoloot", "AutoLoot", Logger.getLogger(AutoLoot.class.getName()));

    private AutoLoot() {}
    public static AutoLoot getInstance() { return Holder.INSTANCE; }
    public void storeId(int itemId) { restrictions.storeId(itemId); }
    public void deleteId(int itemId) { restrictions.deleteId(itemId); }
    public static void reload() { getInstance().restrictions.reload(); }
    public void reload1() { restrictions.reload(); }
    public ArrayList<Integer> getIdList() {
        return restrictions.copyIdList();
    }
    public boolean isAutoLoot(int itemId) { return restrictions.contains(itemId); }
}
