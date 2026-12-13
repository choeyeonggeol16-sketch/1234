import java.io.*;
import java.lang.instrument.Instrumentation;
import java.lang.management.ManagementFactory;
import java.lang.reflect.*;
import java.security.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CItemList;
import l1j.server.server.templates.CEtcItem;

public final class InventoryLiveCheck {
    static Instrumentation inst;
    static final com.sun.management.ThreadMXBean meter =
        ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
    static volatile CItem[] sink;
    public static void premain(String opts, Instrumentation agent) { inst = agent; }
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }

    static CEtcItem template(int n) {
        var t = new CEtcItem();
        t.setItemId(1000 + n % 19);
        t.setItemDescId(n % 13);
        t.setType(n % 8);
        t.setType2(n % 3);
        return t;
    }
    static CItem make(int n) {
        var item = new CItem(template(n),n+1);
        item.setId(50000 + n);
        item.setEquipped(n % 5 == 1);
        return item;
    }
    static CItemList bag(int count) {
        var result = new CItemList();
        result.enablePersistenceTracking();
        for (int i=0; i<count; i++) result.Push(make(i));
        clean(result);
        return result;
    }
    static void clean(CItemList bag) {
        long rev = bag.persistenceRevision();
        for (var item : bag.dirtyPersistenceCandidates())
            check(!bag.hasMissedPersistenceChange(item,0,rev));
        check(bag.dirtyPersistenceCandidates().length == 0);
    }

    // User inventory change tracker, its map and arrays, excluding items.
    static long bytes(Object o) throws Exception {
        return bytes(o, Collections.newSetFromMap(new IdentityHashMap<>()));
    }
    static long bytes(Object o,Set<Object> seen) throws Exception {
        if (o == null || o instanceof CItem || !seen.add(o)) return 0;
        long b = inst.getObjectSize(o);
        if (!o.getClass().isArray()) {
            for (Class<?> type=o.getClass();type!=null;type=type.getSuperclass()) {
                for (var f:type.getDeclaredFields()) {
                    if (Modifier.isStatic(f.getModifiers()) || f.getType().isPrimitive()) continue;
                    f.setAccessible(true);
                    b+=bytes(f.get(o),seen);
                }
            }
        }
        return b;
    }
    static void tracker() throws Exception {
        var bag=bag(2);
        var field=CItemList.class.getDeclaredField("userState");
        field.setAccessible(true);
        var state=field.get(bag);
        System.out.println("SIZE cleanTracker bytes="+bytes(state));
        var a=bag.get(0);
        var b=bag.get(1);
        a.setCount(123);
        System.out.println("SIZE oneDirty bytes="+bytes(state));
        var old=bag.dirtyPersistenceCandidates();
        check(old.length==1 && old[0]==a);
        long stale=bag.persistenceRevision();
        a.setCount(124);
        bag.hasMissedPersistenceChange(a,0,stale);
        check(bag.dirtyPersistenceCandidates()[0]==a);
        a.setId(0);
        b.setId(0);
        check(bag.dirtyPersistenceCandidates().length==1 && bag.dirtyPersistenceCandidates()[0]==b);
        bag.Pop(a);
        check(bag.dirtyPersistenceCandidates()[0]==b);
        a.setId(Integer.MIN_VALUE);
        bag.Push(a);
        System.out.println("SIZE twoDirty bytes="+bytes(state));
        check(bag.dirtyPersistenceCandidates().length==2 && old[0]==a);
        old[0]=null;
        clean(bag);
        check(bag.hasMissedPersistenceChange(a,1,bag.persistenceRevision()));
        check(!bag.hasMissedPersistenceChange(a,1,bag.persistenceRevision()));
        b.setId(Integer.MAX_VALUE);
        check(bag.dirtyPersistenceCandidates().length==2);
        bag.replaceDetached(List.of(make(97)));
        check(bag.dirtyPersistenceCandidates().length==1 && bag.dirtyPersistenceCandidates()[0]==bag.get(0));
        bag.clear();
        check(bag.dirtyPersistenceCandidates().length==0);
        check(bytes(state)==bytes(field.get(bag(0))));
        bag.Push(a);
        bag.clear();
        check(bag.dirtyPersistenceCandidates().length==0);
        System.out.println("PASS revisions, duplicate IDs, rekey, independent snapshots, detach and clear");
    }
    static final MessageDigest digest;
    static final DataOutputStream out;
    static {
        try { digest=MessageDigest.getInstance("SHA-256"); }
        catch(Exception e){throw new ExceptionInInitializerError(e);}
        out=new DataOutputStream(new DigestOutputStream(OutputStream.nullOutputStream(),digest));
    }
    static void emit(CItem[] rows) throws Exception {
        out.writeInt(rows.length);
        for(var row:rows) out.writeInt(row.getId());
    }
    static void selected(CItemList bag, CItem[] hit, Predicate<CItem> accept) throws Exception {
        int n=0;
        for(var item:bag) if (accept.test(item)) check(hit[n++]==item);
        check(n==hit.length);
        emit(hit);
        if(n>0) hit[0]=null;
    }
    static boolean has(int[] ids,int id) {
        for(int k:ids) if(k==id)return true;
        return false;
    }
    static void randomized() throws Exception {
        var rng=new Random(14701);
        var list=bag(0);
        int next=100;
        for(int i=0;i<5000;i++) {
            if(i%173==0) list.clear();
            if(list.size()==0 || rng.nextInt(3)==0) list.Push(make(next++));
            var row=list.get(rng.nextInt(list.size()));
            int n=rng.nextInt(31);
            switch (rng.nextInt(9)) {
                case 0 -> list.Pop(row);
                case 1 -> row.setItem(template(n));
                case 2 -> row.setEquipped(!row.isEquipped());
                case 3 -> row.setCount(n);
                case 4 -> row.setId(60000+next++);
                case 5 -> row.setItemId(1000+n);
                case 6 -> list.hasMissedPersistenceChange(row,0,list.persistenceRevision());
                case 7 -> list.hasMissedPersistenceChange(row,1,list.persistenceRevision());
                case 8 -> { if (rng.nextBoolean()) clean(list); }
            }
            int[] keys=new int[rng.nextInt(16)], desc=new int[keys.length], objs=new int[keys.length];
            for(int j=0;j<keys.length;j++) {
                keys[j]=1000+rng.nextInt(23);
                desc[j]=rng.nextInt(15);
                objs[j]=list.isEmpty() ? 0 : list.get(rng.nextInt(list.size())).getId();
            }
            selected(list,list.GetItemListByClassIDs(keys), x->has(keys,x.getItemId()));
            selected(list,list.GetUnequippedItemListByClassIDs(keys), x->!x.isEquipped()&&has(keys,x.getItemId()));
            selected(list,list.GetItemsByObjectIDs(objs), x->has(objs,x.getId()));
            selected(list,list.GetItemsByDescriptionIDs(desc), x->has(desc,x.getItem().getItemDescId()));
            selected(list,list.GetItemsByKinds(desc), x->has(desc,x.getItem().getType2()));
            selected(list,list.GetItemListByClassID(1000+n), x->x.getItemId()==1000+n);
            selected(list,list.GetItemsByType(n),x->x.getItem().getType()==n);
            selected(list,list.GetItemListByClassID(1000+n,n),x->x.getItemId()==1000+n&&x.getItem().getItemDescId()==n);
            emit(list.dirtyPersistenceCandidates());
            out.writeLong(list.persistenceRevision());
        }
        System.out.println("PASS 5000 updates, 40000 selections, dirty snapshot order SHA256="+HexFormat.of().formatHex(digest.digest()));
    }
    static void concurrent() throws Exception {
        var list=bag(64);
        try (var executor=Executors.newFixedThreadPool(4)) {
            for (int round=0;round<100;round++) {
                clean(list);
                var workers=new ArrayList<Future<?>>();
                for (int k=0;k<4;k++) {
                    int start=k;
                    workers.add(executor.submit(()->{
                        for(int i=start;i<64;i+=4) {
                            var row=list.get(i);
                            row.setCount(row.getCount()+1);
                            row.setEquipped(!row.isEquipped());
                            check(list.GetItemsByKinds(2,0,1).length==64);
                        }
                    }));
                }
                for (var w:workers) w.get();
                var dirty=list.dirtyPersistenceCandidates();
                check(dirty.length==64 && new HashSet<>(Arrays.asList(dirty)).size()==64);
            }
        }
        System.out.println("PASS concurrent updates 100 rounds x 4 threads, all 64 dirty rows retained");
    }
    static void alloc(String key, Runnable task) {
        long[] samples=new long[5];
        for(int w=-2;w<5;w++) {
            long first=meter.getCurrentThreadAllocatedBytes();
            for(int i=0;i<5000;i++) task.run();
            long delta=meter.getCurrentThreadAllocatedBytes()-first;
            if (w>=0) samples[w]=delta;
        }
        Arrays.sort(samples);
        System.out.println("ALLOC "+key+" bytes="+samples[2]+" runs="+Arrays.toString(samples));
    }
    public static void main(String[] args) throws Exception {
        tracker();
        randomized();
        concurrent();
        var list=bag(120);
        var row=list.get(0);
        int[] five={1011,1006,1005,1001,1015};
        int[] six={50035,50032,50014,50017,50010,50012};
        int[] missing={0,1,2,3,4};
        alloc("oneDirtyCycle",()->{
            row.setCount(row.getCount()+1);
            sink=list.dirtyPersistenceCandidates();
            check(sink.length==1 && sink[0]==row);
            list.hasMissedPersistenceChange(row,0,list.persistenceRevision());
        });
        alloc("unequipped5",()->sink=list.GetUnequippedItemListByClassIDs(five));
        alloc("objects6",()->sink=list.GetItemsByObjectIDs(six));
        alloc("missing5",()->sink=list.GetItemListByClassIDs(missing));
        alloc("oneType",()->sink=list.GetItemsByType(1));
    }
}
