import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;

/** Dedicated JVM. Keep the actual world clock running and refuse only the NPC's timer. */
public final class SummonTimerCheck {
    static void check(boolean value) { if (!value) throw new AssertionError(); }

    static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    static void exercise() throws Exception {
        final boolean recovery = Boolean.getBoolean("rkern.recovery");
        final var timers = CIOThreadCallback.getInstance();
        final var world = CWorld.getInstance();
        check(timers.shardCount() > 1 && CIOThreadCallback.currentShardIndex() <= 0);
        final var owner = new SummonCheck.Owner();
        owner.setId(840041);
        owner.setName("TimerOwner");
        owner.setMap((short) 0);
        owner.setX(32768);
        owner.setY(32768);
        world.storeObject(owner);
        check(world.getPlayer(owner.getName()) == owner);
        final var shards = (Object[]) field(CIOThreadCallback.class, "shards").get(timers);
        final var lookup = CIOThreadCallback.class.getDeclaredMethod("npcOwner", CNPC.class);
        lookup.setAccessible(true);
        SummonCheck.Summon npc = new SummonCheck.Summon(owner);
        while (lookup.invoke(timers, npc) == shards[0]) {
            npc.returnToNature();
            npc = new SummonCheck.Summon(owner);
        }
        final var original = lookup.invoke(timers, npc);
        final int index = Arrays.asList(shards).indexOf(original);
        check(index > 0);
        final var type = original.getClass();
        var ctor = type.getDeclaredConstructor(int.class, ThreadFactory.class);
        ctor.setAccessible(true);
        // Do not stop or alter a running thread. Temporarily point this slot
        // at a never-started owner with admissions turned off.
        Object closed = ctor.newInstance(index, Executors.defaultThreadFactory());
        field(type, "running").setBoolean(closed, false);
        final var token = new SummonCheck.Token(88);
        final var source = new SummonCheck.Source(owner, token);
        npc.setInventory(source);
        final long sid = world.smartIdOf(npc);
        check(sid != 0 && world.findObjectBySmartId(sid) == npc);
        int retryTimer = field(CSummon.class,"TIMER_DEATH_RETURN").getInt(null);
        long delay = field(CSummon.class,"DEATH_RETURN_RETRY_MS").getLong(null);
        synchronized (npc) {
            source.refuse = token.getId();
            try {
                shards[index] = closed;
                check(!timers.tryScheduleNpcTimer(npc, retryTimer, 77, delay));
                npc.TimerExpired(1, 1); // actual lifetime callback; both transfer attempts are refused
                check(npc.isDead() && npc.isDeathProcessing() && !npc.isDestroyed());
                check(source.GetByServerID(token.getId()) == token && source.accepted.isEmpty());
            } finally {
                shards[index] = original;
                source.refuse = 0;
            }
        }
        // Use the real clock as a barrier. No manual dispatch of the retry.
        var barrier = new CountDownLatch(1);
        check(CWorldWork.schedule(barrier::countDown, delay * 2 + 250) != null);
        check(barrier.await(12, TimeUnit.SECONDS));
        long until = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (recovery && !npc.isDestroyed() && System.nanoTime() < until) Thread.sleep(10);
        synchronized (npc) {
            SummonCheck.observe("death-timer-refusal", npc, source);
            check(source.discarded.isEmpty() && npc.isDead());
            check(npc.isDeathProcessing() != recovery && npc.isDestroyed() == recovery);
            check((world.findObjectBySmartId(sid) == npc) != recovery);
            if (recovery) {
                SummonCheck.state(npc,owner,false);
                check(source.remaining.isEmpty() && source.accepted.equals(List.of("owner88")));
                check(token.notices == 1);
            } else {
                check(source.GetByServerID(token.getId()) == token && source.accepted.isEmpty());
                SummonCheck.state(npc,owner,true);
            }
        }
        System.out.println("PASS NPC timer refusal, live world clock, source identity and ownership");
    }

    public static void main(String[] args) {
        try { exercise(); }
        catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
