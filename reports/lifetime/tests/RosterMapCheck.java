import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CSmallIntMap;

public final class RosterMapCheck {
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static final boolean old=Boolean.getBoolean("rkern.baseline");
    static void randomOps(int capacity) {
        var m=new CSmallIntMap<String>(capacity);
        var expected=new HashMap<Integer,String>();
        var rng=new Random(9123+capacity);
        for(int n=0;n<20000;n++) {
            int k=rng.nextInt(24)-12;
            String v="K"+k;
            var prev=expected.get(k);
            switch(rng.nextInt(16)) {
                case 0 -> { m.clear(); expected.clear(); }
                case 1,2 -> check(m.remove(k)==expected.remove(k));
                case 3 -> check(!m.remove(k,new String(v)));
                case 4 -> check(m.remove((Object)k,new String(v))==expected.remove(k,v));
                case 5 -> check(m.remove(k,prev)==(expected.remove(k)!=null));
                case 6 -> { if(prev!=null)check(m.put(k,prev)==prev); }
                default -> check(m.put(k,v)==expected.put(k,v));
            }
            check(m.equals(expected) && expected.equals(m) && m.size()==expected.size());
            var values=m.values().toArray();
            check(values.length==expected.size());
            check(new HashSet<>(Arrays.asList(values)).equals(new HashSet<>(expected.values())));
        }
    }
    static void snapshot(int capacity,int action) throws Exception {
        var map=new CSmallIntMap<String>(capacity);
        for(int i=0;i<4;i++)map.put(i,"K"+i);
        var vs=map.values().iterator();
        var es=map.entrySet().iterator();
        var start=new CountDownLatch(1);
        try(var worker=Executors.newSingleThreadExecutor()) {
            var task=worker.submit(()->{
                start.await();
                switch(action) {
                    case 0 -> map.remove(0);
                    case 1 -> map.put(0,"changed");
                    case 2 -> map.clear();
                    case 3 -> map.put(4,"extra");
                    case 4 -> { for(int i=3;i>=0;i--)map.remove(i); map.put(99,"other"); }
                }
                return null;
            });
            start.countDown();
            task.get();
        }
        var seen=new ArrayList<String>();
        var pairs=new LinkedHashMap<Integer,String>();
        vs.forEachRemaining(seen::add);
        es.forEachRemaining(e->check(pairs.put(e.getKey(),e.getValue())==null));
        if(!old) {
            check(seen.equals(List.of("K0","K1","K2","K3")));
            check(pairs.equals(Map.of(0,"K0",1,"K1",2,"K2",3,"K3")));
        } else if(action==2) check(seen.isEmpty() && pairs.isEmpty());
        if(capacity==0 && action==2)System.out.println("OBSERVATION iterationAfterClear="+seen.size()+" entriesAfterClear="+pairs.size());
        try { vs.next(); throw new AssertionError(); } catch(NoSuchElementException expected) {}
        try { es.next(); throw new AssertionError(); } catch(NoSuchElementException expected) {}
    }
    static void race() throws Exception {
        var m=new CSmallIntMap<String>();
        var gate=new CountDownLatch(1);
        try(var pool=Executors.newFixedThreadPool(4)) {
            var tasks=new ArrayList<Future<?>>();
            for(int i=0;i<4;i++) {
                int id=i;
                tasks.add(pool.submit(()->{
                    gate.await();
                    for(int j=0;j<20000;j++) {
                        if(id==0) {
                            int k=j%12;
                            if(j%53==0)m.clear();
                            else if(j%5==0)m.remove(k);
                            else m.put(k,"K"+k);
                        } else {
                            var keys=new HashSet<Integer>();
                            for(var e:m.entrySet())check(keys.add(e.getKey()) && e.getValue().equals("K"+e.getKey()));
                            var vals=new HashSet<String>();
                            for(var v:m.values())check(v!=null && vals.add(v));
                        }
                    }
                    return null;
                }));
            }
            gate.countDown();
            for(var f:tasks) f.get(30,TimeUnit.SECONDS);
        }
    }
    public static void main(String[] args) throws Exception {
        for(int n:new int[]{0,1,2,4,8,16}) {
            randomOps(n);
            for(int j=0;j<5;j++) snapshot(n,j);
        }
        if(!old) {
            race();
            System.out.println("OBSERVATION 1 writer and 3 snapshot readers, 20000 rounds each");
        }
        System.out.println("PASS 120000 map operations vs HashMap, 30 controlled iterator mutations");
    }
}
