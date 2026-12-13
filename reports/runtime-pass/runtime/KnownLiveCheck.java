import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CKnownObjectContainer;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.User;
import l1j.server.server.shared.CObjectHash;

public final class KnownLiveCheck {
    static Instrumentation inst;
    public static void premain(String args, Instrumentation agent) { inst = agent; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static final class EqualObjects extends CWorldObject {
        public int hashCode() { return 1; }
        public boolean equals(Object other) { return other instanceof EqualObjects; }
    }

    // Simple reference implementation: rebuild the affected probe chain by
    // deleting and reinserting each entry. Derive order in the same JVM since
    // another JVM can legitimately assign different identity hash codes.
    static final class Model {
        final CKnownObjectContainer live = new CKnownObjectContainer();
        final ArrayList<User> players = new ArrayList<>();
        CWorldObject[] slots = new CWorldObject[16];
        int count;
        int position(CWorldObject o) {
            int mask=slots.length-1;
            int i=CObjectHash.mix32(System.identityHashCode(o)) & mask;
            while(slots[i]!=null && slots[i]!=o) i=(i+1)&mask;
            return i;
        }
        void resize(int length) {
            var old=slots;
            slots=new CWorldObject[length];
            for (var o:old) if(o!=null) slots[position(o)]=o;
        }
        void update(CWorldObject obj,boolean add) {
            int pos=position(obj);
            boolean present=slots[pos]!=null;
            check(live.contains(obj)==present);
            check((add?live.add(obj):live.remove(obj))==(present!=add));
            if (present!=add) {
                if (add) {
                    if (++count*3 >= slots.length*2) resize(slots.length*2);
                    slots[position(obj)]=obj;
                    if (obj instanceof User pc) players.add(pc);
                } else {
                    slots[pos]=null;
                    if (obj instanceof User pc) {
                        int idx=0;
                        while(players.get(idx)!=pc) idx++;
                        players.set(idx,players.getLast());
                        players.removeLast();
                    }
                    for(int i=(pos+1)%slots.length;slots[i]!=null;i=(i+1)%slots.length) {
                        var old=slots[i];
                        slots[i]=null;
                        slots[position(old)]=old;
                    }
                    if (--count==0) resize(16);
                    else if(slots.length>64 && count<slots.length/8) resize(slots.length/2);
                }
            }
            check(live.contains(obj)==add && live.size()==count && live.playerSize()==players.size());
            var objects=live.objectsSnapshot();
            var pcs=live.playersSnapshot();
            check(live.objectsSnapshot()==objects && live.playersSnapshot()==pcs);
            check(objects.length==count && pcs.length==players.size());
            int k=0;
            for(var value:slots) if (value!=null) check(objects[k++]==value);
            for(int i=0;i<pcs.length;i++) check(pcs[i]==players.get(i));
        }
    }

    static void collisions() {
        Model model=new Model();
        var collisions=new CWorldObject[10];
        for (int i=0;i<collisions.length;) {
            var obj=new EqualObjects();
            if ((CObjectHash.mix32(System.identityHashCode(obj))&15)==15) {
                collisions[i++]=obj;
                model.update(obj,true);
            }
        }
        for (int n=0;n<10;n++) model.update(collisions[n*3%10],false);
        check(model.live.size()==0);
    }

    static void orderAndViews(CWorldObject[] pool) {
        var model=new Model();
        var live=model.live;
        check(!live.add(null) && !live.contains(null) && !live.remove(null));
        for (var obj:pool) model.update(obj,true);
        var rng=new Random(8097);
        for (int n=0;n<20000;n++) {
            var value=pool[rng.nextInt(pool.length)];
            value.setId(n%12);
            model.update(value,rng.nextBoolean());
        }
        for (var obj:pool) model.update(obj,false);
        check(live.size()==0);
        for (int i=0;i<40;i++) model.update(pool[i],true);
        var old=live.objectsSnapshot();
        var saved=old.clone();
        var oldPCs=live.playersSnapshot();
        var savedPCs=oldPCs.clone();
        var scan=live.borrowObjects();
        var pcs=live.borrowPlayers();
        var iter=live.objectsView().iterator();
        check(iter.next()==old[0]);
        iter.remove();
        check(!live.contains(old[0]));
        live.playersView().clear();
        check(live.playerSize()==0);
        var nested=live.borrowObjects();
        check(nested.size()==live.size());
        try { CKnownObjectContainer.releaseObjects(scan); throw new AssertionError(); }
        catch (IllegalStateException expected) {}
        CKnownObjectContainer.releaseObjects(nested);
        live.close();
        check(!live.add(pool[0]) && live.size()==0 && live.objectsSnapshot().length==0);
        for(int i=1;i<saved.length;i++) check(iter.next()==saved[i]);
        check(!iter.hasNext() && scan.size()==old.length && pcs.size()==oldPCs.length);
        for(int i=0;i<old.length;i++) check(old[i]==saved[i] && old[i]==scan.get(i));
        for(int i=0;i<oldPCs.length;i++) check(oldPCs[i]==savedPCs[i] && oldPCs[i]==pcs.get(i));
        CKnownObjectContainer.releasePlayers(pcs);
        CKnownObjectContainer.releaseObjects(scan);
        check(pcs.isEmpty() && scan.isEmpty());
        check(!CKnownObjectContainer.CLOSED.add(pool[0]));
        System.out.println("PASS wraparound collisions, identity, 20000 random edits with ordered snapshots, shrink, nested scans, views, close");
    }

    static void race(CWorldObject[] pool) throws Exception {
        var live=new CKnownObjectContainer();
        try (var es=Executors.newFixedThreadPool(4)) {
            var jobs=new ArrayList<Future<?>>();
            var barrier=new CyclicBarrier(4);
            for (int id=0;id<4;id++) {
                int k=id;
                jobs.add(es.submit(()->{
                    barrier.await();
                    for(int round=0;round<100;round++) {
                        for (int i=k;i<128;i+=4) check(live.add(pool[i]));
                        var snapshot=live.borrowObjects();
                        var seen=Collections.newSetFromMap(new IdentityHashMap<>());
                        try {
                            for(var obj:snapshot) check(obj!=null && seen.add(obj));
                            for(int i=k;i<128;i+=4) check(seen.contains(pool[i]));
                        } finally { CKnownObjectContainer.releaseObjects(snapshot); }
                        for(int i=k;i<128;i+=4) check(live.remove(pool[i]));
                    }
                    return null;
                }));
            }
            for(var job:jobs) job.get(20,TimeUnit.SECONDS);
        }
        check(live.size()==0 && live.playerSize()==0 && live.playersSnapshot().length==0);
        System.out.println("PASS 4 writers, 12800 adds and removals, 400 concurrent stable scans");
    }

    // Count only the index and nonempty arrays it owns, excluding actors,
    // shared empty snapshots, view wrappers and thread-local scratch.
    static void size(String label,int n,int users,CWorldObject[] pool) throws Exception {
        var live=new CKnownObjectContainer();
        for(int i=0;i<n;i++) check(live.add(pool[i<users ? i : i+32]));
        check(live.playerSize()==users);
        long bytes=inst.getObjectSize(live);
        int arrays=0;
        for (Field f:CKnownObjectContainer.class.getDeclaredFields()) {
            if(Modifier.isStatic(f.getModifiers()) || !f.getType().isArray()) continue;
            f.setAccessible(true);
            Object value=f.get(live);
            if (value!=null && Array.getLength(value)>0) {
                bytes+=inst.getObjectSize(value);
                arrays++;
            }
            if(value!=null && value instanceof Object[] refs && n==0) check(refs.length==0);
        }
        System.out.printf("SIZE %s bytes=%d arrays=%d total=%d players=%d%n",label,bytes,arrays,n,users);
    }

    static void cycle(CKnownObjectContainer live,CWorldObject[] pool) {
        for(int i=0;i<160;i++) check(live.add(pool[i]));
        for(int i=0;i<160;i++) check(live.remove(pool[i]));
    }
    static void alloc(CWorldObject[] pool) {
        var bean=ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples=new long[5];
        var live=new CKnownObjectContainer();
        for(int t=-3;t<5;t++) {
            long start=bean.getCurrentThreadAllocatedBytes();
            for(int i=0;i<500;i++) cycle(live,pool);
            if(t>=0) samples[t]=bean.getCurrentThreadAllocatedBytes()-start;
        }
        Arrays.sort(samples);
        System.out.printf("ALLOC knownCycles bytes=%d rounds=500 total=160 users=32%n",samples[2]);
    }

static void checkSingleton() {
        var live=new CKnownObjectContainer();
        var p = new User();
        var o = new EqualObjects();
        for(int k=0;k<2;k++){
            CWorldObject first=k==0?p:o;
            CWorldObject next=k==0?o:p;
            for(int step=0;step<1000;step++) {
                check(live.add(first) && !live.add(first) && !live.remove(next));
                var old=live.objectsSnapshot();
                var players=live.playersSnapshot();
                var a=live.borrowObjects();
                var b=live.borrowPlayers();
                try {
                    check(a.size()==1 && a.get(0)==first && b.size()==1-k);
                    if (k==0) check(b.get(0)==p);
                    check(old.length==1 && old[0]==first && players.length==1-k);
                    if ((step&1)==0) {
                        check(live.add(next) && live.contains(first));
                        check(live.playersView().contains(p));
                        check(live.remove(next));
                    }
                    check(live.remove(first) && live.size()==0 && !live.contains(first));
                    check(live.objectsSnapshot().length==0 && live.playersSnapshot().length==0);
                    check(old.length==1 && old[0]==first && players.length==1-k);
                } finally {
                    CKnownObjectContainer.releasePlayers(b);
                    CKnownObjectContainer.releaseObjects(a);
                }
            }
        }
        check(live.add(p));
        live.close();
        check(!live.add(o)&&!live.contains(p)&&live.playerSize()==0&&live.objectsSnapshot().length==0);
        System.out.println("PASS 2000 singleton cycles, promotion, snapshot isolation and close");
    }

    static void wide() {
        var live=new CKnownObjectContainer();
        var roster=new ArrayList<User>();
        for (int n=0;n<65540;n++) {
            var u=new User();
            check(live.add(u));
            roster.add(u);
        }
        var rand=new Random(9183);
        for (int n=roster.size();n>0;n--) {
            int index=rand.nextInt(n);
            var departed=roster.get(index);
            var last=roster.removeLast();
            if (index < roster.size()) roster.set(index,last);
            check(live.remove(departed)&&!live.contains(departed));
            if ((n&511)==0||n<530||n>=65532) {
                var users=live.playersSnapshot();
                check(users.length==roster.size());
                for(int i=0;i<users.length;i++)check(users[i]==roster.get(i)&&live.contains(users[i]));
            }
        }
        check(live.size()==0&&live.playerSize()==0);
        System.out.println("PASS 65540 players, random replacement, growth and shrink across all position widths");
    }

    public static void main(String[] args) throws Exception {
        var pool=new CWorldObject[544];
        for(int i=0;i<pool.length;i++) pool[i]=i<32 ? new User():new EqualObjects();
        size("knownEmpty",0,0,pool);
        size("oneNpc",1,0,pool);
        size("oneUser",1,1,pool);
        size("knownSmall",8,1,pool);
        size("knownMixed",64,12,pool);
        size("knownCrowd",160,32,pool);
        size("knownDense",512,32,pool);
        alloc(pool);
        collisions();
        orderAndViews(pool);
        race(pool);
        checkSingleton();
        wide();
    }
}
