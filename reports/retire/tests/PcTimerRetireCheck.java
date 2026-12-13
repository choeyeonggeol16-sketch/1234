import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.LockSupport;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback;

/** No transport, account, live client or database. Fresh JVM with the test map and ID provider. */
public final class PcTimerRetireCheck {
    static final CIOThreadCallback io = CIOThreadCallback.getInstance();
    static final CWorld world = CWorld.getInstance();
    static Object owner, states;
    static Method lookup, claim;
    static boolean after;
    static int next = 100001;
    static int retired;

    static void check(boolean ok, String source) {
        if (!ok) throw new AssertionError(source);
    }
    static Object field(Object obj, String name) throws Exception {
        Field f = obj.getClass().getDeclaredField(name);
        f.setAccessible(true);
        return f.get(obj);
    }
    // Only a shard number is needed. The normal constructor would require a network peer.
    static CUserSocket shell() throws Exception {
        Class<?> allocator = Class.forName("sun.misc.Unsafe");
        Field f = allocator.getDeclaredField("theUnsafe");
        f.setAccessible(true);
        return CUserSocket.class.cast(allocator.getMethod("allocateInstance", Class.class)
                .invoke(f.get(null), CUserSocket.class));
    }
    static final class PC extends User {
        volatile CUserSocket connection;
        boolean hp;
        PC(int id) throws Exception {
            setId(id);
            setName("pc-" + id);
            SetPos(32768, 32768, CWorldMap.getInstance().getMap((short)0));
            nextSessionStamp();
            connection = shell();
        }
        @Override public CUserSocket getNetConnection() { return connection; }
        @Override public boolean hasSkillEffect(int skill) {
            return skill == CSkillId.GMSTATUS_HPBAR ? hp : super.hasSkillEffect(skill);
        }
    }

    static Object actor(int id) throws Exception {
        synchronized (owner) {
            Object row = lookup.invoke(states, id);
            return row == null ? null : field(row, "sessionActor");
        }
    }
    static int size() throws Exception {
        synchronized (owner) { return (int)field(states, "size"); }
    }
    static void retire(PC pc, boolean shop) throws Exception {
        if (shop) {
            pc.set무인상점(true);
            pc.releasePrivateStoreSessionResources();
        } else {
            check((boolean)claim.invoke(pc), "claim failed");
            pc.stopAllRegenerations();
        }
        check(actor(pc.getId()) == null, "old timer row still present at retirement");
    }
    static void awaitAdmission(Thread producer) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (System.nanoTime() < end) {
            if (producer.getState() == Thread.State.BLOCKED) {
                for (var frame : producer.getStackTrace()) {
                    if (frame.getMethodName().equals("admitTimer")) return;
                }
            }
            if (!producer.isAlive()) break;
            LockSupport.parkNanos(100_000L);
        }
        throw new AssertionError("late request never arrived at CIO owner");
    }

    static PC race(boolean bind, boolean shop, boolean detaching) throws Exception {
        PC pc = new PC(next++);
        world.storeObject(pc);
        io.registerPc(pc);
        check(actor(pc.getId()) == pc, "normal registration");
        pc.hp = true;
        AtomicReference<Throwable> failure = new AtomicReference<>();
        AtomicReference<Object> timer = new AtomicReference<>();
        Thread producer = new Thread(() -> {
            try {
                if (bind) io.registerPc(pc);
                else timer.set(io.startHpBar(pc));
            } catch (Throwable problem) { failure.set(problem); }
        });
        synchronized (owner) {
            producer.start();
            awaitAdmission(producer);
            retire(pc, shop);
            if (detaching) {
                if (!shop) world.leaveAndRemoveObject(pc);
                pc.connection = null;
            }
        }
        producer.join(8000);
        check(!producer.isAlive() && failure.get() == null, "producer failure " + failure.get());
        if (!bind) check((timer.get() == null) == after, "unexpected timer admission");
        if (shop) {
            check(world.findObject(pc.getId()) == pc && pc.is무인상점(), "offline shop disappeared");
        } else if (!detaching) {
            world.leaveAndRemoveObject(pc);
        }
        pc.connection = null;
        boolean held = actor(pc.getId()) == pc;
        check(held != after, "unexpected late bind retention " + bind + "/" + shop + "/" + detaching);
        if (held) ++retired;
        return pc;
    }
    static void reconnect() throws Exception {
        int id = next++;
        PC old = new PC(id);
        io.registerPc(old);
        check(actor(id) == old, "normal pre-entry timer bind");
        world.storeObject(old);
        io.registerPc(old);
        old.hp = true;
        var h = io.startHpBar(old);
        check(h != null && !h.isCancelled(), "live HP timer was rejected");
        retire(old, false);
        check(h.isCancelled(), "existing HP timer not cancelled");
        world.leaveAndRemoveObject(old);
        PC fresh = new PC(id);
        check(old.getSessionStamp() == fresh.getSessionStamp(), "test needs the same numeric session stamp");
        world.storeObject(fresh);
        io.registerPc(fresh);
        io.registerPc(old);
        io.unregisterPc(old);
        check(actor(id) == fresh, "old commands displaced reconnect");
        fresh.nextSessionStamp();
        io.registerPc(fresh);
        check(actor(id) == fresh, "legitimate new stamp rejected");
        io.unregisterPc(fresh);
        world.leaveAndRemoveObject(fresh);
        check(actor(id) == null, "reconnect release");
    }
    static void slotContracts() throws Exception {
        PC pc = new PC(next++);
        world.storeObject(pc);
        io.registerPc(pc);
        pc.setFishing(true);
        pc.setFishingTime(CFishingController.nowMillis() + 100);
        AtomicInteger applied = new AtomicInteger();
        AtomicInteger cancelled = new AtomicInteger();
        Runnable enqueue = () -> io.completeWarehouseMove(pc, pc.getSessionStamp(), applied::incrementAndGet,
                failure -> { if (failure != null) cancelled.incrementAndGet(); });
        synchronized (owner) {
            var fishing = io.startFishing(pc);
            check(fishing != null && !fishing.isCancelled(), "live fishing admission");
            check((boolean)claim.invoke(pc), "claim before original unbind");
            enqueue.run();
            check(cancelled.get() == 0, "existing state must accept pending warehouse completion");
            pc.stopAllRegenerations();
            check(fishing.isCancelled(), "existing fishing cancellation");
            check(cancelled.get() == 1 && applied.get() == 0, "exactly one original warehouse cancellation");
            var late = io.startFishing(pc);
            check((late == null) == after && (actor(pc.getId()) == null) == after, "late fishing");
            io.unregisterPc(pc);
            enqueue.run();
            check(cancelled.get() == (after ? 2 : 1), "late warehouse admission state");
            check((actor(pc.getId()) == null) == after, "late warehouse resurrected a row");
            io.unregisterPc(pc);
            check(cancelled.get() == 2 && applied.get() == 0, "duplicate or missing warehouse callback");
        }
        world.leaveAndRemoveObject(pc);
        check(size() == 0, "contract cleanup");
    }
    static void run() throws Exception {
        owner = ((Object[])field(io, "shards"))[0];
        states = field(owner, "states");
        lookup = states.getClass().getDeclaredMethod("get", int.class);
        lookup.setAccessible(true);
        claim = User.class.getDeclaredMethod("claimLogout");
        claim.setAccessible(true);
        reconnect();
        System.out.println("PASS pre-entry, HP cancellation, same-ID replacement and stamp rollover");
        slotContracts();
        System.out.println("PASS fishing retirement, existing warehouse admission and single cancellation per completion");
        PC[] old = new PC[24];
        for (int i = 0; i < old.length; i++) {
            int mode = i % 6;
            old[i] = race(mode < 4, (mode & 1) == 1, mode == 2 || mode == 3);
        }
        Thread.sleep(1800);
        int held = 0;
        for (PC pc : old) if (actor(pc.getId()) == pc) ++held;
        System.out.println("OBSERVATION late admissions=" + old.length + " retainedImmediately=" + retired
                + " retainedAfterTimerDelay=" + held + " stateRows=" + size());
        check(held == (after ? 0 : old.length) && size() == held, "state table after deadlines");
        for (PC pc : old) {
            if (pc.is무인상점()) world.leaveAndRemoveObject(pc);
            io.unregisterPc(pc);
        }
        check(size() == 0, "fixture cleanup");
        System.out.println("PASS controlled request overlap during logout and offline-shop conversion");
    }
    public static void main(String[] args) {
        if (args.length != 1 || !("before".equals(args[0]) || "after".equals(args[0]))) throw new IllegalArgumentException("before|after");
        after = args[0].equals("after");
        int status = 0;
        try { run(); }
        catch (Throwable problem) { status = 1; problem.printStackTrace(); }
        finally { io.shutdown(); }
        System.exit(status);
    }
}
