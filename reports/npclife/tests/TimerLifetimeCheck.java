import java.lang.reflect.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.npc.ai.CItemDigest;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.templates.CNPCClassConst;

/** Each build runs in a separate JVM with real world, NPC and timer owners. */
public final class TimerLifetimeCheck {
    static final boolean updated = Boolean.getBoolean("rkern.lifetime2");
    static final CWorld world = CWorld.getInstance();
    static final CNPCServer ai = CNPCServer.getInstance();
    static final int DIGEST = CItemDigest.TIMER_DIGEST;
    static int corpse;
    static int nextId = 100000;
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
        void finishDeath() {
            check(Die());
            check(isDeathProcessing() && isDead());
            DeathFinished(true);
            check(!isDeathProcessing() && isDead());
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
        return new Actor(++nextId);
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
    static void test(Object map, Field delay) throws Exception {
        delay.setLong(map, 500);
        final var standard = new Bag(actor());
        standard.pickup();
        standard.npc.finishDeath();
        check(!standard.npc.isPendingNpcTimer(DIGEST, 1));
        check(standard.npc.isPendingNpcTimer(corpse, 1));
        standard.npc.resurrect(70);
        check(!standard.npc.isDead() && standard.npc.getCurrentHp() == 70);
        check(!standard.npc.isPendingNpcTimer(corpse, 1));
        final var late = actor();
        final var direct = new Bag(actor());
        final var old = new Bag(actor());
        final var control = new Bag(actor());
        old.pickup();
        old.npc.cancelDigestItems();
        direct.pickup();
        direct.npc.setDead(true);
        direct.npc.setDead(false);
        control.pickup();
        late.die();
        late.setDead(false);
        // Let the first death's timer arrive while the NPC is alive.
        await(() -> control.removed == 3);
        Thread.sleep(200);
        standard.verify(false);
        check(!standard.npc.isDead() && standard.npc.deletes == 0);
        System.out.println("PASS Die, DeathFinished, resurrect, no previous-life deletion or inventory mutation");
        control.verify(true);
        old.verify(false);
        direct.verify(!updated);
        check(late.deletes == 0 && !late.isDead());
        System.out.printf("OBSERVATION direct reset digested=%d%n", direct.removed);
        System.out.println("PASS normal digestion and cancellation, direct reset, owner-only removal");
        standard.pickup();
        standard.npc.setDead(false);
        late.die();
        final var controlDead = actor();
        controlDead.die();
        final var early = actor();
        early.die();
        early.setDead(false);
        delay.setLong(map, 2400);
        long start = System.nanoTime();
        early.die();
        check(early.isPendingNpcTimer(corpse, 1) != updated);
        check(early.isPendingNpcTimer(corpse, 3) == updated);
        check(late.isPendingNpcTimer(corpse, 3) == updated);
        // A timer already admitted before reset may still reach its NPC owner.
        check(ai.postNpcTimer(early, world.smartIdOf(early), corpse, 1));
        await(() -> controlDead.isDestroyed() && (!updated || late.isDestroyed()));
        if (!updated) await(early::isDestroyed);
        check(controlDead.owner && controlDead.deletes == 1);
        check(late.isDestroyed() == updated && late.deletes == (updated ? 1 : 0));
        check(early.isDestroyed() != updated);
        System.out.printf("OBSERVATION direct reset retainedCorpse=%s staleDelete=%s%n",
                !late.isDestroyed(), early.isDestroyed());
        if (updated) {
            check(late.owner);
            await(early::isDestroyed);
            check(early.deletedAt - start > 2_200_000_000L);
        }
        check(early.owner && early.deletes == 1);
        await(() -> standard.removed == 3);
        standard.verify(true);
        System.out.println("PASS direct reset before and after old deadline, duplicate timer, fresh corpse delay");
    }

    static void exercise() throws Exception {
        ai.start();
        CGameTime.start();
        corpse = field(CNPC.class, "TIMER_CORPSE_DELETE").getInt(null);
        Object map = MapsTable.getInstance().getMaps().get(0);
        var delay = field(map.getClass(), "monster_respawn_seconds");
        long original = delay.getLong(map);
        try { test(map, delay); } finally { delay.setLong(map, original); }
    }
    public static void main(String[] args) {
        try {
            try { exercise(); } finally { CGameTime.stop(); }
        } catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
