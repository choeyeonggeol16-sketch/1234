import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.instance.dungeon.orim.OrimController;
import l1j.server.server.templates.CNPCClassConst;

public final class FightZoneCheck {
    static final boolean AFTER = Boolean.getBoolean("rkern.encounters");
    static final RuntimeException INJECTED = new IllegalStateException("selection failed");
    // Exercise real admission without starting the controller's raid loop.
    static final class Controller extends OrimController {
        @Override public void start() { }
        void admit(User member) {
            setInDunOpen(false);
            check(reserveAdmission() == this);
            startAdmission(new User[] {member});
        }
    }
    static final class Participant extends User {
        boolean fail;
        int teleports, deathChecks;
        @Override public boolean isDead() {
            deathChecks++;
            if (fail) throw INJECTED;
            return super.isDead();
        }
        @Override public void TeleportToLocation(int x, int y, int mapId, int heading,
                int effectId, boolean effectCheck, boolean skillCheck) { teleports++; }
    }

    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static Field field(Class<?> type, String name) throws Exception {
        var f = type.getDeclaredField(name);
        f.setAccessible(true);
        return f;
    }
    static Method method(Class<?> type, String name, Class<?>... args) throws Exception {
        var m = type.getDeclaredMethod(name, args);
        m.setAccessible(true);
        return m;
    }
    static Throwable execute(Thread fight) throws Exception {
        var error = new AtomicReference<Throwable>();
        fight.setUncaughtExceptionHandler((thread, problem) -> error.set(problem));
        fight.start();
        fight.join(5000);
        check(fight.getState() == Thread.State.TERMINATED);
        return error.get();
    }
    static CNPC guide() {
        var template = new CNPCClassConst();
        template.set_hp(100); template.set_level(10); template.set_npcId(91235);
        template.set_name("guide"); template.set_nameid("guide"); template.setImpl("CNPC");
        return new CNPC(template);
    }

    @SuppressWarnings("unchecked")
    static void runChecks() throws Exception {
        var type = Class.forName(OrimController.class.getPackageName() + ".OrimFight");
        var get = method(type, "getInstance", int.class);
        var singleton = field(type, "_instance");
        var player = field(type, "summonChar");
        var guide = field(type, "oldin");
        var mobs = field(type, "_mimikList");
        var controller = new Controller();
        field(OrimController.class, "_instance").set(null, controller);
        var clear = method(OrimController.class, "clearPlayMember");
        var participant = new Participant();
        participant.setId(730011);
        participant.setDead(true);
        check(controller.getPlayMembersCount() == 0);
        controller.admit(participant);
        var dead = (Thread) get.invoke(null, 0);
        check(get.invoke(null, 0) == dead);
        check(execute(dead) == null);
        clear.invoke(controller);
        check(!controller.isPlayMember(participant) && participant.teleports == 0);
        boolean pinned = singleton.get(null) == dead && player.get(dead) == participant;
        var next = (Thread) get.invoke(null, 1);
        boolean reused = next == dead;
        check(pinned == !AFTER && reused == !AFTER);
        System.out.printf("OBSERVATION deadPlayerPinned=%s reusedTerminatedThread=%s%n", pinned, reused);

        // Exercise the actual next start with an empty roster, without spawning any NPCs.
        boolean rejected = false;
        try { check(execute(next) == null); }
        catch (IllegalThreadStateException restart) { rejected = true; }
        check(rejected == !AFTER);
        System.out.println("OBSERVATION restartRejected=" + rejected);
        if (!AFTER) singleton.set(null, null); // isolate the remaining baseline checks
        var empty = (Thread) get.invoke(null, 2);
        var error = execute(empty);
        check(AFTER ? error == null : error instanceof IllegalArgumentException);
        check((singleton.get(null) == empty) == !AFTER);
        System.out.println("OBSERVATION emptyRosterFailure=" + (error != null));
        if (!AFTER) singleton.set(null, null);

        var failed = (Thread) get.invoke(null, 0);
        // Model references already collected before a failure. No actors enter the world.
        var actor = guide();
        guide.set(failed, actor);
        var list = (List<CNPC>) mobs.get(failed);
        list.add(actor);
        controller.admit(participant);
        participant.fail = true;
        check(execute(failed) == INJECTED);
        participant.fail = false;
        clear.invoke(controller);
        check((player.get(failed) == null) == AFTER);
        check((guide.get(failed) == null) == AFTER && list.isEmpty() == AFTER);
        check((singleton.get(null) == null) == AFTER);
        check(participant.teleports == 0 && !actor.isDestroyed());
        System.out.printf("OBSERVATION selectionFailureRetained player=%s guide=%s mimics=%d%n",
                player.get(failed) != null, guide.get(failed) != null, list.size());
        if (!AFTER) singleton.set(null, null);

        // Simulate logout between the controller's roster check and the worker's choice.
        // The retired member also reports dead so the old build never reaches a real spawn.
        controller.admit(participant);
        check((boolean) method(User.class, "claimLogout").invoke(participant));
        check(participant.isLogoutStarted());
        participant.deathChecks = 0;
        var retired = (Thread) get.invoke(null, 1);
        check(execute(retired) == null);
        check(participant.deathChecks == (AFTER ? 0 : 1) && participant.teleports == 0);
        check((singleton.get(null) == null) == AFTER);
        clear.invoke(controller);
        System.out.println("OBSERVATION logoutReachedDeathCheck=" + (participant.deathChecks > 0));
        System.out.println("PASS Orim dead participant, second start, empty roster, exception propagation, logout and reference cleanup");
        if (!AFTER) singleton.set(null, null);

        // Delay the first room's thread until the next party is already in the same map.
        var delayed = (Thread) get.invoke(null, 0);
        controller.setInDunOpen(false);
        var replacement = new Controller();
        field(OrimController.class, "_instance").set(null, replacement);
        var nextMember = new Participant();
        nextMember.setId(730012);
        nextMember.setDead(true);
        replacement.admit(nextMember);
        nextMember.deathChecks = 0;
        var other = (Thread) get.invoke(null, 2);
        check((delayed != other) == AFTER);
        check(execute(delayed) == null);
        check(nextMember.deathChecks == (AFTER ? 0 : 1));
        check(singleton.get(null) == other);
        System.out.printf("OBSERVATION delayedWorkerSelectedNextParty=%s sharedWorker=%s%n",
                nextMember.deathChecks != 0, delayed == other);
        if (AFTER) {
            check(field(type, "room").get(delayed) == null);
            check(execute(other) == null && nextMember.deathChecks == 1 && singleton.get(null) == null);
        }
        clear.invoke(replacement);
        System.out.println("PASS delayed Orim worker and next-party ownership");
    }
    public static void main(String[] args) {
        try { runChecks(); } catch (Throwable err) { err.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
