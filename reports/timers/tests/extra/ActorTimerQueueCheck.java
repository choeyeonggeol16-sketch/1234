import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.task.COwnedWork;

/** A dedicated JVM with no clock heartbeat. Drive maintenance by hand for exact budgets. */
public final class ActorTimerQueueCheck {
    static final AtomicInteger calls=new AtomicInteger();
    static final AtomicInteger abandoned=new AtomicInteger();
    static final CWorld world=CWorld.getInstance();
    static final int id=856111;
    static COwnedWork work;
    static Deque<?> queue;
    static Field reserved;
    static void check(boolean ok) { if(!ok) throw new AssertionError(); }
    static Field field(Class<?> t,String n) throws Exception {
        var f=t.getDeclaredField(n); f.setAccessible(true); return f;
    }
    static void size(int n) throws Exception {
        synchronized(queue) {
            check(queue.size()==n && reserved.getInt(null)==n);
        }
    }
    static int reserveAll() {
        int n=0;
        while(work.reserveTimer()) n++;
        check(n>0);
        return n;
    }
    static void release(int n) {
        for(int i=0;i<n;i++) work.releaseTimer();
    }
    static CNPC register(){
        var npc=new CNPC(SummonCheck.template());
        npc.setId(id);
        world.storeObject(npc);
        return npc;
    }
    static void deliver(long identity) {
        check(world.findObjectBySmartId(identity)!=null);
        calls.incrementAndGet();
    }
    static void drop(long identity) { abandoned.incrementAndGet(); }
    static void arm(long identity,long ms) {
        CWorldWork.scheduleActorTimer(identity,ms,ActorTimerQueueCheck::deliver,ActorTimerQueueCheck::drop);
    }
    static void run() throws Exception {
        var service=field(CWorldWork.class,"WORK");
        work=(COwnedWork)service.get(null);
        var type=Class.forName(CWorldWork.class.getName()+"$ActorTimer");
        queue=(Deque<?>)field(type,"PENDING").get(null);
        reserved=field(type,"reserved");
        int limit=field(type,"LIMIT").getInt(null);
        int batch=field(type,"BATCH").getInt(null);
        check(limit==8192 && batch==64);
        var original=register();
        long sid=world.smartIdOf(original);
        check(sid!=0);
        // AddTimer may call onDiscard synchronously and also return null.
        var timers=CIOThreadCallback.getInstance();
        var shards=(Object[])field(CIOThreadCallback.class,"shards").get(timers);
        var first=shards[0];
        var ctor=first.getClass().getDeclaredConstructor(int.class,ThreadFactory.class);
        ctor.setAccessible(true);
        var closed=ctor.newInstance(0,Executors.defaultThreadFactory());
        field(first.getClass(),"running").setBoolean(closed,false);
        try {
            shards[0]=closed;
            arm(sid,50);
            size(1);
            for(int i=0;i<4;i++) {
                CWorldWork.retryActorTimers();
                size(1);
                check(work.pendingTimers()==0);
            }
        } finally { shards[0]=first; }
        CWorldWork.retryActorTimers();
        size(0);
        long timeout=System.nanoTime()+TimeUnit.SECONDS.toNanos(8);
        while((calls.get()==0 || work.pendingTimers()!=0) && System.nanoTime()<timeout) Thread.sleep(10);
        check(calls.get()==1 && work.pendingTimers()==0 && abandoned.get()==0);
        System.out.println("PASS discard plus null and four rejections produced exactly one delivery");

        // Reuse the numeric ID while one deadline is accepted and one is deferred.
        arm(sid,500);
        int held=reserveAll();
        arm(sid,25);
        size(1);
        world.removeObject(original);
        var replacement=register();
        long next=world.smartIdOf(replacement);
        check(next!=0 && next!=sid && world.findObjectBySmartId(sid)==null);
        release(held);
        CWorldWork.retryActorTimers();
        size(0);
        var barrier=new CountDownLatch(1);
        check(CWorldWork.schedule(barrier::countDown,900)!=null);
        check(barrier.await(12,TimeUnit.SECONDS));
        check(calls.get()==1 && world.findObjectBySmartId(next)==replacement);
        System.out.println("PASS neither queued nor admitted timer fired on a reused numeric ID");

        // Load independent operations on the same registered identity.
        held=reserveAll();
        for(int i=0;i<limit+1;i++) arm(next,60_000);
        size(limit);
        check(abandoned.get()==1);
        var head=queue.getFirst();
        for(int i=0;i<3;i++) {
            CWorldWork.retryActorTimers();
            size(limit);
        }
        check(head!=queue.getFirst() && abandoned.get()==1);
        world.removeObject(replacement);
        CWorldWork.retryActorTimers();
        size(limit-batch);
        for(int i=0;i<(limit/batch)-1;i++) CWorldWork.retryActorTimers();
        size(0);
        System.out.println("PASS 8192 pending, one overflow, 64 stale entries processed per maintenance tick");

        var last=register();
        var active=world.smartIdOf(last);
        for(int i=0;i<100;i++) arm(active,250);
        size(100);
        CWorldWork.stopAccepting();
        size(0);
        check(abandoned.get()==101);
        arm(active,250);
        size(0);
        check(abandoned.get()==102 && calls.get()==1);
        release(held);
        check(work.pendingTimers()==0);
        world.removeObject(last);
        System.out.println("PASS shutdown released 100 pending operations, new requests rejected and no permits leaked");
    }
    public static void main(String[] args) {
        try { run(); } catch(Throwable t) {t.printStackTrace(); System.exit(1);}
        System.exit(0);
    }
}
