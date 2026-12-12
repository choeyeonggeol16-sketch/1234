package l1j.server.server.model.inventory;
import l1j.server.server.model.Instance.*;
public final class L1InventoryTransaction implements AutoCloseable {
    public static Runnable pending;
    public static L1InventoryTransaction begin(L1PcInstance pc, int key) {
        pending = null;
        return new L1InventoryTransaction();
    }
    public boolean debit(L1ItemInstance item, int count) { return true; }
    public L1ItemInstance grant(int id, int count) { return new L1ItemInstance(); }
    public void commit(Runnable afterCommitted) { pending = afterCommitted; }
    public void close() {}
}
