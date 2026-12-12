package l1j.server.server.storage;
import l1j.server.server.model.Instance.L1ItemInstance;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Level;
import java.util.logging.Logger;

public class CacheOwnershipTest {
    static void check(boolean v) { if (!v) throw new AssertionError(); }
    static L1ItemInstance item(int id) {
        var item = new L1ItemInstance();
        item.setId(id);
        return item;
    }
    public static void main(String[] args) throws Exception {
        Logger.getLogger("l1j.server.DatabaseFactory").setLevel(Level.OFF);
        Logger.getLogger("l1j.server.server.storage.CacheD").setLevel(Level.OFF);
        var c = CacheD.getInstance();
        check(c.drainBeforeOwnerShutdown(5000));
        var users = CUserDb.getInstance();
        var ownersField = CacheD.class.getDeclaredField("itemOwners");
        ownersField.setAccessible(true);
        var owners = (Map<?,?>) ownersField.get(c);
        var done = new AtomicInteger();
        for (int id = 1; id<=3000; ++id) {
            var items = List.of(item(id*3),item(id*3+1),item(id*3+2));
            long epoch = c.registerLoadedCharacterSession("acct"+id,"char"+id,id,items);
            long next = c.registerLoadedCharacterSession("acct"+id,"char"+id,id,items);
            c.requestCharacterItemOwnerRelease(id,epoch);
            c.submitDbJobOrdered(id,done::incrementAndGet);
            c.requestCharacterItemOwnerRelease(id,next);
        }
        check(c.flushAll(10000));
        check(users.activeAccounts.isEmpty() && users.activeUsers.isEmpty() && owners.isEmpty());
        CountDownLatch running = new CountDownLatch(1), go = new CountDownLatch(1);
        long epoch = c.registerLoadedCharacterSession("alice","char",5641,List.of(item(76241)));
        c.submitDbJobOrdered(5641,()->{
            running.countDown();
            try { check(go.await(5,TimeUnit.SECONDS)); } catch (InterruptedException e) { throw new AssertionError(e); }
        });
        check(running.await(5,TimeUnit.SECONDS));
        c.requestCharacterItemOwnerRelease(5641,epoch);
        check(owners.size()==1 && users.activeUsers.size()==1);
        go.countDown();
        check(c.flushAll(5000));
        check(c.shutdown(5000));
        System.out.printf("jobs=%d accounts=%d activeUsers=%d itemOwners=%d queued=%d deferredRelease=OK%n",done.get(),users.activeAccounts.size(),users.activeUsers.size(),owners.size(),c.pendingDbJobs());
        check(done.get()==3000 && users.activeAccounts.isEmpty() && users.activeUsers.isEmpty() && owners.isEmpty() && c.pendingDbJobs()==0);
    }
}
