package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.shared.CObjectHash;

/** Exercise the real cell collector, with an empty runtime map and no sockets. */
public final class DedupWorldCheck {
    static final boolean UPDATED = Boolean.getBoolean("rkern.world");
    static final int X = 32768;
    static CMap terrain;
    static volatile int sink;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static <T extends CWorldObject> T at(LocalWorldMap grid,T obj,int id,int x) {
        obj.setId(id);
        obj.SetPos(x,X,terrain);
        if (grid!=null) grid.enterSilently(obj);
        return obj;
    }
    static final class Hook extends CWorldObject {
        Runnable callback;
        @Override public int getId() {
            Runnable cb = callback;
            if (cb != null) { callback = null; cb.run(); }
            return super.getId();
        }
    }
    static final class MoveHook extends User {
        Runnable callback;
        @Override public int getId() {
            Runnable cb = callback;
            if (cb != null) { callback = null; cb.run(); }
            return super.getId();
        }
    }

    static void identity() {
        var grid = new LocalWorldMap();
        var old = at(grid,new CWorldObject(),Integer.MAX_VALUE,X);
        var zero = at(grid,new CWorldObject(),0,X);
        var zero2 = at(grid,new CWorldObject(),0,X+8);
        var negative = at(grid,new CWorldObject(),-1,X);
        var negative2 = at(grid,new CWorldObject(),-1,X+8);
        var current = at(grid,new CWorldObject(),Integer.MAX_VALUE,X+8);
        var tail = at(grid,new CWorldObject(),645,X+8);
        var entries = new ArrayList<CWorldObject>();
        var origin = at(null,new CWorldObject(),1234,X);
        grid.queryNearby(origin,8,entries);
        check(entries.equals(List.of(old,zero,negative,zero2,negative2,tail)));
        // Simulate a retired identity still present in an earlier cell snapshot.
        old.publishClusterPosition(LocalWorldMap.NO_POSITION,null);
        List<CWorldObject> expected = List.of(current,zero,negative,zero2,negative2,tail);
        for (int limit : new int[]{1,2,5,6,7,511,512,513,2048,2049,Integer.MAX_VALUE-1,Integer.MAX_VALUE}) {
            grid.queryNearby(origin,8,limit,entries);
            check(entries.equals(expected.subList(0,Math.min(limit,6))));
        }
        System.out.println("PASS first order, retired ID replacement, nonpositive identities and prefix limits");
    }

    static void nested() {
        var grid = new LocalWorldMap();
        var head = at(grid,new CWorldObject(),1,X);
        var hook = at(grid,new Hook(),2,X);
        at(grid,new CWorldObject(),1,X+8);
        var entries = new ArrayList<CWorldObject>();
        var nested = new ArrayList<CWorldObject>();
        hook.callback = () -> grid.queryPoint(terrain,X,X,8,nested);
        grid.queryPoint(terrain,X,X,8,entries);
        check(entries.equals(List.of(head,hook)) && nested.equals(entries));
        hook.callback = () -> { throw new IllegalArgumentException("test"); };
        try { grid.queryPoint(terrain,X,X,8,entries); throw new AssertionError(); }
        catch (IllegalArgumentException expected) { check("test".equals(expected.getMessage())); }
        for (int i=0;i<131080;i++) {
            grid.queryPoint(terrain,X,X,8,entries);
            check(entries.size()==2 && entries.get(0)==head && entries.get(1)==hook);
        }
        System.out.println("PASS nested collector, exception cleanup and 131080 scans through two stamp wraps");
    }

    static void collision() {
        var grid = new LocalWorldMap();
        var unique = new ArrayList<CWorldObject>();
        int id=0;
        for(int i=0;i<2051;i++) {
            if(i<16) {
                do { ++id; } while ((CObjectHash.mix32(id)&4095)!=4095);
            } else ++id;
            unique.add(at(grid,new CWorldObject(),id,X));
            if(i==15 || i==511 || i==512 || i==1023 || i==2047 || i==2048 || i==2050) {
                var out = new ArrayList<CWorldObject>();
                grid.queryPoint(terrain,X,X,8,out);
                check(unique.equals(out));
            }
        }
        at(grid,new CWorldObject(),unique.get(0).getId(),X+8);
        var out = new ArrayList<CWorldObject>();
        grid.queryPoint(terrain,X,X,8,out);
        check(out.equals(unique));
        System.out.println("PASS wraparound collisions, 512/1024/2048 boundaries and oversized duplicate fallback");
    }

    static void movement() {
        var grid = new LocalWorldMap();
        var origin = at(grid,new User(),9000,X);
        var a = at(grid,new User(),72,X);
        var b = at(grid,new MoveHook(),73,X);
        var out = new ArrayList<User>();
        var nested = new ArrayList<User>();
        check(grid.collectMoveBroadcastPlayers(origin,out) && out.equals(List.of(a,b)));
        if (UPDATED) {
            b.callback = () -> {
                if (!grid.collectMoveBroadcastPlayers(origin,nested))
                    grid.collectCanonicalMoveBroadcastPlayers(origin,nested);
            };
            check(grid.collectMoveBroadcastPlayers(origin,out) && nested.equals(List.of(a,b)) && out.equals(nested));
            System.out.println("OBSERVATION nestedMovement=preserved");
        }
        var duplicate = at(grid,new User(),72,X+8);
        check(!grid.collectMoveBroadcastPlayers(origin,out) && out.isEmpty());
        grid.collectCanonicalMoveBroadcastPlayers(origin,out);
        check(out.equals(List.of(a,b)));
        grid.leaveSilently(duplicate);
        check(grid.collectMoveBroadcastPlayers(origin,out) && out.equals(List.of(a,b)));
        System.out.println("PASS movement ordered recipients, duplicate fallback and cleanup");
    }

    interface Query { int scan(); }
    static void measure(String name, int n, int iterations, Query query) {
        var meter = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if(!meter.isThreadAllocatedMemoryEnabled()) meter.setThreadAllocatedMemoryEnabled(true);
        if(!meter.isThreadCpuTimeEnabled()) meter.setThreadCpuTimeEnabled(true);
        long[] bytes = new long[5], nanos = new long[5];
        for(int pass=-3;pass<5;pass++) {
            int total=0;
            long start=meter.getCurrentThreadAllocatedBytes(), cpu=meter.getCurrentThreadCpuTime();
            for(int i=0;i<iterations;i++) total+=query.scan();
            cpu=meter.getCurrentThreadCpuTime()-cpu;
            long alloc=meter.getCurrentThreadAllocatedBytes()-start;
            sink=total;
            check(total==n*iterations);
            if(pass>=0) { bytes[pass]=alloc; nanos[pass]=cpu; }
        }
        Arrays.sort(bytes);
        Arrays.sort(nanos);
        System.out.printf("OBSERVATION %s entries=%d iterations=%d bytesPerScan=%d cpuNsPerScan=%d%n",
                name,n,iterations,bytes[2]/iterations,nanos[2]/iterations);
    }

    static void load() {
        var grid = new LocalWorldMap();
        var origin = at(grid,new User(),700000,X);
        var objects = new ArrayList<CWorldObject>(1600);
        var players = new ArrayList<User>(600);
        // Same cell, different tiles. All scans use the true spatial filter.
        for(int i=0;i<1536;i++) {
            CWorldObject o = switch(i%4) {
                case 0 -> new User();
                case 1 -> new CItem();
                default -> new CWorldObject();
            };
            at(grid,o,110000+i,X+(i<512?0:8));
        }
        var few = at(grid,new User(),800000,X-24);
        for(int i=0;i<8;i++) at(grid,new User(),810000+i,X-24);
        measure("mixed512",512,1300,()->{ grid.queryNearby(origin,0,objects);return objects.size(); });
        measure("mixed1536",1536,600,()->{ grid.queryNearby(origin,10,objects);return objects.size(); });
        measure("limited",32,13000,()->{ grid.queryNearby(origin,10,32,objects);return objects.size(); });
        measure("smallAfterCrowd",8,52000,()->{ grid.queryNearby(few,0,objects);return objects.size(); });
        measure("moveCrowd",384,1200,()->grid.collectMoveBroadcastPlayers(origin,players)?players.size():-1);
        measure("moveSparse",8,13000,()->grid.collectMoveBroadcastPlayers(few,players)?players.size():-1);
    }
    public static void main(String[] args) {
        try {
            terrain=CWorldMap.getInstance().getMap((short)0);
            identity(); nested(); collision(); movement(); load();
        } catch(Throwable e) { e.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
