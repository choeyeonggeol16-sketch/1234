import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import l1j.server.server.storage.cached.CAccount;
import l1j.server.server.storage.cached.CUser;
import l1j.server.server.storage.cached.CWareHouse;

/** Shallow size of CAccount and its private character index, excluding CUser and text. */
public class FootprintDbCheck {
    static Instrumentation inst;
    static final boolean updated=Boolean.getBoolean("rkern.dbwork");
    static volatile Object sink;
    public static void premain(String args, Instrumentation instrumentation) { inst=instrumentation; }
    static void check(boolean ok){ if (!ok) throw new AssertionError(); }

    static long size(CAccount a) throws Exception {
        Field f=CAccount.class.getDeclaredField("characters");
        f.setAccessible(true);
        long bytes=inst.getObjectSize(a);
        Object index=f.get(a);
        if (index==null) return bytes;
        bytes+=inst.getObjectSize(index);
        for(Field m:index.getClass().getDeclaredFields()) {
            if(Modifier.isStatic(m.getModifiers()) || !m.getType().isArray()) continue;
            m.setAccessible(true);
            Object arr=m.get(index);
            if (arr!=null) bytes+=inst.getObjectSize(arr);
        }
        return bytes;
    }

    static void index() throws Exception {
        final var a=new CAccount("demo");
        final long empty=size(a);
        CUser[] rows=new CUser[16];
        System.out.println("OBSERVATION bindings=0 bytes="+empty);
        for(int i=0;i<rows.length;i++) {
            rows[i]=new CUser("row"+i);
            rows[i].bind("demo",11000+i);
            a.setCharacter(rows[i]);
            check(a.characterCount()==i+1 && a.character(11000+i)==rows[i]);
            if(i<2) check((size(a)==empty)==updated);
            if(i<3 || i==7 || i==15) System.out.println("OBSERVATION bindings="+(i+1)+" bytes="+size(a));
        }
        for (int i=0;i<15;i++) check(a.deleteCharacter(rows[i].objectId,rows[i]));
        check(a.characterCount()==1 && a.character(11015)==rows[15]);
        System.out.println("OBSERVATION backToOne bytes="+size(a));
        check(a.deleteCharacter(11015,rows[15]) && size(a)==empty && !a.hasCharacters());
        System.out.println("PASS account index sizes, promotion, shrink, exact release");
    }

    static void batch(int n) {
        var owners=new CWareHouse();
        var bean=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        int loops=n<100?2000:60;
        long[] results=new long[5];
        for(int sample=-3;sample<results.length;sample++) {
            long start=bean.getCurrentThreadAllocatedBytes();
            for(int j=0;j<loops;j++) {
                for(int id=1;id<=n;id++) owners.addPendingId(44002,id);
                var ids=owners.pendingItemIds.get(44002);
                sink=ids;
                check(ids.size()==n);
                for(int id=1;id<=n;id++) owners.removePendingId(44002,id);
                check(owners.pendingItemIds.isEmpty());
            }
            if(sample>=0) results[sample]=(bean.getCurrentThreadAllocatedBytes()-start)/loops;
        }
        Arrays.sort(results);
        System.out.println("OBSERVATION pending="+n+" allocatedPerFillAndDrain="+results[2]+" samples="+Arrays.toString(results));
    }

    public static void main(String[] args) throws Exception {
        index();
        for(int n:new int[]{1,2,10,64,512,4096}) batch(n);
        sink=null;
        System.out.println("PASS pending owner growth from 1 through 4096 and cleanup");
    }
}
