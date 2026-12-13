import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.*;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.ints.IntOpenHashSet;
import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.storage.CCharacterSaveService;
import l1j.server.server.storage.cached.CCachedItem;
import l1j.server.server.storage.cached.CWareHouse;

/** Isolated owner-index and periodic capture checks. Never starts CacheD or JDBC. */
public final class SaveDbCheck {
    static final boolean updated = Boolean.getBoolean("rkern.dbwork");
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static Field field(Class<?> type, String name) throws Exception {
        Field f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static int slots(IntOpenHashSet ids) throws Exception {
        return ((int[])field(IntOpenHashSet.class, "key").get(ids)).length;
    }
    static CCachedItem begin(CWareHouse w, int owner, int id) {
        var row = new CCachedItem(id);
        row.ownerId = owner;
        w.addPendingId(owner, id);
        return row;
    }
    @SuppressWarnings("unchecked")
    static void barriers() throws Exception {
        var w = new CWareHouse();
        var index = (Int2ObjectOpenHashMap<IntOpenHashSet>)
                field(CWareHouse.class, "ownerItemIds").get(w);
        w.trackItemOwner(88, 11);
        var row = begin(w, 11, 88);
        w.addPendingId(11, 88);
        w.trackPendingItem(row, 11);
        check(row.pendingOwners == null && w.pendingItemIds.get(11).size() == 1);
        int single = slots(w.pendingItemIds.get(11));
        int inventory = slots(index.get(11));
        w.trackItemOwner(88, 12);
        w.trackPendingItem(row, 12);
        int pair = slots(row.pendingOwners);
        check(single == (updated ? 3 : 33) && pair == (updated ? 5 : 33));
        check(inventory == 33 && slots(index.get(12)) == inventory);
        System.out.printf("OBSERVATION save index int slots pending=%d history=%d inventory=%d%n",
                single, pair, inventory);
        check(w.pendingItemIds.size() == 2 && row.pendingOwners.size() == 2);
        w.clearCharacterOwners(11);
        check(w.itemOwners.get(88) == 12 && !index.containsKey(11));
        // Failed save stays pending through owner changes. Owner zero is
        // the existing unknown-owner barrier and must also survive rehash.
        for (int owner = 0; owner < 256; owner++) w.trackPendingItem(row, owner);
        w.trackPendingItem(row, 12);
        check(row.pendingOwners.size() == 256 && row.ownerId == 12);
        for (int owner = 0; owner < 256; owner++)
            check(w.pendingItemIds.get(owner).contains(row.id) && row.pendingOwners.contains(owner));
        var keep = begin(w, 12, 89);
        w.completePendingItem(row);
        check(row.pendingOwners == null && w.pendingItemIds.size() == 1);
        check(w.pendingItemIds.get(12).size() == 1 && w.pendingItemIds.get(12).contains(89));
        w.completePendingItem(keep);
        check(w.pendingItemIds.isEmpty() && w.itemOwners.get(88) == 12);
        w.clearCharacterOwners(12);
        check(index.isEmpty() && w.itemOwners.isEmpty());
        System.out.println("PASS single pending item, transferred and unknown owners, independent release");
        CCachedItem[] rows = new CCachedItem[4096];
        for (int i = 0; i < rows.length; i++) rows[i] = begin(w, 42, 1 + i);
        check(w.pendingItemIds.get(42).size() == rows.length);
        for (int i = rows.length; i > 0; i--) {
            check(w.pendingItemIds.get(42).size() == i && w.pendingItemIds.get(42).contains(i));
            w.completePendingItem(rows[i - 1]);
        }
        check(w.pendingItemIds.isEmpty());
        System.out.println("PASS 4096 pending rows, last-row release and full cleanup");
    }
    static final class Stub extends User {
        volatile int character, inventory;
        @Override public boolean saveIfReady() {
            if (++character == 1) throw new IllegalStateException("expected capture failure");
            return true;
        }
        @Override public boolean saveInventoryIfReady() { return ++inventory > 1; }
    }
    static void waitForSave(Field pending, Object timer) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (pending.getBoolean(timer) && System.nanoTime() < end) Thread.sleep(5);
        check(!pending.getBoolean(timer));
    }
    static void captures() throws Exception {
        Config.AUTOSAVE_INTERVAL = Config.AUTOSAVE_INTERVAL_INVENTORY = 60;
        String callback = "l1j.server.server.model.network.thread.CIOThreadCallback";
        Logger.getLogger(callback).setLevel(Level.OFF);
        var actor = new Stub();
        actor.setId(107);
        var handleCtor = Class.forName(callback + "$TaskHandle").getDeclaredConstructor();
        handleCtor.setAccessible(true);
        var type = Class.forName(callback + "$UserTimerTask");
        var ctor = type.getDeclaredConstructors()[0];
        ctor.setAccessible(true);
        var timer = ctor.newInstance(actor, handleCtor.newInstance(), null);
        var request = type.getDeclaredMethod("requestSaveIfDue", User.class);
        request.setAccessible(true);
        Field a = field(type, "nextCharSaveNs"), b = field(type, "nextInvSaveNs");
        Field pending = field(type, "savePending");
        int workers = Math.clamp(Runtime.getRuntime().availableProcessors(), 2, 8);
        var started = new CountDownLatch(workers);
        var release = new CountDownLatch(1);
        var count = new AtomicInteger();
        try {
            for (int i = 0; i < workers; i++) CCharacterSaveService.capture(() -> {
                started.countDown();
                try { release.await(); }
                catch (InterruptedException e) { throw new AssertionError(e); }
            });
            check(started.await(8, TimeUnit.SECONDS));
            for (int i = 0; i < 8192; i++) CCharacterSaveService.capture(count::incrementAndGet);
            long now = System.nanoTime();
            a.setLong(timer, now - 1);
            b.setLong(timer, now - 1);
            request.invoke(timer, actor);
            check(!pending.getBoolean(timer) && a.getLong(timer) > now && b.getLong(timer) > now);
            check(actor.character == 0 && actor.inventory == 0);
        } finally { release.countDown(); }
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (count.get() != 8192 && System.nanoTime() < end) Thread.sleep(5);
        check(count.get() == 8192);
        for (int n = 1; n <= 2; n++) {
            long now = System.nanoTime();
            a.setLong(timer, now - 1);
            b.setLong(timer, now - 1);
            request.invoke(timer, actor);
            waitForSave(pending, timer);
            check(actor.character == n && actor.inventory == n);
            check(a.getLong(timer) > now && b.getLong(timer) > now);
            check(field(type, "charSaveFailures").getInt(timer) == 2 - n);
            check(field(type, "invSaveFailures").getInt(timer) == 2 - n);
        }
        System.out.println("PASS capture queue rejection, deferred inventory, failed character save and retry");
        var finish = new CountDownLatch(1);
        try {
            CCharacterSaveService.capture(() -> {
                try { finish.await(); }
                catch (InterruptedException e) { throw new AssertionError(e); }
                count.incrementAndGet();
            });
            CCharacterSaveService.stopAccepting();
            check(!CCharacterSaveService.awaitDrained(1, TimeUnit.MILLISECONDS));
            try { CCharacterSaveService.capture(count::incrementAndGet); throw new AssertionError(); }
            catch (RejectedExecutionException expected) { }
        } finally { finish.countDown(); }
        check(CCharacterSaveService.awaitDrained(8, TimeUnit.SECONDS) && count.get() == 8193);
        System.out.println("PASS accepted captures drain on shutdown and late admissions are rejected");
    }
    public static void main(String[] args) {
        try {
            check(java.nio.file.Files.isDirectory(java.nio.file.Path.of(args[0])));
            barriers();
            captures();
        } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
