import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Locale;
import l1j.server.server.model.CIntRegistry;
import l1j.server.server.model.character.itemreuse.DelayTime;

public final class RuntimeTiming {
    static volatile int sink;
    static void registry(int rows) {
        var registry = new CIntRegistry<Object>();
        Object marker=new Object();
        for (int id=0;id<rows;id++) registry.put(id, marker);
        var cpu=ManagementFactory.getThreadMXBean();
        long[] samples=new long[9];
        int count=1<<20;
        for (int pass=-4;pass<9;pass++) {
            int sum=0;
            long t=cpu.getCurrentThreadCpuTime();
            for(int i=0;i<count;i++) {
                int id=(i*173)&(rows-1);
                if(registry.get(id)==marker) sum++;
                if(registry.get(id+rows)!=null) sum--;
            }
            samples[Math.max(pass,0)]=cpu.getCurrentThreadCpuTime()-t;
            if(sum!=count) throw new AssertionError();
            sink=sum;
        }
        Arrays.sort(samples);
        System.out.printf("%.3f ",samples[4]/(double)count);
    }
    public static void main(String[] args)throws Exception {
        Locale.setDefault(Locale.ROOT);
        registry(128);
        registry(4096);
        KnownTiming.main(args);
        DelayTime.main(args);
    }
}
