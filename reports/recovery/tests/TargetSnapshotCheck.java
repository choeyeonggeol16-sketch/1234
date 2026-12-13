import java.lang.management.ManagementFactory;
import java.util.Arrays;
import java.util.Map;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.Instance.User;
import l1j.server.server.templates.CNPCClassConst;

public final class TargetSnapshotCheck {
    static final StringBuilder visits = new StringBuilder();
    static User owner;
    static Map<Integer,CNPC> roster;
    static boolean tracing;
    static void check(boolean ok) { if (!ok) throw new AssertionError(visits); }
    static CNPCClassConst template() {
        var t = new CNPCClassConst();
        t.set_npcId(41000); t.set_name("Probe"); t.set_nameid("Probe");
        t.set_level(10); t.set_hp(100); t.setImpl("CNPC");
        return t;
    }

    static final class Probe extends CSummon {
        final char tag;
        int calls;
        Runnable once;
        Probe(char tag) { super(template(), owner); this.tag = tag; }
        @Override protected synchronized void startAI() {}
        @Override public void setMasterTarget(CCreature target) {
            calls++;
            if (!tracing) return;
            check(!Thread.holdsLock(roster));
            check(target == owner || target == null);
            visits.append(target == owner ? tag : Character.toLowerCase(tag));
            var callback = once;
            once = null;
            if (callback != null) callback.run();
        }
    }

    static void exercise() {
        owner = new User();
        owner.setId(830001); owner.setName("ProbeOwner");
        owner.setMap((short)0); owner.setX(32768); owner.setY(32768);
        owner.setPetTarget(null);
        var a = new Probe('A');
        var b = new Probe('B');
        var c = new Probe('C');
        var d = new Probe('D');
        var e = new Probe('E');
        var plain = new CNPC(template());
        roster = owner.getPetList();
        roster.clear();
        owner.setPetTarget(null);
        roster.put(1, a); roster.put(2, b); roster.put(3, c); roster.put(4, d); roster.put(5, plain);
        tracing = true;
        a.once = () -> {
            check(roster.remove(1) == a);   // Move plain to slot 1.
            check(roster.remove(2) == b);   // Move D to slot 2.
            check(roster.put(3, a) == c);
            roster.put(6, e);
            owner.setPetTarget(null);
        };
        owner.setPetTarget(owner);
        check("AdaeBCD".contentEquals(visits));
        visits.setLength(0);
        d.once = () -> {
            var mutation = new FutureTask<Void>(() -> {
                roster.clear();
                roster.put(1, b);
                return null;
            });
            Thread.ofPlatform().daemon().start(mutation);
            try { mutation.get(5, TimeUnit.SECONDS); }
            catch (Exception err) { throw new AssertionError(err); }
        };
        owner.setPetTarget(owner);
        owner.setPetTarget(null);
        check("DAEb".contentEquals(visits));
        visits.setLength(0);
        roster.put(2, c);
        var failure = new IllegalStateException("probe");
        b.once = () -> { throw failure; };
        try { owner.setPetTarget(owner); throw new AssertionError(); }
        catch (IllegalStateException observed) { check(observed == failure); }
        owner.setPetTarget(owner);
        check("BBC".contentEquals(visits));

        tracing = false;
        roster.clear();
        Probe[] actors = {a, b, c, d};
        for (var actor : actors) {
            actor.calls = 0;
            roster.put(actor.getId(), actor);
        }
        var mx = ManagementFactory.getPlatformMXBean(com.sun.management.ThreadMXBean.class);
        long[] samples = new long[5];
        for (int i = -4; i < samples.length; i++) {
            long first = mx.getCurrentThreadAllocatedBytes();
            for (int j = 0; j < 30000; j++) owner.setPetTarget((j & 1) == 0 ? owner : null);
            long allocated = mx.getCurrentThreadAllocatedBytes() - first;
            if (i >= 0) samples[i] = allocated;
        }
        for (var actor : actors) check(actor.calls == 270000);
        Arrays.sort(samples);
        System.out.println("ALLOC targetSnapshot bytes=" + samples[2] + " samples=" + Arrays.toString(samples));
        roster.put(e.getId(), e);
        for (var actor : actors) actor.deleteMe();
        e.deleteMe();
        check(roster.isEmpty());
        System.out.println("PASS target callbacks unlocked, reentrant snapshot, remove/replace/add/clear, concurrent writer, failure propagation");
    }
    public static void main(String[] args) {
        try { exercise(); } catch (Throwable err) { err.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
