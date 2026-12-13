import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.sql.SQLException;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CPendingState;
import l1j.server.server.storage.cached.CCachedItem;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;

public final class OwnerDbCheck {
    static final boolean fixed = Boolean.getBoolean("rkern.dbwork");
    static final int A=101, B=102, C=103, D=104;
    static final Class<?> job=type("DbJob"), queue=type("ReadyQueue");
    static Class<?> type(String s) {
        try {return Class.forName(CacheD.class.getName()+"$"+s);}
        catch(Exception e) {throw new AssertionError(e);}
    }
    static void check(boolean ok,String why){if(!ok)throw new AssertionError(why);}
    static Field field(String name)throws Exception {
        Field f=CacheD.class.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static Object invoke(Object o,String name,Class<?> type,Object arg)throws Exception {
        Method m=o.getClass().getDeclaredMethod(name,type);
        m.setAccessible(true);
        return m.invoke(o,arg);
    }
    static Object tail(Object queue,int owner)throws Exception {
        return invoke(queue,"ownerTail",int.class,owner);
    }
    static void resume(Object list) {
        if (list!=null) for(Object cb:(List<?>)list) ((Runnable)cb).run();
    }
    // Skip the singleton constructor and schema probe. No SQL runs.
    static CacheD isolated() throws Exception {
        Class<?> u=Class.forName("sun.misc.Unsafe");
        Field f=u.getDeclaredField("theUnsafe"); f.setAccessible(true);
        var cache=(CacheD)u.getMethod("allocateInstance",Class.class).invoke(f.get(null),CacheD.class);
        for(String key:List.of("lock","activeOwnerIds","activeItemIds","dbJobsByOwner","deletingIds",
                "deletedIds","ownerApplyJobsByOwner","unpreparedWarehouseJobsByOwner","warehouse","warehouseRetirements")){
            Field a=field(key);
            var base=a.getType().getDeclaredConstructor();base.setAccessible(true);a.set(cache,base.newInstance());
        }
        Constructor<?> ctor=queue.getDeclaredConstructor(CacheD.class); ctor.setAccessible(true);
        field("ready").set(cache,ctor.newInstance(cache)); field("accepting").set(cache,true);
        return cache;
    }
    static void scenario(boolean prior, boolean reverse, boolean additional) throws Exception {
        var cache=isolated();
        Object ready=field("ready").get(cache);
        Runnable noSql=()->{throw new AssertionError("no DB work permitted");};
        AtomicInteger resumed=new AtomicInteger();
        synchronized(field("lock").get(cache)) {
            cache.submitDbJobOrdered(A,noSql);
            Object failed=tail(ready,A);
            check((boolean)invoke(ready,"remove",CPendingState.class,failed),"claim A");
            Object earlier=null;
            if(prior){
                cache.submitDbJobOrdered(B,noSql);
                earlier=tail(ready,B);
            }
            if(!reverse) cache.submitDbJobOrdered(A,B,noSql);
            if(additional) {
                Method admission=CacheD.class.getDeclaredMethod("submitDbJobInternal",int.class,int.class,
                        int[].class,Runnable.class,boolean.class,boolean.class);
                admission.setAccessible(true);
                admission.invoke(cache,C,108,new int[]{B},noSql,false,false);
            } else cache.submitDbJobOrdered(C,B,noSql);
            Object waiting=tail(ready,C);
            if(reverse) cache.submitDbJobOrdered(A,B,noSql);
            invoke(cache,"requireOwnerApply",job,waiting);
            check(cache.deferLogoutForOwnerApply(C,resumed::incrementAndGet),"defer C");
            Method quarantine=CacheD.class.getDeclaredMethod("quarantineDbJob",job,SQLException.class);
            quarantine.setAccessible(true);
            quarantine.invoke(cache,failed,new SQLException("fixture"));
            resume(invoke(cache,"takeReadyLogouts",job,failed));
            boolean early=cache.isOwnerPersistenceBlocked(C);
            if(prior) {
                check((boolean)invoke(ready,"remove",CPendingState.class,earlier),"finish B");
                invoke(cache,"completeDbJob",job,earlier);
                resume(invoke(cache,"takeReadyLogouts",job,earlier));
            }
            if(reverse) {
                check(!early && !cache.isOwnerPersistenceBlocked(C) && resumed.get()==0,
                        "later shared operation cannot block C or force logout");
                check((boolean)invoke(ready,"remove",CPendingState.class,waiting),"complete C+B");
                invoke(cache,"completeDbJob",job,waiting);
                resume(invoke(cache,"takeReadyLogouts",job,waiting));
                check(resumed.get()==1 && field("logoutWaiters").get(cache)==null,"ordinary C completion");
                return;
            }
            check(cache.isOwnerPersistenceBlocked(C),"joined blocked owner");
            check(!cache.isOwnerPersistenceBlocked(D),"independent owner");
            try {cache.submitDbJobOrdered(C,noSql); throw new AssertionError("blocked owner admitted");}
            catch(RejectedExecutionException expected) {}
            cache.submitDbJobOrdered(D,noSql);
            System.out.println("OBSERVATION Bpredecessor="+prior+" additional="+additional+" earlyBlock="+early+
                    " resumed="+resumed.get()+" retainedWaiters="+(field("logoutWaiters").get(cache)!=null));
            boolean lost=prior && !fixed;
            check(resumed.get()==(lost?0:1),"exactly once C");
            check((field("logoutWaiters").get(cache)!=null)==lost,"waiters retained");
        }
    }
    static void maskedOwnerHead() throws Exception {
        CacheD cache=isolated();
        Object lock=field("lock").get(cache);
        Object ready=field("ready").get(cache);
        var items=new Int2ObjectOpenHashMap<CCachedItem>();
        field("items").set(cache,items);
        AtomicInteger resumed=new AtomicInteger(), unexpected=new AtomicInteger();
        // A zero dirty mask runs the real successful worker completion path
        // but returns from CCachedItem.Save before it requests a connection.
        var item=new CCachedItem(246);
        item.ownerId=C;
        item.queued=true;
        items.put(item.id,item);
        boolean early;
        synchronized(lock) {
            cache.submitDbJobOrdered(A,unexpected::incrementAndGet);
            Object failed=tail(ready,A);
            check((boolean)invoke(ready,"remove",CPendingState.class,failed),"claim A");
            invoke(ready,"addLast",CPendingState.class,item);
            cache.submitDbJobOrdered(C,A,unexpected::incrementAndGet);
            Object waiting=tail(ready,C);
            invoke(cache,"requireOwnerApply",job,waiting);
            check(cache.deferLogoutForOwnerApply(C,resumed::incrementAndGet),"defer C after item");
            Method quarantine=CacheD.class.getDeclaredMethod("quarantineDbJob",job,SQLException.class);
            quarantine.setAccessible(true);
            quarantine.invoke(cache,failed,new SQLException("fixture"));
            resume(invoke(cache,"takeReadyLogouts",job,failed));
            early=cache.isOwnerPersistenceBlocked(C);
        }
        Method run=CacheD.class.getDeclaredMethod("run");
        run.setAccessible(true);
        Thread worker=new Thread(()->{
            try {run.invoke(cache);} catch(Throwable e){throw new AssertionError(e);}
        },"isolated-cache-worker");
        worker.setDaemon(true);
        worker.start();
        long deadline=System.nanoTime()+5_000_000_000L;
        while(worker.isAlive() && System.nanoTime()<deadline) {
            synchronized(lock) {
                if (items.isEmpty() && worker.getState()==Thread.State.WAITING) break;
            }
            Thread.sleep(1);
        }
        synchronized(lock) {
            check(items.isEmpty() && worker.isAlive(),"item worker finished its write");
            check(unexpected.get()==0 && cache.isOwnerPersistenceBlocked(C),"A and C remain fenced");
            boolean retained=field("logoutWaiters").get(cache)!=null;
            System.out.println("OBSERVATION itemAtOwnerHead=true earlyBlock="+early+
                    " lateBlock=true resumed="+resumed.get()+" retainedWaiters="+retained);
            check(resumed.get()==(fixed?1:0) && retained!=fixed,"wake after an item reveals a blocked C+A");
        }
    }
    public static void main(String[] args) {
        try {
            for(boolean prior:new boolean[]{false,true})
                for(boolean extra:new boolean[]{false,true})
                    for(boolean reverse:new boolean[]{false,true}) scenario(prior,reverse,extra);
            System.out.println("PASS 8 owner quarantine scenarios, reverse-order isolation, extra resources and logout diagnostics");
            maskedOwnerHead();
            System.out.println("PASS worker completion with prior item save and quarantined shared resource");
        }catch(Throwable e){e.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
