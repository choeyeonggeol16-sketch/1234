package l1j.server.server.model;

import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import gnu.trove.map.hash.TLongObjectHashMap;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;

public final class CellLiveCheck {
    static Instrumentation inst;
    static CMap terrain;
    public static void premain(String args,Instrumentation agent) {inst=agent;}
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static Object get(Object o,String name) throws Exception {
        Field f=o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static <T extends CWorldObject> T place(LocalWorldMap m,T o,int id,int x,int y) {
        o.setId(id); o.SetPos(x,y,terrain);
        m.enterSilently(o);
        check(o.publishedTileOn(terrain)!=CWorldObject.NO_PUBLISHED_TILE);
        return o;
    }
    static int x(int i) { return 32736+8*(i%8); }
    static int y(int i) { return 32736+8*((i/8)%8); }
    static long spareBytes(LocalWorldMap m) throws Exception {
        int n=0;
        long total=0;
        for(Object stripe:(Object[])get(m,"_canonical")) {
            Object spare;
            try { spare=get(stripe,"spare"); }
            catch(NoSuchFieldException oldVersion) { continue; }
            if (spare==null) continue;
            n++;
            var refs=(Object[])get(spare,"_objects");
            check(refs.length<=8 && get(spare,"_denseSlots")==null && get(spare,"_players")==null
                && get(spare,"_moveBroadcastKey")==null && (int)get(spare,"_objectCount")==0
                && (int)get(spare,"_groundCount")==0 && (int)get(spare,"_playerCount")==0);
            for(Object v:refs) check(v==null);
            total+=inst.getObjectSize(spare)+inst.getObjectSize(refs);
        }
        check(n<=32);
        return total;
    }
    static void sparse() throws Exception {
        var m=new LocalWorldMap();
        var all=new ArrayList<CWorldObject>();
        for(int i=0;i<4096;i++) all.add(place(m,new CWorldObject(),i+1,32736+(i%64)*8,32736+(i/64)*8));
        check(m.getCellCount()==4096);
        long total=0;
        for(Object stripe:(Object[])get(m,"_canonical")) {
            for(Object bucket:((TLongObjectHashMap<?>)get(stripe,"cells")).values())
                total+=inst.getObjectSize(bucket)+inst.getObjectSize(get(bucket,"_objects"));
        }
        System.out.println("SIZE cells4096 bytes="+total);
        for(CWorldObject o:all) m.leaveSilently(o);
        check(m.getCellCount()==0);
        System.out.println("SIZE retiredBuckets bytes="+spareBytes(m));
    }
    static void moves() throws Exception {
        var m=new LocalWorldMap();
        var o=place(m,new CWorldObject(),1,x(0),y(0));
        var meter=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] runs=new long[5];
        for(int pass=-2;pass<5;pass++) {
            long start=meter.getCurrentThreadAllocatedBytes();
            for(int i=1;i<=64000;i++) {
                o.SetPos(x(i),y(i));
                m.relocateSilently(o);
            }
            if(pass>=0) runs[pass]=meter.getCurrentThreadAllocatedBytes()-start;
            check(m.getCellCount()==1);
        }
        Arrays.sort(runs);
        m.leaveSilently(o);
        check(m.getCellCount()==0);
        System.out.printf("ALLOC cellMoves bytes=%d samples=%s%n",runs[2],Arrays.toString(runs));
        spareBytes(m);
    }
    static void mixed() throws Exception {
        var m=new LocalWorldMap();
        var list=new ArrayList<CWorldObject>();
        var found=new ArrayList<CWorldObject>();
        var visible=new ArrayList<User>();
        var fast=new ArrayList<User>();
        var rng=new Random(748);
        int queries=0;
        long hash=19;
        for(int i=0;i<280;i++) {
            CWorldObject o=i<6?new User():i<12?new CItem():new CWorldObject();
            list.add(place(m,o,i+1,x(0),y(0)));
        }
        for(int i=0;i<4000;i++) {
            var o=list.get(rng.nextInt(list.size()));
            int cell=rng.nextInt(64);
            if (i%5==0) {
                m.leaveSilently(o);
                check(o.publishedTileOn(terrain)==CWorldObject.NO_PUBLISHED_TILE);
                o.SetPos(x(cell),y(cell));
                m.enterSilently(o);
            } else if(o instanceof User pc) {
                synchronized(pc){m.movePcSilently(pc,x(cell),y(cell),terrain);}
            } else {
                o.SetPos(x(cell),y(cell)); m.relocateSilently(o);
            }
            m.queryPoint(terrain,x(cell),y(cell),0,found);
            int expected=0;
            for(var obj:list) if(obj.getX()==x(cell)&&obj.getY()==y(cell)) {
                expected++;
                check(found.contains(obj));
            }
            check(expected==found.size());
            for(var item:found) hash=hash*31+item.getId();
            var origin=list.get(i%6);
            m.collectCanonicalMoveBroadcastPlayers(origin,visible);
            if(m.collectMoveBroadcastPlayers(origin,fast)) {
                check(new HashSet<>(fast).equals(new HashSet<>(visible)) && fast.size()==visible.size());
                queries++;
            }
            if(i%16==0) spareBytes(m);
        }
        check(queries>0);
        for(var obj:list) m.leaveSilently(obj);
        check(m.getCellCount()==0);
        spareBytes(m);
        System.out.printf("PASS 4000 mixed moves, dense shrink, exact tiles, movement snapshots=%d orderHash=%d%n",queries,hash);
    }
    static void concurrent() throws Exception {
        var m=new LocalWorldMap();
        var pool=Executors.newFixedThreadPool(4);
        var gate=new CyclicBarrier(4);
        List<Future<?>> tasks=new ArrayList<>();
        try {
            for(int lane=0;lane<4;lane++) {
                final int id=lane;
                tasks.add(pool.submit(()->{
                    var o=place(m,new CWorldObject(),id+1,x(id),y(id));
                    gate.await(5,TimeUnit.SECONDS);
                    for(int i=0;i<10000;i++) {
                        int cell=(id*11+i)%64;
                        o.SetPos(x(cell),y(cell)); m.relocateSilently(o);
                    }
                    gate.await(5,TimeUnit.SECONDS);
                    var found=new ArrayList<CWorldObject>();
                    m.queryPoint(terrain,o.getX(),o.getY(),0,found);
                    check(found.size()==1 && found.getFirst()==o);
                    gate.await(5,TimeUnit.SECONDS);
                    m.leaveSilently(o);
                    return null;
                }));
            }
            for(var f:tasks) f.get(30,TimeUnit.SECONDS);
        } finally { pool.shutdownNow(); }
        check(m.getCellCount()==0);
        spareBytes(m);
        System.out.println("PASS 4 concurrent movers, 40000 transitions, empty membership and no stale references");
    }
    public static void main(String[] args) throws Exception {
        terrain=CWorldMap.getInstance().getMap((short)0);
        sparse(); moves(); mixed(); concurrent();
    }
}
