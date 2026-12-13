package l1j.server.server.model;

import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import l1j.server.server.model.item.CDefinitionScript;

public final class RegistryLiveCheck {
    private static Instrumentation inst;
    public static void premain(String args, Instrumentation agent) { inst=agent; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static final Object A=new Object(), B=new Object();

    // Include each registry, its live state, view, count and all directory/leaf
    // nodes and arrays. Do not charge shared lock stripes or payload objects.
    static long bytes(Object obj,Set<Object> seen) throws Exception {
        if(obj==null || obj==A || obj==B || !seen.add(obj)) return 0;
        long total=inst.getObjectSize(obj);
        if(obj instanceof Object[] x) {
            for(Object v:x) total+=bytes(v,seen);
        } else if(!(obj instanceof AtomicInteger)) {
            check(obj.getClass().getName().startsWith(CIntRegistry.class.getName()));
            for(Field f:obj.getClass().getDeclaredFields()) {
                if(Modifier.isStatic(f.getModifiers())||f.getType().isPrimitive()) continue;
                f.setAccessible(true);
                total+=bytes(f.get(obj),seen);
            }
        }
        return total;
    }
    static void size(String label,Collection<CIntRegistry<Object>> regs) throws Exception {
        long total=0;
        int count=0;
        for(var r:regs) {
            total+=bytes(r,Collections.newSetFromMap(new IdentityHashMap<>()));
            count+=r.size();
        }
        System.out.printf("SIZE %s bytes=%d maps=%d ids=%d%n",label,total,regs.size(),count);
    }
    static void sizes() throws Exception {
        var r=new CIntRegistry<>();
        size("empty",List.of(r));
        r.put(0x123400,A);
        size("one",List.of(r));
        for(int i=1;i<256;i++) r.put(0x123400+i,A);
        size("fullLeaf",List.of(r));
        r.put(0x123500,B);
        size("twoRanges",List.of(r));
        r.remove(0x123500);
        size("backToOneRange",List.of(r));
        for(int i=0;i<256;i++) r.remove(0x123400+i);
        size("retired",List.of(r));
        check(r.isEmpty());
        var maps=new TreeMap<Integer,CIntRegistry<Object>>();
        int id=0x10000000;
        for(String table:List.of("spawnlist","spawnlist_npc")) {
            try(var rs=CDefinitionScript.open(table)) {
                while(rs.next()) {
                    int n=rs.getInt("count");
                    if(n<=0) continue;
                    var registry=maps.computeIfAbsent(rs.getInt("mapid"),ignored->new CIntRegistry<>());
                    for(int i=0;i<n;i++) registry.put(id++,A);
                }
            }
        }
        size("mapObjects",maps.values());
        int count=0;
        for(var registry:maps.values()) {
            for(Object v:registry.values()){check(v==A);count++;}
            registry.clear();
            registry.put(id++,B);
        }
        size("onePlayerPerMap",maps.values());
        check(count==34238 && maps.size()==292);
        System.out.printf("PASS simulated maps=%d registrations=%d%n",maps.size(),count);
    }
    static void random() {
        var registry=new CIntRegistry<Object>();
        var oracle=new TreeMap<Integer,Object>(Integer::compareUnsigned);
        var rng=new Random(177);
        var view=registry.values();
        int[] bounds={0,1,-1,-2,Integer.MIN_VALUE,Integer.MAX_VALUE,255,256,65535,65536,1<<24,-256,-257};
        for(int i=0;i<30000;i++) {
            int k=i%4==0 ? rng.nextInt(512) : i%4==1 ? rng.nextInt() : bounds[rng.nextInt(bounds.length)];
            Object obj=rng.nextBoolean()?A:B;
            switch(rng.nextInt(5)) {
                case 0,1 -> {
                    Object fresh=new Object();
                    check(registry.put(k,fresh)==oracle.put(k,fresh));
                }
                case 2 -> check(registry.remove(k)==oracle.remove(k));
                case 3 -> {
                    if(rng.nextBoolean()) obj=oracle.get(k);
                    check(registry.remove(k,obj)==(obj!=null&&oracle.remove(k,obj)));
                }
                case 4 -> check(registry.get(k)==oracle.get(k));
            }
            check(registry.size()==oracle.size()&&view.size()==oracle.size());
            if(i%67==0) check(new ArrayList<>(view).equals(new ArrayList<>(oracle.values())));
            if(i%313==0) { registry.clear(); oracle.clear(); check(view.isEmpty()); }
        }
        registry.clear();
        check(registry.get((Integer)null)==null&&registry.remove((Integer)null)==null);
        Object lock=registry.lockForKey(-7);
        registry.put(-7,A);
        var it=view.iterator();
        registry.put(0,B);
        check(it.next()==A && !it.hasNext());
        check(new ArrayList<>(view).equals(List.of(B,A)));
        check(registry.remove(-7,A) && registry.remove(0,B));
        check(registry.lockForKey(-7)==lock);
        System.out.println("PASS 30000 operations, signed boundaries, unsigned iteration, clear, retirement, old iterator, stripe stability");
    }
    static void race() throws Exception {
        var pool=Executors.newFixedThreadPool(4);
        var r=new CIntRegistry<>();
        int cycles=1000;
        CyclicBarrier phase=new CyclicBarrier(4);
        List<Future<?>> tasks=new ArrayList<>();
        try {
            for(int lane=0; lane<4; lane++) {
                int task=lane;
                tasks.add(pool.submit(()->{
                    for(int i=0;i<cycles;i++) {
                        int key=(i&1)==0?0x10000005:-1;
                        int other=key^(1<<(8+8*(i%3)));
                        if(task==0) r.put(key,A);
                        phase.await(5,TimeUnit.SECONDS);
                        if(task==0) {
                            if(i%3==0) check(r.remove(key,A));
                            else check(r.put(key,B)==A);
                        }
                        if(task==1) check(r.put(other,A)==null);
                        if(task==2) check(r.put(key^1,B)==null);
                        if(task==3) {
                            for(int j=0;j<16;j++) {
                                check(r.get(key^2)==null);
                                if(i%3!=0) check(r.get(key)!=null);
                            }
                            for(Object v:r.values()) check(v==A||v==B);
                        }
                        phase.await(5,TimeUnit.SECONDS);
                        if(task==0) {
                            check(r.get(key)==(i%3==0?null:B) && r.get(other)==A && r.get(key^1)==B);
                            check(r.size()==(i%3==0?2:3));
                            r.remove(key); r.remove(other); r.remove(key^1);
                            check(r.isEmpty());
                        }
                        phase.await(5,TimeUnit.SECONDS);
                    }
                    return null;
                }));
            }
            for(var task:tasks) task.get(40,TimeUnit.SECONDS);
        } finally {pool.shutdownNow();}
        System.out.println("PASS 4 lanes, 1000 concurrent directory promotions, removal, lookup and replacement rounds");
    }
    static void churn() {
        var meter=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        var r=new CIntRegistry<>();
        long[] runs=new long[5];
        for(int pass=-2;pass<5;pass++) {
            long start=meter.getCurrentThreadAllocatedBytes();
            for(int i=0;i<10000;i++) {
                int k=i*1024;
                r.put(k,A); check(r.get(k)==A && r.remove(k,A));
            }
            if(pass>=0) runs[pass]=meter.getCurrentThreadAllocatedBytes()-start;
        }
        Arrays.sort(runs);
        System.out.printf("ALLOC oneRangeChurn bytes=%d cycles=10000 samples=%s%n",runs[2],Arrays.toString(runs));
    }
    public static void main(String[] args) throws Exception {
        sizes(); random(); race(); churn();
    }
}
