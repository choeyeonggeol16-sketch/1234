import com.sun.management.ThreadMXBean;
import java.lang.management.ManagementFactory;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.inventory.warehouse.PrivateWarehouse;
import l1j.server.server.model.inventory.warehouse.Warehouse;
import l1j.server.server.templates.CEtcItem;

/** Exercise warehouse admission without starting CacheD or accessing SQL.
 * The final sentinel stops every successful prefix before the DB lane check. */
public final class ItemDbCheck {
    static final boolean PATCHED=Boolean.getBoolean("rkern.dbwork");
    static final CEtcItem TYPE=new CEtcItem();
    static final class End extends RuntimeException {
        End() { super(null,null,false,false); }
    }
    static final End DONE=new End();
    static final class Sentinel extends CItem {
        Sentinel() { super(TYPE,1); }
        @Override public int getId() { throw DONE; }
    }
    static final class Vault extends PrivateWarehouse {
        Vault() { super("warehouse-test"); }
        void seed(CItem item) throws Exception {
            _items.Push(item);
            CWorld.getInstance().storeObject(item);
            var loaded=Warehouse.class.getDeclaredField("itemsLoaded");
            loaded.setAccessible(true);
            loaded.setBoolean(this,true);
        }
    }
    static void check(boolean ok,String msg) { if(!ok) throw new AssertionError(msg); }
    static CItem row(int id) {
        var item=new CItem(TYPE,1);
        item.setId(id);
        return item;
    }
    static ArrayList<CItem> rows(int n) {
        var result=new ArrayList<CItem>(n+2);
        for (int i=0;i<n;i++) result.add(row(950001+i*17));
        return result;
    }
    static void reject(Vault vault,List<CItem> rows) {
        try {
            vault.installLoadedSnapshot(rows);
            throw new AssertionError("unexpected admission");
        } catch (SQLException invalid) {
            check("Invalid or duplicate warehouse snapshot: warehouse-test".equals(invalid.getMessage()),"wrong rejection");
        }
    }
    static void prefix(Vault vault,List<CItem> rows) throws Exception {
        try {
            vault.installLoadedSnapshot(rows);
            throw new AssertionError("missing database boundary");
        } catch (End end) { check(end==DONE,"wrong sentinel"); }
    }
    static long measure(Vault vault,int size,boolean duplicate) throws Exception {
        List<CItem> input=rows(size);
        if(duplicate) input.add(row(input.get(size/2).getId()));
        input.add(new Sentinel());
        var bean=(ThreadMXBean)ManagementFactory.getThreadMXBean();
        if(!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        long tid=Thread.currentThread().threadId(), best=Long.MAX_VALUE;
        int rounds=size>=512?256:1024;
        for(int pass=0;pass<4;pass++) {
            long before=bean.getThreadAllocatedBytes(tid);
            for(int i=0;i<rounds;i++) {
                if(duplicate) reject(vault,input); else prefix(vault,input);
            }
            long delta=bean.getThreadAllocatedBytes(tid)-before;
            if(pass>0) best=Math.min(best,delta);
        }
        return Math.round((double)best/rounds);
    }
    static void run() throws Exception {
        TYPE.setItemId(40308); TYPE.set_stackable(true);
        Vault vault=new Vault();
        var world=CWorld.getInstance();
        CItem existing=row(943103);
        vault.seed(existing);
        long sid=world.smartIdOf(existing);
        check(sid!=0 && vault.ItemsLoaded(),"prior warehouse");
        var snapshot=vault.GetItemsSnapshot();
        var invalidCount=row(952500); invalidCount.setCount(0);
        for(CItem invalid:new CItem[]{null,row(0),row(-1),invalidCount,row(950001),row(950018)}) {
            var input=rows(3);
            input.add(invalid); input.add(new Sentinel());
            reject(vault,input);
            check(vault.GetItemsSnapshot()==snapshot && vault.getSize()==1,"membership changed");
            check(world.findObjectBySmartId(sid)==existing && vault.GetByServerID(existing.getId())==existing,
                    "prior world entry lost");
            for (int i=0;i<3;i++) check(world.findObject(input.get(i).getId())==null,"partial registration");
        }
        var max=row(Integer.MAX_VALUE);
        prefix(vault,List.of(row(1),row(256),row(257),max,new Sentinel()));
        reject(vault,List.of(max,row(Integer.MAX_VALUE),new Sentinel()));
        reject(vault,List.of(max,max,new Sentinel()));
        System.out.println("PASS warehouse rejects invalid rows and duplicate identities before publication");
        for(int count:new int[]{1,64,512}) {
            long accepted=measure(vault,count,false);
            long rejected=measure(vault,count,true);
            check(accepted>0 && rejected>0,"allocation counter");
            if(count==512) check((accepted<12000)==PATCHED,"unexpected large validation footprint");
            System.out.println("OBSERVATION warehouseIds"+count+"Bytes="+accepted);
            System.out.println("OBSERVATION warehouseDuplicate"+count+"Bytes="+rejected);
        }
        check(vault.GetItemsSnapshot()==snapshot && world.findObjectBySmartId(sid)==existing,"snapshot changed");
        vault.clearItems();
        check(world.findObjectBySmartId(sid)==null && vault.getSize()==0,"retirement");
        System.out.println("PASS distinct IDs sharing a template, prior inventory, world identity and cleanup");
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable failure){ failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
