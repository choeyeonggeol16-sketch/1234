import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.Instance.*;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.task.COwnedWork;

/** Dedicated JVM. A temporary outage for both timer admission paths, with the real NPC server running. */
public final class DualTimerCheck {
    static void check(boolean value) { if (!value) throw new AssertionError(); }

    static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }

    static void exercise() throws Exception {
        final boolean recovery = Boolean.getBoolean("rkern.repaired");
        final var timers = CIOThreadCallback.getInstance();
        CNPCServer.getInstance().start();
        CGameTime.start();
        final var work = (COwnedWork) field(CWorldWork.class, "WORK").get(null);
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
        for (int i = 0; i < 16 && lookup.invoke(timers, npc) == shards[0]; i++) {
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
        // The world work pool remains live. Reserve its actual timer slots,
        // without publishing dummy work or stopping any executor.
        int held = 0;
        source.refuse = token.getId();
        try {
            while (work.reserveTimer()) held++;
            check(held > 0 && work.pendingTimers() > held && !work.isClosed());
            shards[index] = closed;
            check(!timers.tryScheduleNpcTimer(npc, retryTimer, 77, delay));
            check(CWorldWork.schedule(() -> {}, 150) == null);
            npc.TimerExpired(1, 1); // fire lifetime once. Never dispatch the death retry ourselves.
            Thread.sleep(2300);
            synchronized (npc) {
                check(npc.isDead() && npc.isDeathProcessing() && !npc.isDestroyed());
                check(source.GetByServerID(token.getId()) == token && source.accepted.isEmpty());
                check(source.discarded.isEmpty() && world.findObjectBySmartId(sid) == npc);
                check(!timers.tryScheduleNpcTimer(npc, retryTimer, 78, delay));
                check(CWorldWork.schedule(() -> {}, 150) == null);
            }
        } finally {
            synchronized (npc) {
                shards[index] = original;
                for (int i = 0; i < held; i++) work.releaseTimer();
                source.refuse = 0;
            }
        }
        final long restoredAt = System.nanoTime();
        // Probe the restored NPC shard on another live actor. Its generation
        // deliberately differs from the lifetime generation so the callback is inert.
        SummonCheck.Summon probe = null;
        for (int i = 0; i < shards.length * 3; i++) {
            var candidate = new SummonCheck.Summon(owner);
            if (lookup.invoke(timers, candidate) == original) {
                probe = candidate;
                break;
            }
            candidate.returnToNature();
        }
        check(probe != null && timers.tryScheduleNpcTimer(probe, 1, 2, 50L));
        var barrier = new CountDownLatch(1);
        check(CWorldWork.schedule(barrier::countDown, 200L) != null);
        check(barrier.await(5, TimeUnit.SECONDS));
        check(!probe.isDead() && !probe.isDestroyed());
        probe.returnToNature();
        while (!npc.isDestroyed() && System.nanoTime()-restoredAt < TimeUnit.SECONDS.toNanos(12)) Thread.sleep(20);
        synchronized (npc) {
            System.out.println("OBSERVATION timerPermits=" + held + " outageMs=2300 observedAfterRecoveryMs="
                    + TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - restoredAt));
            SummonCheck.observe("both-timers-refused", npc, source);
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
        System.out.println("PASS dual timer outage, restored admissions, source identity and ownership");
    }

    public static void main(String[] args) {
        try {
            try { exercise(); } finally { CGameTime.stop(); }
        }
        catch (Throwable failure) { failure.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
