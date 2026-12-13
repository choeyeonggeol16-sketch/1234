// 상점과 창고 이용이 제한된 아이템을 판별한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.datatables;

import java.util.ArrayList;
import java.util.logging.Logger;

public class NoShopAndWare {
    private static final class Holder {
        static final NoShopAndWare INSTANCE = new NoShopAndWare();
    }
    private final ItemRestrictionTable restrictions =
            new ItemRestrictionTable("noshopandware", "상점·창고 금지", Logger.getLogger(NoShopAndWare.class.getName()));

    private NoShopAndWare() {}
    public static NoShopAndWare getInstance() { return Holder.INSTANCE; }
    public void storeId(int itemId) { restrictions.storeId(itemId); }
    public void deleteId(int itemId) { restrictions.deleteId(itemId); }
    public void reload() { restrictions.reload(); }
    public ArrayList<Integer> getIdList() {
        return restrictions.copyIdList();
    }
    public boolean isNoShopAndWare(int itemId) { return restrictions.contains(itemId); }
}
