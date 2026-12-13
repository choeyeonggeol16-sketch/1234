import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.CUserDb;
import l1j.server.server.model.Instance.CItem;

/** Deterministic saturation with counters as DB work. No SQL writes. */
public final class CapacityDbCheck {
    static final int ID=32019;
    static void check(boolean ok,String reason) { if (!ok) throw new AssertionError(reason); }

    static int size(Object instance,String field) throws Exception {
        Field f=instance.getClass().getDeclaredField(field);
        f.setAccessible(true);
        return ((Map<?,?>)f.get(instance)).size();
    }

    static void counts(CacheD cache,int n) throws Exception {
        var users=CUserDb.getInstance();
        check(size(users,"activeAccounts")==n,"account");
        check(size(users,"activeUsers")==n,"character");
        check(size(cache,"itemOwners")==n,"item");
    }

    static void rejected(Runnable admission,String expected) {
        try { admission.run(); }
        catch (RejectedExecutionException e) {
            check(e.getMessage().contains(expected),e.toString());
            return;
        }
        throw new AssertionError("Expected "+expected);
    }

    static void exercise() throws Exception {
        Logger.getLogger("l1j.server.DatabaseFactory").setLevel(Level.OFF);
        Logger.getLogger(CacheD.class.getName()).setLevel(Level.OFF);
        CacheD cache=CacheD.getInstance();
        check(cache.drainBeforeOwnerShutdown(20000),"boot");
        var held=new CountDownLatch(3);
        var release=new CountDownLatch(1);
        var errors=new AtomicInteger();
        var order=new AtomicInteger();
        var other=new AtomicInteger();
        var terminal=new AtomicInteger();
        var denied=new AtomicInteger();
        var item=new CItem();
        item.setId(45021);
        long epoch=cache.registerLoadedCharacterSession("cacheProbe","runner",ID,List.of(item));
        try {
            for(int i=0;i<3;i++) cache.submitDbJob(()->{
                held.countDown();
                try { if (!release.await(60,TimeUnit.SECONDS)) errors.incrementAndGet(); }
                catch(InterruptedException e) { errors.incrementAndGet(); Thread.currentThread().interrupt(); }
            });
            check(held.await(20,TimeUnit.SECONDS),"three DB workers did not start");
            for(int i=0;i<2041;i++) {
                final int expected=i;
                cache.submitDbJobOrdered(ID,()->{
                    if (order.getAndIncrement()!=expected) errors.incrementAndGet();
                });
            }
            check(cache.pendingDbJobs()==2044,"ordinary capacity");
            rejected(()->cache.submitDbJobOrdered(ID,denied::incrementAndGet),"reserved");
            rejected(()->cache.submitDbJob(denied::incrementAndGet),"reserved");
            for(int i=0;i<4;i++) cache.submitDbJobOrdered(ID+100+i,other::incrementAndGet);
            check(cache.pendingDbJobs()==2048,"independent reservations");
            rejected(()->cache.submitDbJobOrdered(ID+200,denied::incrementAndGet),"backlog is full");
            rejected(()->cache.submitSessionDbJobOrdered(ID,epoch,()->{
                denied.incrementAndGet();
                return ()->{};
            }),"backlog is full");
            check(!cache.submitLogoutDbJobRetryOrdered(ID,epoch+1,denied::incrementAndGet),"old epoch");
            check(cache.submitLogoutDbJobRetryOrdered(ID,epoch,()->{
                if (order.get()!=2041) errors.incrementAndGet();
                terminal.incrementAndGet();
            }),"terminal admission");
            check(!cache.submitLogoutDbJobRetryOrdered(ID,epoch,denied::incrementAndGet),"duplicate logout");
            cache.requestCharacterItemOwnerRelease(ID,epoch);
            counts(cache,1);
            check(cache.pendingDbJobs()==2049 && !cache.flushAll(0),"premature drain");
        } finally { release.countDown(); }
        check(cache.flushAll(30000),"drain");
        check(cache.pendingDbJobs()==0 && order.get()==2041 && other.get()==4
                && terminal.get()==1 && denied.get()==0 && errors.get()==0,"execution counts");
        counts(cache,0);
        System.out.println("PASS 2044 ordinary, 4 independent, 2048 rejection, one terminal logout above cap");
        System.out.println("PASS ordered 2041, terminal last, rejected callbacks 0, account and item owners 0");
        check(cache.shutdown(10000),"shutdown");
    }

    public static void main(String[] args) {
        try { exercise(); } catch(Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
