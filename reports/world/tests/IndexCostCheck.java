package l1j.server.server.model;

import java.util.*;
import java.util.concurrent.locks.StampedLock;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;

/** Count actual lock acquisitions separately from all timing runs. */
public final class IndexCostCheck {
    static final boolean updated = Boolean.getBoolean("rkern.world");
    static final int X = 32768;
    static final class Meter extends StampedLock {
        long reads, writes, optimistic;
        @Override public long readLock(){ reads++; return super.readLock(); }
        @Override public long writeLock(){ writes++; return super.writeLock(); }
        @Override public long tryOptimisticRead(){ optimistic++; return super.tryOptimisticRead(); }
    }
    static Object get(Object target,String name) throws Exception {
        var f=target.getClass().getDeclaredField(name); f.setAccessible(true);
        return f.get(target);
    }
    static List<Meter> meters(Object owner,String name) throws Exception {
        var result = new ArrayList<Meter>();
        for (Object stripe : (Object[])get(owner,name)) {
            var f = stripe.getClass().getDeclaredField("lock"); f.setAccessible(true);
            var meter=new Meter();
            f.set(stripe,meter);
            result.add(meter);
        }
        return result;
    }
    static List<Meter> cells, index;
    static void check(boolean ok){ if (!ok) throw new AssertionError(); }
    static void reset(){
        for (var set:List.of(cells,index))
            for (Meter m:set) m.reads=m.writes=m.optimistic=0;
    }
    static long reads(List<Meter> list){return list.stream().mapToLong(m->m.reads).sum();}
    static void record(String type) {
        System.out.printf("OBSERVATION lock %s cellReads=%d indexReads=%d optimistic=%d cellWrites=%d indexWrites=%d%n",
                type,reads(cells),reads(index),index.stream().mapToLong(m->m.optimistic).sum(),
                cells.stream().mapToLong(m->m.writes).sum(),index.stream().mapToLong(m->m.writes).sum());
    }
    static void run() throws Exception {
        CMap map=CWorldMap.getInstance().getMap((short)0);
        var grid=new LocalWorldMap();
        cells=meters(grid,"_canonical");
        index=updated?meters(get(grid,"playerDensity"),"stripes"):List.of();
        // A full, NPC/object-occupied world, no players yet.
        CWorldObject center=null;
        for(int i=0;i<16384;i++) {
            var o=new CWorldObject();
            o.setId(i+1);
            o.SetPos(X+4+(i%128-64)*8,X+4+(i/128-64)*8,map);
            grid.enterSilently(o);
            if(i==64*128+64) center=o;
        }
        var list=new ArrayList<User>();
        reset();
        check(!grid.hasNearbyPlayer(center,-1));
        record("emptyPresence");
        check(updated?reads(cells)==1 && reads(index)<=14:reads(cells)==49);
        reset();
        grid.collectVisiblePlayers(center,-1,list);
        record("emptyList");
        check(list.isEmpty() && reads(cells)==(updated?0:49));
        User first=null;
        for(int i=0;i<128;i++) {
            User pc=new User();
            pc.setId(50000+i);
            pc.SetPos(X+4+(i%16-8)*64,X+4+(i/16-4)*128,map);
            grid.enterSilently(pc);
            if (i==64+8) first=pc;
        }
        reset();
        grid.collectVisiblePlayers(center,-1,list);
        record("onePlayer");
        check(list.size()==1 && list.getFirst()==first);
        check(updated?reads(cells)<7:reads(cells)==49);
        reset();
        grid.collectVisiblePlayers(center,2048,list);
        record("wholeRegion");
        check(list.size()==128 && (updated?reads(cells)==128:reads(cells)>=16384));
        reset();
        synchronized(first){grid.movePcSilently(first,X+12,X+4,map);}
        record("cellCrossing");
        check(cells.stream().mapToLong(m->m.writes).sum()>0);
        check(index.stream().mapToLong(m->m.writes).sum()==(updated?2:0));
        System.out.println("PASS measured actual cell and density locks, 16384 populated cells, 128 separate player cells");
    }
    public static void main(String[] args) {
        try {run();} catch (Throwable t) {t.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
