package l1j.server.server.model.inventory;
import static joinchecks.Trace.*;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.storage.cached.CTransaction;
public final class L1InventoryTransaction implements AutoCloseable {
  public static L1InventoryTransaction begin(L1PcInstance pc,int lane){ add("begin:"+lane); if(rejectTx)throw new IllegalStateException();return new L1InventoryTransaction(); }
  public void requireTables(String... tables) {add(String.join("/",tables));}
  public void sql(CTransaction.Mutation action) {mutation=action;add("mutation");}
  public void onFailure(Runnable action) {failure=action;add("onFailure");}
  public void commitAfterInventoryRelease(Runnable action) {success=action;add("commitPending");}
  public void close(){add("release");}
}
