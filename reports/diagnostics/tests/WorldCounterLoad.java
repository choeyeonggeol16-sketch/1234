package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.List;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CTileMap;

/** Standalone common workload for the old and the new world registries. */
public final class WorldCounterLoad {
    static final int X = 32768;
    static volatile long sink;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static CMap terrain(int id) {
        return new CTileMap(id, new byte[64][64], X-32, X-32,
                false,true,true,true,true,true,true,true,true,true,true,false);
    }
    static <T extends CWorldObject> T at(T actor, int id, CMap map) {
        actor.setId(id);
        actor.SetPos(X, X, map);
        return actor;
    }

    interface Work { long run(int n); }

    static void measure(String name, int iterations, Work run) {
        var meter=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if(!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        if(!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        long[] nanos=new long[7], allocations=new long[7];
        for(int pass=-5;pass<7;pass++) {
            long allocated=meter.getCurrentThreadAllocatedBytes();
            long start=meter.getCurrentThreadCpuTime();
            long count=run.run(iterations);
            long elapsed=meter.getCurrentThreadCpuTime()-start;
            allocated=meter.getCurrentThreadAllocatedBytes()-allocated;
            check(count==iterations);
            sink=count;
            if(pass>=0) { nanos[pass]=elapsed; allocations[pass]=allocated; }
        }
        Arrays.sort(nanos);
        Arrays.sort(allocations);
        System.out.println("OBSERVATION world "+name+" calls="+iterations+
                " cpuNsPerPair="+nanos[3]/iterations+" allocatedBytesTotal="+allocations[3]);
    }

    static void run() {
        var factory=new CObjectFactory();
        var maps=new CWorldMapObjects(List.of(0),factory);
        CMap map=terrain(0);
        // An occupied leaf and page let us measure a real enter/leave without growing storage.
        var anchor=at(new CWorldObject(),4100,map);
        factory.install(anchor);
        check(maps.enter(anchor,true));
        var items=new CItem[128];
        for(int i=0;i<items.length;i++) items[i]=at(new CItem(),4120+i,map);
        measure("registerRetire",120000,n->{
            long success=0;
            for(int i=0;i<n;i++) {
                var item=items[i&127];
                factory.install(item);
                if(factory.remove(item)) ++success;
            }
            return success;
        });
        measure("mapEnterLeave",120000,n->{
            long success=0;
            for(int i=0;i<n;i++) {
                var item=items[i&127];
                if(maps.enter(item,true) && maps.remove(item,0)) ++success;
            }
            return success;
        });
        measure("registerEnterLeaveRetire",120000,n->{
            long success=0;
            for(int i=0;i<n;i++) {
                var item=items[i&127];
                factory.install(item);
                if(maps.enter(item,true) && maps.remove(item,0) && factory.remove(item)) ++success;
            }
            return success;
        });
        check(factory.size()==1 && maps.members(0).size()==1);
        check(maps.remove(anchor,0) && factory.remove(anchor));
        System.out.println("PASS registration, membership and combined cycles");
    }
    public static void main(String[] args) {
        try {run();} catch(Throwable t) {t.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
