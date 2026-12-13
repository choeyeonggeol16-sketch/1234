import java.lang.reflect.Method;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.npc.ai.CNPCEvent;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.npc.ai.action.CNpcAI;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.CDesirePQ.*;

public final class DecisionCheck {
    static final boolean AFTER = Boolean.getBoolean("rkern.decision");
    static final long TIME = System.currentTimeMillis() + 60000L;
    static final int TURNS = 300;
    static Method select;
    static final Probe[] targets = new Probe[97];
    static Probe npc;
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static CNPCClassConst template() {
        var t = new CNPCClassConst();
        t.set_hp(100); t.set_level(10); t.set_name("Probe"); t.set_nameid("Probe");
        t.setImpl("CMonster");
        return t;
    }
    static final class Probe extends CMonster {
        int checks;
        boolean stop;
        CCreature selected;
        Runnable intervene;
        Probe(int id) {
            super(template());
            setId(id);
            setMap((short)0);
            setX(32768); setY(32768);
        }
        @Override public boolean isMovable() { return false; }
        @Override public boolean isActionable() { return true; }
        @Override public boolean isDead() {
            if (++checks == 3 && intervene != null) {
                var event = intervene;
                intervene = null;
                event.run();
            }
            return super.isDead();
        }
        @Override public boolean isAttackPosition(CCreature target, int range) {
            selected = target;
            return true;
        }
        // Stop at submit() so the test never schedules or executes a real attack.
        @Override public int getHiddenStatus() { return stop ? HIDDEN_STATUS_SINK : HIDDEN_STATUS_NONE; }
    }
    static void prepare(int count) {
        clear(npc);
        npc._target = targets[0];
        for (int i = 0; i < count; i++) {
            targets[i].setDead(false);
            check(addAttackDesire(npc, targets[i], 800 - i, TIME));
        }
        check(topAttackTarget(npc, TIME) == targets[0]);
        reset();
    }
    static void reset() {
        for (var t : targets) t.checks = 0;
    }
    static void decide(CCreature expected) throws Exception {
        npc.stop = true;
        npc.selected = null;
        try { select.invoke(null, npc); }
        finally { npc.stop = false; }
        check(npc.selected == expected);
        if (expected != null) check(npc.getTarget() == expected);
    }
    static void count(int size) throws Exception {
        prepare(size);
        for (int i = 0; i < TURNS; i++) decide(targets[0]);
        int others = 0;
        for (int i = 1; i < size; i++) others += targets[i].checks;
        int calls = others + targets[0].checks;
        System.out.println("OBSERVATION attacks=" + size + " decisions=" + TURNS
                + " totalTargetDeadChecks=" + calls + " otherTargetDeadChecks=" + others);
        check(others == (size - 1) * TURNS * (AFTER ? 1 : 2));
        check(calls == TURNS * (AFTER ? size + 2 : 2 * size + 3));
    }
    static void variants() throws Exception {
        prepare(3);
        var event = NpcEventFactory.CreateHateEvent(npc, targets[1], 1);
        check(npc.PostNpcEvent(event));
        decide(targets[0]);
        check(targets[2].checks == 2 && npc.TakeNpcEvents() == event);
        CNPCEvent.Release(event);

        prepare(3);
        addImmediateDesire(npc, PS_USE_SKILL, 0, TIME);
        decide(targets[0]);
        check(activeSkillId(npc) == 0 && targets[2].checks == 3);
        check(addUseSkillDesire(npc, 0, 39, 0, 0, 9999, 10, 0, TIME));
        decide(null);
        check(activeSkillId(npc) == 39 && UseSkillFinished(npc, 0, 39, true));
        decide(targets[0]);

        prepare(3);
        check(addAttackDesire(npc, targets[2], -1, TIME));
        decide(targets[2]);
        check(removeAttack(npc, targets[2]));
        decide(targets[0]);
        blockAttackForMoveAroundRing(npc, targets[0]);
        decide(targets[1]);
        releaseBlockedAttack(npc);
        decide(targets[0]);

        // In both builds, read 1 prunes the target and read 2 checks the root.
        // Change combat state at the following read, immediately before handoff.
        prepare(3);
        targets[0].intervene = () -> targets[0].setDead(true);
        decide(targets[1]);
        check(!removeAttack(npc, targets[0]));
        prepare(3);
        targets[0].intervene = () -> check(addAttackDesire(npc, targets[1], 4000, TIME));
        decide(targets[1]);
        prepare(3);
        targets[0].intervene = () -> blockAttackForMoveAroundRing(npc, targets[0]);
        decide(targets[1]);

        prepare(3);
        boostExecutedAttack(npc, targets[0]);
        check(addAttackDesire(npc, targets[1], 300, TIME));
        decide(targets[0]);
        check(addAttackDesire(npc, targets[1], 2, TIME));
        decide(targets[1]);
        System.out.println("PASS NPC selection, attack boost, retargeting, pending event, immediate attack, skill acceptance and rejection, target retirement and blocking");
    }
    static void run() throws Exception {
        select = CNpcAI.class.getDeclaredMethod("selectAction", l1j.server.server.model.Instance.CNPC.class);
        select.setAccessible(true);
        var world = CWorld.getInstance();
        npc = new Probe(780000);
        for (int i = 0; i < targets.length; i++) {
            targets[i] = new Probe(780001+i);
            world.storeObject(targets[i]);
        }
        try { count(1); count(8); count(97); variants(); }
        finally {
            clear(npc);
            for (var t : targets) world.removeObject(t);
        }
    }
    public static void main(String[] args) {
        try { run(); } catch (Throwable t) { t.printStackTrace(); System.exit(1); }
        System.exit(0);
    }
}
