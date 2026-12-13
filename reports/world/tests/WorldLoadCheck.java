package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.function.IntSupplier;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;

/** One-thread CPU and allocation probes. No controller work, socket or DB traffic. */
public final class WorldLoadCheck {
    static final int X = 32768;
    static CMap terrain;
    static final com.sun.management.ThreadMXBean meter =
            ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
    static volatile long sink;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static <T extends CWorldObject> T object(T o,int id,int x,int y) {
        o.setId(id);
        o.SetPos(x,y,terrain);
        return o;
    }
    static void measure(String what,int runs,IntSupplier task) {
        long[] samples=new long[7], alloc=new long[7];
        for(int pass=-5;pass<7;pass++) {
            long sum=0;
            long start=meter.getCurrentThreadCpuTime();
            long bytes=meter.getCurrentThreadAllocatedBytes();
            for(int i=0;i<runs;i++) sum+=task.getAsInt();
            bytes=meter.getCurrentThreadAllocatedBytes()-bytes;
            long cost=meter.getCurrentThreadCpuTime()-start;
            sink=sum;
            if(pass>=0) {
                samples[pass]=cost/runs;
                alloc[pass]=bytes/runs;
            }
        }
        Arrays.sort(samples);
        Arrays.sort(alloc);
        System.out.printf("OBSERVATION world %s runs=%d cpuNsPerScan=%d bytesPerScan=%d%n",
                what,runs,samples[3],alloc[3]);
    }
    static void run() {
        if (!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        if (!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        terrain=CWorldMap.getInstance().getMap((short)0);
        var grid=new LocalWorldMap();
        var users=new ArrayList<User>(512);
        // A 128 x 128 cell region, each cell contains a non-player world object.
        CWorldObject[] probes=new CWorldObject[1024];
        for(int i=0;i<16384;i++) {
            var actor=object(new CWorldObject(),i+1,X+(i%128-64)*8,X+(i/128-64)*8);
            grid.enterSilently(actor);
            if(i%16==0) probes[i/16]=actor;
        }
        var origin=object(new CWorldObject(),50000,X,X);
        int[] index={0};
        check(grid.getCellCount()==16384 && !grid.hasNearbyPlayer(origin,-1));
        measure("emptyScreen",25000,()->grid.hasNearbyPlayer(probes[index[0]++ & 1023],-1)?1:0);
        // Sparse distribution, plus a heavily occupied center for busy-area checks.
        for(int n=0;n<128;n++) {
            int x=(n%16-8)*64+3, y=(n/16-4)*128+3;
            grid.enterSilently(object(new User(),20000+n,X+x,X+y));
        }
        grid.collectVisiblePlayers(origin,-1,users);
        check(users.size()==1);
        measure("oneScreenPlayer",20000,()->{grid.collectVisiblePlayers(origin,-1,users);return users.size();});
        int hits=0;
        for(var actor:probes) if(grid.hasNearbyPlayer(actor,-1)) hits++;
        measure("mixedScreenCheck",25000,()->grid.hasNearbyPlayer(probes[index[0]++ & 1023],-1)?1:0);
        grid.collectVisiblePlayers(origin,2048,users);
        check(users.size()==128);
        long hash=7;
        for(User pc:users) hash=hash*31+pc.getId();
        measure("widePlayers128",80,()->{grid.collectVisiblePlayers(origin,2048,users);return users.size();});
        for(int i=0;i<384;i++) {
            int x=(i%7-3)*7, y=((i/7)%7-3)*7;
            grid.enterSilently(object(new User(),30000+i,X+x,X+y));
        }
        grid.collectVisiblePlayers(origin,-1,users);
        int crowded=users.size();
        for(User pc:users) hash=hash*31+pc.getId();
        check(crowded>100);
        measure("busyScreen",3000,()->{grid.collectVisiblePlayers(origin,-1,users);return users.size();});
        measure("busyPresence",20000,()->grid.hasNearbyPlayer(origin,-1)?1:0);
        // Force a first arrival and a last departure every iteration, with no notification work.
        var walker=object(new User(),60000,X+197,X+196);
        grid.enterSilently(walker);
        int[] step={0};
        IntSupplier move=()-> {
            synchronized(walker) {
                int x=X+197+((++step[0]&1)<<3);
                grid.movePcSilently(walker,x,X+196,terrain);
                return walker.getX();
            }
        };
        measure("cellCrossingOnly",15000,move);
        measure("crossingAndRead",10000,()->{
            move.getAsInt();
            grid.collectVisiblePlayers(walker,-1,users);
            return users.size();
        });
        System.out.printf("PASS world cells=%d players=513 mixedHits=%d busyCount=%d orderedHash=%d%n",
            grid.getCellCount(),hits,crowded,hash);
    }
    public static void main(String[] args) {
        try {run();} catch(Throwable failure){failure.printStackTrace();System.exit(1);}
        System.exit(0);
    }
}
