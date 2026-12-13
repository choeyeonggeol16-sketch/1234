// 대상에게 접근할 자리가 날 때까지 NPC의 대기 상태를 관리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;

public final class CNpcMoveToTargetWaitAction {

    private static final long START_WAIT_MS = 777L;
    private static final long HOLD_WAIT_MS = 555L;

    private CNpcMoveToTargetWaitAction() {
    }

    public static void set(
            final CNPC creature,
            final CCreature target,
            final int savedDistance,
            final byte pendingAction) {

        if (creature == null || target == null) {
            return;
        }

        final int distance = Math.max(0, savedDistance);
        if (CNpcController.currentAction(creature)
                    == CNpcController.ACTION_MOVE_TO_TARGET_WAIT
                && creature.getTarget() == target
                && creature._waitTargetId == target.getId()
                && creature._waitDistance == distance
                && creature._waitPendingAction == pendingAction) {
            return;
        }

        creature._waitTargetId = target.getId();
        creature._waitDistance = distance;
        creature._waitPendingAction = pendingAction;

        CNpcController.set(
                creature,
                CNpcController.ACTION_MOVE_TO_TARGET_WAIT,
                pendingAction);

        onStart(creature);
    }

    public static void onStart(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        CNpcController.sleep(
                creature,
                START_WAIT_MS);
    }

    public static byte onTick(
            final CNPC creature,
            final CCreature target) {

        if (creature == null) {
            return CNpcController.RESULT_INVALID;
        }

        if (CNpcController.currentAction(creature)
                != CNpcController.ACTION_MOVE_TO_TARGET_WAIT) {
            return CNpcController.RESULT_RUNNING;
        }
        final int generation = creature.npcActionGeneration();
        if (!CMoveToTargetActionBase.validTarget(creature, target)
                || creature.getTarget() != target
                || creature._waitTargetId != target.getId()) {
            return CNpcController.RESULT_INVALID;
        }

        final long dx =
                (long) target.getX() - creature.getX();
        final long dy =
                (long) target.getY() - creature.getY();
        final long distance2 = dx * dx + dy * dy;
        final long saved = Math.max(0, creature._waitDistance);
        final boolean withinSavedDistance = distance2 <= saved * saved;
        final boolean attackPositionOpened = withinSavedDistance
                && creature instanceof CMonster
                && creature.isAttackPosition(target, creature.getAttackRange());
        final boolean hold = withinSavedDistance && !attackPositionOpened;
        final boolean sameMap = !hold && target.getMapId() == creature.getMapId();

        if (creature.isDead()
                || creature._waitTargetId != target.getId()
                || creature.getTarget() != target
                || CNpcController.currentAction(creature)
                    != CNpcController.ACTION_MOVE_TO_TARGET_WAIT
                || creature.npcActionGeneration() != generation) {
            return CNpcController.RESULT_RUNNING;
        }

        if (hold) {
            CNpcController.sleep(
                    creature,
                    HOLD_WAIT_MS);
            return CNpcController.RESULT_RUNNING;
        }

        final byte pending = creature._waitPendingAction;
        clear(creature);
        if (sameMap) {
            CMoveToTargetRelativeAction.set(creature, target, pending);
        } else {
            CNpcMoveToTargetAction.set(creature, pending);
        }

        return CNpcController.RESULT_RUNNING;
    }

    public static void onEnd(
            final CNPC creature,
            final CCreature target,
            final byte result) {

        if (creature == null
                || result != CNpcController.RESULT_INVALID
                || CNpcController.currentAction(creature)
                        != CNpcController.ACTION_MOVE_TO_TARGET_WAIT) {
            return;
        }

        final CCreature current = creature.getTarget();
        final int waitingFor = creature._waitTargetId;
        if (current != null && current != target) {
            if (waitingFor == current.getId()) {
                return;
            }
            CNpcController.rethinkNow(creature);
            return;
        }

        if (current != null && waitingFor != current.getId()) {
            CNpcController.rethinkNow(creature);
            return;
        }

        clear(creature);
        if (current == target) {
            creature.tagertClear();
        } else {
            CNpcController.rethinkNow(creature);
        }
    }

    public static void clear(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        creature._waitTargetId = 0;
        creature._waitDistance = 0;
        creature._waitPendingAction =
                CNpcController.ACTION_NONE;
    }
}
