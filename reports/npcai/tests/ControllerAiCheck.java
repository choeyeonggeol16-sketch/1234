import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CItemList;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.npc.ai.action.CNpcMoveToTargetWaitAction;
import l1j.server.server.templates.CEtcItem;
import l1j.server.server.templates.CNPCClassConst;
import static l1j.server.server.model.npc.ai.action.CNpcController.*;

/** Deterministic callback interleavings on one thread. No timers, database or live targets. */
public final class ControllerAiCheck {
    private static final boolean fixed = Boolean.getBoolean("rkern.npcai");
    private static int id = 1001;
    private static int scenarios, stale;

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
    private static void observe(String name, boolean preserved) {
        scenarios++;
        if (!preserved) stale++;
        if (preserved != fixed) throw new AssertionError(name + " preserved=" + preserved);
    }
    private static CNPCClassConst template() {
        var t = new CNPCClassConst();
        t.set_level(10);
        t.set_hp(100);
        t.set_name("NPC");
        t.set_nameid("NPC");
        t.setImpl("CNPC");
        return t;
    }
    private static void init(CNPC npc) {
        npc.setId(id++);
        npc.setMap((short)0);
        npc.setX(32768);
        npc.setY(32768);
        npc.setSleepTime(398L);
        npc._nextAllowedTickMs = 99000L;
        npc.npcActionNextGeneration();
    }
    private static boolean owns(CNPC npc, byte action, byte pending) {
        return currentAction(npc) == action && pendingAction(npc) == pending;
    }
    static final class Actor extends CNPC {
        Runnable callback;
        boolean stop;
        int calls;
        Actor() { super(template()); init(this); }
        @Override public boolean isActionable() { return true; }
        @Override public boolean noTarget() {
            calls++;
            if (callback != null) callback.run();
            return stop;
        }
        @Override public boolean noTargetMaster() { return noTarget(); }
        @Override public void onTargetItem() {
            _targetItem = null;
            noTarget();
        }
    }
    private static void idle() {
        for (byte action : new byte[]{ACTION_COMPANION, ACTION_FOLLOW_MASTER}) {
            for (boolean stop : new boolean[]{true, false}) {
                var normal = new Actor();
                set(normal, action);
                normal.stop = stop;
                check(tick(normal, 5000L) == stop);
                check(normal.calls == 1 && owns(normal, stop ? ACTION_NOTHING : ACTION_THINK, ACTION_NONE));
                if (action == ACTION_FOLLOW_MASTER && !stop) continue;
                var npc = new Actor();
                set(npc, action);
                npc.stop = stop;
                npc.callback = () -> set(npc, ACTION_MOVE_TO_TARGET, ACTION_ATTACK);
                boolean stopped = tick(npc, 5000L);
                check(npc.calls == 1 && npc.getSleepTime() == 398L && npc._nextAllowedTickMs == 99000L);
                observe("inline replacement " + action + "/" + stop,
                        !stopped && owns(npc, ACTION_MOVE_TO_TARGET, ACTION_ATTACK));
            }
        }
        var npc = new Actor();
        set(npc, ACTION_COMPANION);
        npc.stop = true;
        npc.callback = () -> {
            npc.npcActionNextGeneration();
            set(npc, ACTION_COMPANION, ACTION_STAND);
        };
        boolean stopped = tick(npc, 5000L);
        check(npc.calls == 1);
        observe("same action", !stopped && owns(npc, ACTION_COMPANION, ACTION_STAND));
        var retired = new Actor();
        retired.setAiRunning(true);
        retired.npcActionClaimCadence();
        int oldGeneration = retired.npcActionGeneration();
        retired.stop = true;
        retired.callback = () -> cancelFromAi(retired);
        acceptFromAi(retired, ACTION_COMPANION, ACTION_NONE);
        check(retired.calls == 1 && !retired.npcActionOwnsCadence());
        check(retired.npcActionGeneration() == oldGeneration + 2);
        TimerExpired(retired, oldGeneration + 1);
        check(retired.calls == 1 && retired._nextAllowedTickMs == 99000L);
        observe("cancellation", owns(retired, ACTION_THINK, ACTION_NONE));
        retired.setAiRunning(false);
        System.out.println("PASS ordinary companion/follow hooks run once, STOP and THINK preserved");
    }
    private static void item() throws Exception {
        var ground = CWorld.getInstance().getInventory(32768, 32768, (short)0);
        var field = CInventory.class.getDeclaredField("_items");
        field.setAccessible(true);
        var items = (CItemList)field.get(ground);
        var t = new CEtcItem();
        t.setItemId(501);
        var item = new CItem(t, 1);
        item.setId(id++);
        item.setMap((short)0);
        item.setX(32768);
        item.setY(32768);
        check(items.Push(item));
        try {
            for (boolean replace : new boolean[]{false, true}) {
                var npc = new Actor();
                set(npc, ACTION_GET_ITEM, ACTION_STAND);
                npc._targetItem = item;
                if (replace) npc.callback = () -> set(npc, ACTION_MOVE_TO_TARGET, ACTION_ATTACK);
                check(!tick(npc, 5000L) && npc.calls == 1 && npc._targetItem == null);
                if (replace) observe("item completion", owns(npc, ACTION_MOVE_TO_TARGET, ACTION_ATTACK));
                else check(owns(npc, ACTION_STAND, ACTION_NONE));
            }
        } finally {
            check(items.Pop(item));
        }
        System.out.println("PASS ground item hook and normal pending action consumed once");
    }
    private static void stand() {
        class Guard extends CGuard {
            Guard() { super(template()); init(this); }
            @Override public boolean isMovable() {
                set(this, ACTION_MOVE_TO_TARGET, ACTION_ATTACK);
                return true;
            }
        }
        var npc = new Guard();
        npc._target = new Actor();
        set(npc, ACTION_STAND);
        check(!tick(npc, 5000L));
        observe("guard stand", owns(npc, ACTION_MOVE_TO_TARGET, ACTION_ATTACK));
    }
    // The old target validity read returns INVALID exactly as a successor takes ownership.
    static final class Target extends CNPC {
        Runnable beforeReturn;
        Target() { super(template()); init(this); }
        @Override public boolean isDead() {
            if (beforeReturn == null) return super.isDead();
            var callback = beforeReturn;
            beforeReturn = null;
            callback.run();
            return true;
        }
    }
    private static void combat() {
        for (byte action : new byte[]{ACTION_ATTACK, ACTION_ESCAPE, ACTION_MOVE_TO_TARGET, ACTION_MOVE_TO_TARGET_WAIT}) {
            var npc = new Actor();
            var target = new Target();
            npc._target = target;
            if (action == ACTION_MOVE_TO_TARGET_WAIT) {
                CNpcMoveToTargetWaitAction.set(npc, target, 2, ACTION_ATTACK);
                check(npc.getSleepTime() == 777L);
                executeTargetAction(npc, target);
                check(npc.getSleepTime() == 555L && owns(npc, action, ACTION_ATTACK));
            } else set(npc, action);
            int initial = npc.npcActionGeneration();
            target.beforeReturn = () -> {
                npc.npcActionNextGeneration();
                if (action == ACTION_MOVE_TO_TARGET_WAIT)
                    CNpcMoveToTargetWaitAction.set(npc, target, 3, ACTION_STAND);
                else set(npc, action, ACTION_STAND);
            };
            executeTargetAction(npc, target);
            check(target.beforeReturn == null && npc.npcActionGeneration() == initial + 1);
            observe("combat " + action, owns(npc, action, ACTION_STAND) && npc.getTarget() == target);
            if (fixed && action == ACTION_MOVE_TO_TARGET_WAIT)
                check(npc._waitTargetId == target.getId() && npc._waitDistance == 3 && npc.getSleepTime() == 777L);
            var normal = new Actor();
            normal._target = target;
            if (action == ACTION_MOVE_TO_TARGET_WAIT)
                CNpcMoveToTargetWaitAction.set(normal, target, 2, ACTION_ATTACK);
            else set(normal, action);
            target.setDead(true);
            executeTargetAction(normal, target);
            check(owns(normal, ACTION_THINK, ACTION_NONE) && normal.getTarget() == null);
        }
        System.out.println("PASS invalid ATTACK, ESCAPE, chase and WAIT cleanup plus 777/555 ms WAIT cadence");
    }
    public static void main(String[] args) {
        try {
            idle();
            item();
            stand();
            combat();
            check(stale == (fixed ? 0 : scenarios));
            System.out.printf("OBSERVATION controller staleCompletions=%d injected=%d%n", stale, scenarios);
        } catch (Throwable failure) {
            failure.printStackTrace();
            System.exit(1);
        }
        System.exit(0);
    }
}
