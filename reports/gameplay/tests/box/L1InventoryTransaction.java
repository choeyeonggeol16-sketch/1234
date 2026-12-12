package l1j.server.server.model.inventory;
import java.util.*;
import java.util.function.Consumer;
import boxcheck.Trace;
import l1j.server.server.model.Instance.*;
public final class L1InventoryTransaction implements AutoCloseable {
    public static List<L1ItemInstance> grants = new ArrayList<>();
    public static Runnable success, failure;
    public static L1InventoryTransaction begin(L1PcInstance pc, int key) {
        Trace.add("begin");
        grants.clear(); success = failure = null;
        return new L1InventoryTransaction();
    }
    public boolean debit(L1ItemInstance source, int amount) {
        Trace.add("debit:"+source.getItemId()+":"+amount);
        return true;
    }
    public void change(L1ItemInstance source, Consumer<L1ItemInstance> change){
        Trace.add("time"); change.accept(source);
    }
    public L1ItemInstance grant(L1ItemInstance item) {
        Trace.add("grant:"+item.getItemId()+":"+item.getCount()+":"+item.getEnchantLevel()+":"+item.getAttrEnchantLevel());
        grants.add(item);
        return item;
    }
    public void onFailure(Runnable onFailure){ failure = onFailure; }
    public void commit(Runnable onSuccess){ success = onSuccess; Trace.add("queued"); }
    public void commitAfterInventoryRelease(Runnable onSuccess){ success = onSuccess; Trace.add("queued-release"); }
    public void close(){ Trace.add("closed"); }
}
