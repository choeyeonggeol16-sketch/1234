import java.lang.management.ManagementFactory;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.post.CPost;
import l1j.server.server.model.character.post.CPostInfoForUser;

/** Stage synthetic mailbox rows through the real cache. No database or live client. */
public final class PostServiceCheck {
    static final boolean updated = Boolean.getBoolean("rkern.services");
    static final Class<CPostInfoForUser> mailbox = CPostInfoForUser.class;
    static final int[] limits = {50, 80, 10};
    static final long time = TimeUnit.SECONDS.toNanos(50);
    static volatile CPostInfoForUser sink;
    static Constructor<?> newPage;
    static Method revision, stage, page, find, canReply, first, headers, delay;
    static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        Method result = type.getDeclaredMethod(name, args);
        result.setAccessible(true);
        return result;
    }
    static void setup() throws Exception {
        Class<?> row = Class.forName(mailbox.getName()+"$Page");
        newPage = row.getDeclaredConstructor(long.class, long.class, List.class);
        newPage.setAccessible(true);
        revision = method(mailbox, "Revision");
        stage = method(mailbox, "Stage", int.class, row);
        page = method(mailbox, "page", int.class);
        find = method(mailbox, "Find", int.class, long.class, long.class);
        canReply = method(mailbox, "CanReply", int.class, row);
        first = method(row, "First", int.class);
        headers = method(row, "headers");
        delay = method(mailbox, "SetSendDelay", long.class);
    }
    static void check(boolean result) { if (!result) throw new AssertionError(); }
    static Object data(long generation, int type) throws Exception {
        var rows = new ArrayList<CPost.Header>();
        for (int i=0;i<limits[type];i++) {
            rows.add(new CPost.Header(1000*type+i+1, i%2, i, "보낸이"+i, "편지"+type+"-"+i));
        }
        return newPage.newInstance(generation, time, List.copyOf(rows));
    }
    static int retained(CPostInfoForUser info) throws Exception {
        int total = 0;
        for (int type=0;type<3;type++) {
            Object stored = page.invoke(info,type);
            if (stored!=null) total += ((List<?>)headers.invoke(stored)).size();
        }
        return total;
    }
    static void folders() throws Exception {
        User owner = new User();
        CPostInfoForUser info = owner.GetPostInfo();
        int stamp = owner.getSessionStamp();
        delay.invoke(info,12345L);
        Object[] staged = new Object[3];
        for (int type=0;type<3;type++) {
            Object current = staged[type] = data(0,type);
            stage.invoke(info,type,current);
            check(find.invoke(info,type,0L,time+29_999_999_999L)==current);
            check(find.invoke(info,type,0L,time+30_000_000_000L)==null);
            check((boolean)canReply.invoke(info,type,current));
            var prefix = (List<?>)first.invoke(current,3);
            check(prefix.size()==3 && ((CPost.Header)prefix.get(2)).id()==1000*type+3);
            check(((List<?>)first.invoke(current,100)).size()==limits[type]);
        }
        check(retained(info)==140);
        owner.InvalidatePostInfo();
        check(owner.GetPostInfo()==info && info.GetSessionStamp()==stamp && info.GetSendDelay()==12345L);
        check((long)revision.invoke(info)==1);
        for (int type=0;type<3;type++) {
            check(!(boolean)canReply.invoke(info,type,staged[type]));
            check(find.invoke(info,type,1L,time)==null);
            stage.invoke(info,type,staged[type]);
        }
        int total = retained(info);
        check(total==(updated?0:140));
        System.out.println("OBSERVATION post cachedHeaders=140 retainedAfterInvalidation="+total);
        Object fresh = data(1,0);
        stage.invoke(info,0,fresh);
        stage.invoke(info,0,staged[0]);
        check(find.invoke(info,0,1L,time)==fresh && (boolean)canReply.invoke(info,0,fresh));
        check(!(boolean)canReply.invoke(info,0,staged[0]));
        owner.nextSessionStamp();
        var next = owner.GetPostInfo();
        check(next!=info && next.GetSessionStamp()!=stamp && next.GetSendDelay()==0 && retained(next)==0);
        System.out.println("PASS post three folder limits, order, expiry, stale reply, late load, delay and session replacement");
    }
    static void concurrent() throws Exception {
        var info = new CPostInfoForUser(3);
        var start = new CountDownLatch(1);
        var pageZero = data(0,0);
        int count = 10000;
        try (var workers = Executors.newFixedThreadPool(3)) {
            var results = new ArrayList<Future<?>>();
            for (int i=0;i<2;i++) results.add(workers.submit(() -> {
                start.await();
                for (int k=0;k<count;k++) info.Invalidate();
                return null;
            }));
            results.add(workers.submit(() -> {
                start.await();
                for (int k=0;k<count;k++) stage.invoke(info,0,pageZero);
                return null;
            }));
            start.countDown();
            for (var result : results) result.get(20,TimeUnit.SECONDS);
        }
        check((long)revision.invoke(info)==20000 && !(boolean)canReply.invoke(info,0,pageZero));
        if (updated) check(retained(info)==0);
        System.out.println("PASS post 20000 concurrent invalidations and 10000 attempted publications");
    }
    static void measure() {
        var bean = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        if (!bean.isThreadAllocatedMemoryEnabled()) bean.setThreadAllocatedMemoryEnabled(true);
        for (int i=0;i<5000;i++) sink = new CPostInfoForUser(i);
        long start = bean.getCurrentThreadAllocatedBytes();
        for (int i=0;i<10000;i++) sink = new CPostInfoForUser(i);
        long bytes = (bean.getCurrentThreadAllocatedBytes()-start)/10000;
        System.out.println("OBSERVATION post emptyMailboxBytes="+bytes);
    }
    public static void main(String[] args) {
        try { setup(); folders(); concurrent(); measure(); }
        catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
