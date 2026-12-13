package l1j.server.server.model;

import java.lang.management.ManagementFactory;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiPredicate;
import gnu.trove.map.hash.TLongObjectHashMap;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.map.*;
import l1j.server.server.model.world.trap.CWorldTrap;
import l1j.server.server.templates.CNPCClassConst;

/** Compare real world queries to the canonical array order under dense ground piles. */
public final class DenseWorldCheck {
    static final boolean UPDATED = Boolean.getBoolean("rkern.world");
    static final int X = 32768, Y = 32768;
    static final CMap MAP = CWorldMap.getInstance().getMap((short)0);
    static final int FAMILY = 7;
    static int serial = 420000;
    static volatile long sink;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static final class Armed extends CWorldTrap {
        Armed() { super(1,new CLocation(X,Y,MAP)); }
        @Override public boolean isTriggerable() { return true; }
    }
    static final class CountItem extends CItem {
        static int mapReads;
        @Override public CMap getMap() { mapReads++; return super.getMap(); }
    }
    static CNPCClassConst template(int family) {
        var t=new CNPCClassConst();
        t.set_npcId(45391); t.set_level(10); t.set_hp(90);
        t.set_name("Near"); t.set_nameid("Near"); t.setImpl("CMonster");
        t.set_family(family); t.set_agrofamily(1);
        return t;
    }
    static <T extends CWorldObject> T at(T obj,int id) {
        obj.setId(id); obj.SetPos(X,Y,MAP);
        return obj;
    }
    static Object get(Object o,String name) throws Exception {
        Field f=o.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(o);
    }
    static final class Scene {
        final LocalWorldMap grid=new LocalWorldMap();
        final CNPC source=at(new CMonster(template(FAMILY)),++serial);
        final ArrayList<CWorldObject> slots=new ArrayList<>();
        <T extends CWorldObject> T add(T obj) {
            at(obj,++serial);
            slots.add(obj); grid.enterSilently(obj);
            return obj;
        }
        void remove(int index) {
            var obj=slots.get(index);
            var last=slots.removeLast();
            if (index < slots.size()) slots.set(index,last);
            grid.leaveSilently(obj);
        }
        void replace(int index,CWorldObject next) {
            var previous=slots.get(index);
            at(next,previous.getId());
            CWorld.getInstance().storeObject(next);
            grid.enterSilently(next);
            grid.leaveSilently(previous); // late retirement must not clear the new occupant
            slots.set(index,next);
            verifyMask();
            grid.leaveSilently(next);
            CWorld.getInstance().removeObject(next);
            var tail=slots.removeLast();
            if (index < slots.size()) slots.set(index,tail);
        }
        List<CWorldObject> sight(int dx, int radius) throws Exception {
            var m=LocalWorldMap.class.getDeclaredMethod("collectSightCandidates",long.class,
                    long.class,int.class,boolean.class,boolean.class,ArrayList.class);
            m.setAccessible(true);
            var result=new ArrayList<CWorldObject>();
            m.invoke(grid,LocalWorldMap.packPosition(0,X+dx,Y),
                    LocalWorldMap.packPosition(0,X+dx+1,Y),radius,false,true,result);
            return result;
        }
        void verifyMask() {
            if (!UPDATED || slots.isEmpty()) return;
            try {
                int found=0;
                for (Object stripe:(Object[])get(grid,"_canonical")) {
                    for (Object cell:((TLongObjectHashMap<?>)get(stripe,"cells")).values()) {
                        found++;
                        var mask=(long[])get(cell,"_nonGroundSlots");
                        var dense=(int[])get(cell,"_denseSlots");
                        check((mask==null)==(dense==null));
                        check(slots.size()==(int)get(cell,"_objectCount"));
                        if (mask==null) { check(slots.size()<128); continue; }
                        check(slots.size()>=96 && mask.length*64==dense.length/2);
                        var expected=new BitSet();
                        for(int i=0;i<slots.size();i++) if(nonGround(slots.get(i))) expected.set(i);
                        check(BitSet.valueOf(mask).equals(expected));
                    }
                }
                check(found==1);
            } catch(Exception e) { throw new AssertionError(e); }
        }
        void verify() throws Exception {
            verifyMask();
            check(grid.queryNearby(source,0).equals(slots));
            var characters=slots.stream().filter(CCreature.class::isInstance).toList();
            var actual=new ArrayList<CCreature>();
            grid.visitNearbyCharacters(source,0,actual,(l,c)->{ l.add(c); return false; });
            check(actual.equals(characters));
            actual.clear();
            grid.visitNearbyCharacters(source,0,actual,(l,c)->{ l.add(c); return l.size()==3; });
            check(actual.equals(characters.subList(0,Math.min(3,characters.size()))));
            for(boolean guardians:new boolean[]{false,true}) {
                var expected=slots.stream().filter(c->(c instanceof CMonster || (guardians && c instanceof CGuardian))
                        && ((CNPC)c).getNpcTemplate().get_family()==FAMILY).toList();
                var nearby=grid.borrowClanHelpers(source,0,FAMILY,guardians);
                try { check(nearby.equals(expected)); } finally { grid.releaseNearby(nearby); }
            }
            var expectedTrap=slots.stream().filter(c->c instanceof Armed t && t.isEnable())
                    .min((a,b)->Integer.compareUnsigned(a.getId(),b.getId())).orElse(null);
            check(grid.findArmedTrapAt(MAP,X,Y)==expectedTrap);
            check(sight(0,9).equals(slots.stream().filter(DenseWorldCheck::nonGround).toList()));
            check(sight(7,7).equals(slots.stream().filter(c->!(c instanceof CGroundInventory)).toList()));
        }
    }
    static boolean nonGround(CWorldObject o) { return !(o instanceof CItem || o instanceof CGroundInventory); }
    static void mutations() throws Exception {
        var s=new Scene();
        var first=s.add(new Armed());
        s.add(new CGroundInventory(1,X,Y,MAP));
        s.add(new CMonster(template(FAMILY)));
        s.add(new CGuardian(template(FAMILY)));
        s.add(new CMonster(template(4)));
        s.add(new Armed());
        s.add(new CWorldObject());
        for (int i=s.slots.size();i<2097;i++) {
            if ((i&63)==63 || (i&63)==0) s.add(new CCreature()); else s.add(new CItem());
            if (i==126 || i==127 || i==128 || i==255 || i==1024) s.verify();
        }
        first.disableTrap();
        s.verify();
        s.replace(60,new CCreature());
        s.replace(63,new CItem());
        s.verify();
        var random=new Random(7919);
        while (!s.slots.isEmpty()) {
            s.remove(random.nextInt(s.slots.size()));
            int n=s.slots.size();
            if (n==0 || n%199==0 || n==128 || n==96 || n==95) s.verify();
        }
        check(s.grid.getCellCount()==0);
        System.out.println("PASS mask growth, swap-delete, replacement, stale leave, retraction, trap, family and ground boundary order");
    }
    static void pagination() throws Exception {
        var s=new Scene();
        var first=s.add(new CCreature());
        for(int i=1;i<1025;i++) s.add(new CItem());
        var second=s.add(new CCreature());
        var found=new ArrayList<CCreature>();
        s.grid.visitNearbyCharacters(s.source,0,found,(list,c)->{
            list.add(c);
            if (c==first) {
                s.add(new CCreature());
                var inner=s.grid.borrowNearby(c,0,5);
                try { check(inner.size()==5); } finally { s.grid.releaseNearby(inner); }
            }
            return false;
        });
        check(found.equals(List.of(first,second)));
        found.clear();
        s.grid.visitNearbyCharacters(s.source,0,found,(list,c)->{
            list.add(c);
            if (c==first) while (s.slots.size()>95) s.remove(s.slots.size()-1);
            return false;
        });
        check(found.equals(List.of(first)));
        s.verify();
        System.out.println("PASS 64-slot visitor pages, nested callback, appended entries excluded and shrink during callback");
    }
    static void concurrent() throws Exception {
        var s=new Scene();
        var stationary=s.add(new CCreature());
        for(int i=0;i<1024;i++) s.add(new CItem());
        var mover=s.add(new CCreature());
        var gate=new CyclicBarrier(3);
        try(var pool=Executors.newFixedThreadPool(3)) {
            var jobs=new ArrayList<Future<?>>();
            for(int i=0;i<2;i++) jobs.add(pool.submit(()->{
                gate.await(10,TimeUnit.SECONDS);
                var list=new ArrayList<CCreature>();
                for (int j=0;j<3000;j++) {
                    list.clear();
                    s.grid.visitNearbyCharacters(s.source,0,list,(l,c)->{l.add(c); return false;});
                    check(list.size()>=1 && list.getFirst()==stationary && list.size()<=2);
                    if(list.size()==2) check(list.getLast()==mover);
                }
                return null;
            }));
            jobs.add(pool.submit(()->{
                gate.await(10,TimeUnit.SECONDS);
                for(int j=0;j<6000;j++) {
                    mover.SetPos(X+(j%2==0 ? 8 : 0),Y);
                    s.grid.relocateSilently(mover);
                }
                return null;
            }));
            for(var job:jobs) job.get(30,TimeUnit.SECONDS);
        }
        s.verify();
        System.out.println("PASS two concurrent readers, 6000 cross-cell movements and final canonical order");
    }
    static final class Meter {
        int hits;
        static final BiPredicate<Meter,CCreature> RECORD=(m,c)->{m.hits++; return false;};
    }
    static Scene sample(int size,boolean count) {
        var s=new Scene();
        for(int i=0;i<size;i++) {
            if (i%64==63) s.add(new CMonster(template(FAMILY)));
            else if (count) s.add(new CountItem());
            else s.add(new CItem());
        }
        return s;
    }
    static void countGround(int size) {
        var s=sample(size,true);
        CountItem.mapReads=0;
        var helpers=s.grid.borrowClanHelpers(s.source,0,FAMILY,false);
        try { check(helpers.size()==size/64); } finally { s.grid.releaseNearby(helpers); }
        int reads=CountItem.mapReads;
        check(reads==(UPDATED?0:size-size/64));
        System.out.printf("OBSERVATION dense size=%d familyGroundMapReads=%d%n",size,reads);
    }
    static void measure(int size) {
        // Use actual ground items, with no counter on the baseline hot path.
        var s=sample(size,false);
        var meter=new Meter();
        var bean=ManagementFactory.getThreadMXBean();
        check(bean.isCurrentThreadCpuTimeSupported() && bean.isThreadCpuTimeEnabled());
        for (int op=0;op<3;op++) {
            int reps=Math.max(4000,4000000/size);
            var ns=new long[5];
            for(int pass=-4;pass<ns.length;pass++) {
                meter.hits=0;
                long start=bean.getCurrentThreadCpuTime();
                for(int i=0;i<reps;i++) {
                    if(op==0) s.grid.visitNearbyCharacters(s.source,0,meter,Meter.RECORD);
                    else if(op==1) {
                        var list=s.grid.borrowClanHelpers(s.source,0,FAMILY,false);
                        try { meter.hits+=list.size(); } finally { s.grid.releaseNearby(list); }
                    } else if(s.grid.findArmedTrapAt(MAP,X,Y)!=null) meter.hits++;
                }
                long elapsed=bean.getCurrentThreadCpuTime()-start;
                check(meter.hits==(op==2?0:reps*size/64));
                sink=meter.hits;
                if(pass>=0) ns[pass]=elapsed/reps;
            }
            Arrays.sort(ns);
            System.out.printf("OBSERVATION dense size=%d type=%s cpuNsPerScan=%d%n",size,
                    List.of("characters","family","trap").get(op),ns[2]);
        }
    }
    public static void main(String[] args) {
        try {
            mutations(); pagination(); concurrent();
            measure(128); measure(1024); measure(4096);
            countGround(128); countGround(1024); countGround(4096);
            System.out.println("PASS dense mixed queries in 128, 1024 and 4096 slot cells");
        } catch(Throwable failure) {failure.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
