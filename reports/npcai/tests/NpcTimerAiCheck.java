import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CItemDigest;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.task.COwnedWork;
import l1j.server.server.templates.CNPCClassConst;

/** Each build runs in a separate JVM with real world, NPC and timer owners. */
public final class NpcTimerAiCheck {
    static final boolean updated = Boolean.getBoolean("rkern.npcai");
    static final CWorld world = CWorld.getInstance();
    static final CNPCServer ai = CNPCServer.getInstance();
    static final CIOThreadCallback cio = CIOThreadCallback.getInstance();
    static final int DIGEST = CItemDigest.TIMER_DIGEST;
    static int corpse;
    static Object[] shards;
    static Object closed;
    static int nextId = 100000;
    static COwnedWork work;
    static void check(boolean good) { if (!good) throw new AssertionError(); }
    static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static void await(BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(10);
        check(condition.getAsBoolean());
    }
    static CNPCClassConst template() {
        var t = new CNPCClassConst();
        t.set_npcId(41000);
        t.set_name("Timer fixture");
        t.set_nameid("Timer fixture");
        t.setImpl("CNPC");
        t.set_hp(100);
        t.set_level(10);
        t.set_digestitem(1);
        return t;
    }
    static final class Actor extends CNPC {
        volatile int deletes;
        volatile boolean owner;
        volatile long deletedAt;
        Actor(int id) {
            super(template());
            setId(id);
            setMap((short)0);
            setX(32768);
            setY(32768);
            world.storeObject(this);
            check(world.findObjectBySmartId(world.smartIdOf(this)) == this);
        }
        void die() {
            setDead(true);
            startDeleteTimer();
            startDeleteTimer();
        }
        @Override public void deleteMe() {
            owner = ai.isOwnerThread(this);
            deletedAt = System.nanoTime();
            deletes++;
            super.deleteMe();
        }
    }
    static Actor actor() {
        do { ++nextId; } while (((nextId ^ (nextId >>> 16)) & Integer.MAX_VALUE) % shards.length != 1);
        return new Actor(nextId);
    }
    static final class Bag extends CInventory {
        final Actor npc;
        final CItem item = new CItem();
        volatile int calls;
        volatile int removed;
        volatile boolean owner = true;
        volatile long firstCall;
        Bag(Actor npc) {
            this.npc = npc;
            item.setId(npc.getId() + 100000);
            item.setCount(13);
            npc.setInventory(this);
        }
        void pickup() { npc.setDigestItem(item, 3); }
        @Override public CItem GetByServerID(int id) { return item.getId() == id ? item : null; }
        @Override public synchronized int DeleteItemAmount(CItem row, int count) {
            owner &= ai.isOwnerThread(npc);
            if (calls++ == 0) firstCall = System.nanoTime();
            check(row == item && count == 3 && row.getCount() == 13);
            item.setCount(13 - count);
            removed += count;
            return count;
        }
        void verify(boolean expected) {
            check(owner && calls == (expected ? 1 : 0) && removed == (expected ? 3 : 0));
            check(item.getCount() == (expected ? 10 : 13));
        }
    }
    static void normal() throws Exception {
        var dead = actor();
        var live = new Bag(actor());
        long start = System.nanoTime();
        int timers = work.pendingTimers();
        dead.die();
        live.pickup();
        check(work.pendingTimers() == timers);
        await(() -> dead.isDestroyed() && live.removed == 3);
        check(dead.owner && dead.deletes == 1 && dead.deletedAt - start > 350_000_000L);
        check(live.firstCall - start > 900_000_000L);
        live.verify(true);
        System.out.println("PASS ordinary corpse and merged stack, NPC owner, no fallback on successful admission");
    }

    static void refusedShardOnly() throws Exception {
        var dead = actor();
        var invalid = actor();
        var live = new Bag(actor());
        world.leaveAndRemoveObject(invalid);
        long start = System.nanoTime();
        var previous = shards[1];
        try {
            shards[1] = closed;
            final int pending = work.pendingTimers();
            invalid.die();
            cio.scheduleNpcTimer(dead, corpse, 0, 1);
            cio.scheduleNpcTimer(dead, DIGEST, 1, 50);
            cio.scheduleNpcTimer(dead, corpse, 1, 0);
            cio.scheduleNpcTimer(live.npc, 12345, 1, 500);
            check(work.pendingTimers() == pending);
            dead.die();
            live.pickup();
            // A caller handling a failed try itself must not get an extra world timer.
            check(!cio.tryScheduleNpcTimer(dead, corpse, 1, 600L));
            cio.scheduleNpcTimer(live.npc, DIGEST, 55, 500L);
            cio.scheduleNpcTimer(dead, corpse, 3, 600L);
            check(work.pendingTimers() == pending + (updated ? 2 : 0));
        } finally {
            shards[1] = previous;
        }
        if (updated) await(() -> dead.isDestroyed() && live.removed == 3);
        else Thread.sleep(1400L);
        check(invalid.deletes == 0 && dead.deletes == (updated ? 1 : 0));
        if (updated) {
            check(dead.owner && dead.deletedAt - start > 350_000_000L);
            check(live.firstCall - start > 900_000_000L);
        }
        live.verify(updated);
        System.out.printf("OBSERVATION single refusal corpseDeleted=%s digestUnits=%d%n",
                dead.isDestroyed(), live.removed);
        System.out.println("PASS isolated refusal, original delay, no invalid or extra fallback timers");
    }

    @SuppressWarnings("unchecked")
    static void outage() throws Exception {
        var dead = actor();
        var live = new Bag(actor());
        var revived = actor();
        var cancelled = new Bag(actor());
        var oldActor = actor();
        var oldBag = new Bag(actor());
        long oldId = world.smartIdOf(oldActor);
        long oldBagId = world.smartIdOf(oldBag.npc);
        long deadId = world.smartIdOf(dead);
        Object previous = shards[1];
        Actor replacement;
        Bag newBag;
        int held = 0;
        var events = (Queue<Object>)field(CNPCServer.class, "_corpseFree").get(ai);
        var withheld = new ArrayList<Object>();
        try {
            // Force the CIO refusal and consume all spare world timer permits.
            // The already armed periodic game clock retains its own permit.
            try {
                shards[1] = closed;
                while (work.reserveTimer()) held++;
                check(held > 0 && !work.isClosed());
                check(!cio.tryScheduleNpcTimer(dead, corpse, 99, 1));
                check(CWorldWork.schedule(() -> {}, 10L) == null);
                dead.die();
                live.pickup();
                revived.die();
                revived.setDead(false);
                cancelled.pickup();
                cancelled.npc.cancelDigestItems();
                oldActor.die();
                oldBag.pickup();
                world.leaveAndRemoveObject(oldActor);
                world.leaveAndRemoveObject(oldBag.npc);
                replacement = new Actor(oldActor.getId());
                newBag = new Bag(new Actor(oldBag.npc.getId()));
                check(world.findObjectBySmartId(oldId) == null && world.findObjectBySmartId(oldBagId) == null);
                check(world.smartIdOf(replacement) != oldId && world.smartIdOf(newBag.npc) != oldBagId);
                Thread.sleep(1300L);
                check(!dead.isDestroyed() && live.removed == 0);
                // Delay the fixed owner event pool too. Returning world timer
                // capacity alone must not run either mutation off the owner.
                for (Object event; (event = events.poll()) != null;) withheld.add(event);
                check(!withheld.isEmpty());
            } finally {
                shards[1] = previous;
                for (int i = 0; i < held; i++) work.releaseTimer();
            }
            Thread.sleep(1800L);
            check(!dead.isDestroyed() && live.removed == 0);
        } finally {
            for (Object event : withheld) check(events.offer(event));
        }
        if (updated) await(() -> dead.isDestroyed() && live.removed == 3);
        else Thread.sleep(1800L);
        System.out.printf("OBSERVATION refusal permits=%d events=%d corpseDeleted=%s digestUnits=%d%n",
                held, withheld.size(), dead.isDestroyed(), live.removed);
        check(dead.deletes == (updated ? 1 : 0) && dead.isDestroyed() == updated);
        check((world.findObjectBySmartId(deadId) == null) == updated);
        if (updated) check(dead.owner);
        live.verify(updated);
        check(!revived.isDead() && revived.deletes == 0 && oldActor.deletes == 0 && replacement.deletes == 0);
        cancelled.verify(false);
        oldBag.verify(false);
        newBag.verify(false);
        // Duplicate or obsolete deliveries on the real owner cannot repeat work.
        long liveId = world.smartIdOf(live.npc);
        if (updated) check(ai.postNpcTimer(live.npc, liveId, DIGEST, 1));
        check(ai.postNpcTimer(revived, world.smartIdOf(revived), corpse, 1));
        check(ai.postNpcTimer(replacement, oldId, corpse, 1));
        check(ai.postNpcTimer(cancelled.npc, world.smartIdOf(cancelled.npc), DIGEST, 1));
        // Re-use the same inventory after cancellation under the original timer path.
        cancelled.pickup();
        await(() -> cancelled.removed == 3);
        cancelled.verify(true);
        live.verify(updated);
        check(dead.deletes == (updated ? 1 : 0) && revived.deletes == 0 && replacement.deletes == 0);
        System.out.println("PASS dual refusal, pool retry, cancellation, duplicate delivery, actor ID reuse, digest rearm");
    }

    static void exercise() throws Exception {
        ai.start();
        CGameTime.start();
        corpse = field(CNPC.class,"TIMER_CORPSE_DELETE").getInt(null);
        work = (COwnedWork)field(CWorldWork.class,"WORK").get(null);
        shards = (Object[])field(CIOThreadCallback.class, "shards").get(cio);
        check(shards.length >= 2);
        var type = shards[1].getClass();
        var ctor = type.getDeclaredConstructor(int.class, ThreadFactory.class);
        ctor.setAccessible(true);
        closed = ctor.newInstance(1, Executors.defaultThreadFactory());
        field(type,"running").setBoolean(closed,false);
        // Shorten the default 40 s corpse delay only for the isolated map fixture.
        Object map = MapsTable.getInstance().getMaps().get(0);
        var delay = field(map.getClass(), "monster_respawn_seconds");
        long original = delay.getLong(map);
        try {
            delay.setLong(map, 600L);
            normal();
            refusedShardOnly();
            outage();
        } finally {
            delay.setLong(map, original);
        }
    }
    public static void main(String[] args) {
        try {
            try { exercise(); } finally { CGameTime.stop(); }
        } catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
