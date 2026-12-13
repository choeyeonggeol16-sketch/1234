import java.lang.instrument.Instrumentation;
import java.lang.ref.Reference;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import l1j.server.server.model.Instance.CItem;

/** Count only the distinct saved rows/pages still reachable from 128 items. */
public final class PageLifetimeCheck {
    private static Instrumentation inst;
    private static final Field field;
    private static boolean after;
    static {
        try {
            field=CItem.class.getDeclaredField("_lastStatus");
            field.setAccessible(true);
        } catch (ReflectiveOperationException e) {throw new AssertionError(e);}
    }
    public static void premain(String ignored, Instrumentation value){inst=value;}
    private static ArrayList<WeakReference<?>> sample(ArrayList<CItem> items, int perPage) throws Exception {
        var seen=new IdentityHashMap<Object,Boolean>();
        var pages=new ArrayList<WeakReference<?>>();
        int rows=0;
        long bytes=0;
        for(int j=0;j<items.size();j++) {
            CItem item=items.get(j);
            if(j%16<perPage) assert item.getLastStatus().count==j+1;
            assert item.getRecordingColumns()==0;
            Object stored=field.get(item);
            if(seen.put(stored,true)!=null)continue;
            if(stored instanceof int[]) pages.add(new WeakReference<>(stored));
            else if(stored instanceof CItem.LastStatus) ++rows;
            else throw new AssertionError("missing row");
            bytes+=inst.getObjectSize(stored);
        }
        System.out.printf("RETAINED promoted=%d pages=%d mutable=%d bytes=%d%n",8*perPage,pages.size(),rows,bytes);
        assert pages.size()==(after && perPage!=16?8:0);
        assert rows==(after?8*perPage:128);
        return pages;
    }
    public static void main(String[] args) throws Exception {
        after=args[0].equals("after");
        var items=new ArrayList<CItem>();
        for(int i=0;i<128;i++) {
            var item=new CItem();
            item.setItemId(41000+i);
            item.setCount(i+1);
            items.add(item);
        }
        if(after) Class.forName(CItem.class.getPackageName()+".CItemFactory")
                .getMethod("InitInventory",ArrayList.class).invoke(null,items);
        else for(CItem item:items)item.getLastStatus().updateAll();
        var pages=sample(items,0);
        for(int take:new int[]{1,8,15,16})sample(items,take);
        for(int i=0;i<12 && pages.stream().anyMatch(w->!w.refersTo(null));++i){
            System.gc();
            Thread.sleep(30);
        }
        for(var page:pages)assert page.refersTo(null);
        Reference.reachabilityFence(items);
        System.out.println("PASS no original page retained after all 128 mutable views opened, inventory still reachable");
    }
}
