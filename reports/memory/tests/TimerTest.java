package l1j.server.server.model.network.thread;
import java.lang.ref.WeakReference;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
public final class TimerTest {
 static final List<WeakReference<Object>> refs = new ArrayList<>();
 static final AtomicInteger discarded = new AtomicInteger(), ran = new AtomicInteger();
 static Object field(Class<?> c, Object o, String name) throws Exception {
   var f=c.getDeclaredField(name);f.setAccessible(true);return f.get(o);
 }
 static void schedule(long delay,boolean throwing){
   byte[] payload=new byte[1024];
   refs.add(new WeakReference<>(payload));
   CServerTimer timer=CServerTimer.onceSignalOnShard(0,()->{payload[0]=1;ran.incrementAndGet();},delay,()->{
     discarded.incrementAndGet();
     if(throwing) throw new IllegalStateException("test only: discard callback");
   });
   if(timer==null) throw new AssertionError("schedule rejected");
 }
 public static void main(String[] args) throws Exception {
   var cb=CIOThreadCallback.getInstance();
   var owner=((CIOThreadCallback.CIOThread[])field(CIOThreadCallback.class,cb,"shards"))[0];
   Semaphore sem=(Semaphore)field(CServerTimer.class,null,"OWNER_SIGNALS");
   int before=sem.availablePermits();
   try {
     var fired=new CountDownLatch(1);
     CServerTimer.onceSignalOnShard(0,fired::countDown,70,null);
     if(!fired.await(4,TimeUnit.SECONDS))throw new AssertionError("live timer");
     for(int i=0;i<500;i++){
       var h=CServerTimer.onceSignalOnShard(0,ran::incrementAndGet,3600000,discarded::incrementAndGet);
       if(!h.cancel() || h.cancel())throw new AssertionError("cancel must run once");
     }
     if(sem.availablePermits()!=before) throw new AssertionError("cancel did not release permits");
     schedule(args[0].equals("near")?5000:60000,!args[0].equals("normal"));
     for(int i=0;i<500;i++)schedule(3600000+i,false);
   } finally {cb.shutdown();}
   owner.thread.join(5000);
   if(owner.thread.isAlive())throw new AssertionError("shutdown");
   int outstanding=(Integer)field(CThreadLocalTimer.class,owner.threadLocalTimer,"distantSize");
   for(int i=0;i<5;i++){System.gc(); Thread.sleep(35);}
   long alive=refs.stream().filter(r->r.get()!=null).count();
   System.out.printf("mode=%s scheduled=%d cancelled=500 fired=%d discarded=%d heldPermits=%d distant=%d retained=%d%n",args[0],refs.size(),ran.get(),discarded.get(),before-sem.availablePermits(),outstanding,alive);
   if(Boolean.parseBoolean(args[1]) && (outstanding!=0 || alive!=0 || discarded.get()!=refs.size() || ran.get()!=0 || before!=sem.availablePermits())) throw new AssertionError();
 }
}
