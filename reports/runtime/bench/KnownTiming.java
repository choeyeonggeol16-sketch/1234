import java.lang.management.ManagementFactory;
import java.util.Arrays;
import l1j.server.server.model.CKnownObjectContainer;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;

public final class KnownTiming {
    static final int RUN=Integer.getInteger("known.runs", 120000);
    static final java.lang.management.ThreadMXBean bean=ManagementFactory.getThreadMXBean();
    static final CWorldObject[] pool=new CWorldObject[480];
    static void measure(int n) {
        CKnownObjectContainer index=new CKnownObjectContainer();
        int start=0;
        for(int i=0;i<n;i++) index.add(pool[i]);
        long[] samples=new long[7];
        for(int run=-3;run<7;run++) {
            long before=bean.getCurrentThreadCpuTime();
            for(int i=0;i<RUN;i++) {
                CWorldObject removed=pool[start], arriving=pool[(start+n)%pool.length];
                if(!index.contains(removed) || index.contains(arriving) || !index.remove(removed)
                        || !index.add(arriving)) throw new AssertionError();
                if(++start==pool.length) start=0;
            }
            if(run>=0) samples[run]=bean.getCurrentThreadCpuTime()-before;
        }
        Arrays.sort(samples);
        System.out.printf("%.2f ", samples[3]/(double)RUN);
    }
    public static void main(String[] args) {
        for(int i=0;i<pool.length;i++) pool[i]=(i%5==0)?new User():new CWorldObject();
        measure(10);
        measure(60);
        measure(160);
        System.out.println();
    }
}
