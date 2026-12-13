import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.npc.ai.action.CMoveToTargetRelativeAction;
import l1j.server.server.model.npc.ai.action.CNpcMoveToTargetAction;
import l1j.server.server.model.npc.ai.action.CNpcMoveToTargetWaitAction;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.action.CNpcController.*;

/** Deterministic owner interleavings. No damage, networking, server timers or sleeps. */
public final class ChaseLifetimeCheck {
    static final boolean fixed = Boolean.getBoolean("rkern.lifetime2");
    static int id = 1001, stale, scenarios, extraAttacks;
    static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
    static void observe(String label, boolean preserved) {
        scenarios++;
        if (!preserved) stale++;
        if (preserved != fixed) throw new AssertionError(label + " preserved=" + preserved);
    }
    static CNPCClassConst template() {
        var t = new CNPCClassConst();
        t.set_hp(100);
        t.set_level(10);
        t.set_name("Chase");
        t.set_nameid("Chase");
        t.setImpl("CNPC");
        return t;
    }
    static final class Actor extends CNPC {
        Runnable onRange, onValidity, onMap;
        int mapReads, cancelAt, attacks;
        CCreature hit;
        Actor() {
            super(template());
            setId(id++);
            setMap((short)0);
            setX(32768);
            setY(32768);
            npcActionNextGeneration();
        }
        @Override public boolean isAttackPosition(CCreature target, int range) {
            if (onRange != null) {
                Runnable r = onRange;
                onRange = null;
                r.run();
            }
            return true;
        }
        @Override public void attackTarget(CCreature target) { attacks++; hit = target; }
        @Override public boolean isDead() {
            if (onValidity != null) {
                Runnable r = onValidity;
                onValidity = null;
                r.run();
                return true;
            }
            return super.isDead();
        }
        @Override public short getMapId() {
            if (onMap != null && ++mapReads == cancelAt) {
                Runnable r = onMap;
                onMap = null;
                r.run();
            }
            return super.getMapId();
        }
        void relative(Actor target, byte pending) {
            _target = target;
            CMoveToTargetRelativeAction.set(this, target, pending);
        }
        boolean chasing(Actor target, byte pending) {
            return _target == target && _relativeTargetId == target.getId()
                && _relativeMapId == target.getMapId()
                && currentAction(this) == ACTION_MOVE_TO_TARGET_RELATIVE && pendingAction(this) == pending;
        }
    }
    static void relative() {
        for (boolean request : new boolean[]{false, true}) {
            var npc = new Actor();
            var a = new Actor();
            var b = new Actor();
            npc.relative(a, ACTION_ATTACK);
            npc.relative(b, ACTION_STAND);
            check(npc.chasing(b, ACTION_STAND));
            int generation = npc.npcActionGeneration();
            npc.npcActionClaimCadence();
            npc._nextAllowedTickMs = 91000L;
            if (request) CMoveToTargetRelativeAction.set(npc, a, ACTION_ATTACK);
            else CMoveToTargetRelativeAction.tick(npc, a);
            observe("late relative " + request, npc.chasing(b, ACTION_STAND)
                    && npc.npcActionGeneration() == generation && npc.npcActionOwnsCadence()
                    && npc._nextAllowedTickMs == 91000L);
        }
        var npc = new Actor();
        var a = new Actor();
        var b = new Actor();
        npc.relative(a, ACTION_ATTACK);
        npc._target = b;
        CMoveToTargetRelativeAction.tick(npc, b);
        check(currentAction(npc) == ACTION_THINK && npc.getTarget() == b && npc._relativeTargetId == 0);
        System.out.println("PASS bound relative chase setup and unbound retarget rethink");
    }
    static void complete() {
        for (int mode=0; mode<4; mode++) {
            var npc = new Actor();
            var a = new Actor();
            var b = new Actor();
            npc._target = a;
            CNpcMoveToTargetAction.set(npc, ACTION_ATTACK);
            npc.onRange = switch(mode) {
                case 0 -> null;
                case 1 -> () -> cancelFromAi(npc);
                case 2 -> () -> npc._target = b;
                default -> () -> { npc.npcActionNextGeneration(); set(npc, ACTION_ATTACK); };
            };
            CNpcMoveToTargetAction.onEnd(npc, a, RESULT_DONE);
            check(npc.onRange == null);
            if (mode == 0) {
                check(npc.attacks == 1 && npc.hit == a && currentAction(npc) == ACTION_ATTACK);
            } else {
                check(npc.getTarget() == (mode == 2 ? b : a));
                check(currentAction(npc) == (mode == 1 ? ACTION_THINK : ACTION_ATTACK));
                observe("attack after ownership change " + mode, npc.attacks == 0);
                extraAttacks += npc.attacks;
            }
        }
        var npc = new Actor();
        var a = new Actor();
        var b = new Actor();
        npc._target = a;
        CNpcMoveToTargetAction.set(npc, ACTION_ATTACK);
        a.onValidity = () -> npc.relative(b, ACTION_STAND);
        CNpcMoveToTargetAction.onEnd(npc, a, RESULT_INVALID);
        check(a.onValidity == null);
        observe("invalid after successor", npc.chasing(b, ACTION_STAND));
        npc._target = a;
        CNpcMoveToTargetAction.set(npc, ACTION_ATTACK);
        a.setDead(true);
        CNpcMoveToTargetAction.onEnd(npc, a, RESULT_INVALID);
        check(npc.getTarget() == null && currentAction(npc) == ACTION_THINK);
        System.out.println("PASS normal chase attacks once and clears genuinely invalid target");
    }
    static void waitAction() {
        // Map read 1 validates the target, 2 chooses relative, 3 binds its goal.
        for (int cancelAt : new int[]{0, 2, 3}) {
            var npc = new Actor();
            var a = new Actor();
            npc._target = a;
            CNpcMoveToTargetWaitAction.set(npc, a, 2, ACTION_ATTACK);
            check(npc.getSleepTime() == 777);
            check(CNpcMoveToTargetWaitAction.onTick(npc, a) == RESULT_RUNNING);
            check(npc.getSleepTime() == 555);
            a.setX(32772);
            a.cancelAt = cancelAt;
            if (cancelAt != 0) a.onMap = () -> cancelFromAi(npc);
            check(CNpcMoveToTargetWaitAction.onTick(npc, a) == RESULT_RUNNING);
            check(a.onMap == null && npc._waitTargetId == 0);
            if (cancelAt != 0) observe("retired wait " + cancelAt, currentAction(npc) == ACTION_THINK
                    && npc._relativeTargetId == 0 && pendingAction(npc) == ACTION_NONE);
            else check(npc.chasing(a, ACTION_ATTACK));
        }
        System.out.println("PASS WAIT 777/555 ms and normal relative promotion");
    }
    public static void main(String[] args) {
        try {
            relative();
            complete();
            waitAction();
            System.out.printf("OBSERVATION chase staleResults=%d injected=%d staleAttackCalls=%d%n",
                    stale, scenarios, extraAttacks);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
