// NPC의 행동 요청을 받아 실행 시점과 진행 상태를 관리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CCastleGuard;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.npc.ai.CNPCServer;

public final class CNpcController {

    public static final byte ACTION_NONE           = -1;
    public static final byte ACTION_THINK          = 0;
    public static final byte ACTION_STAND          = 1;
    public static final byte ACTION_MOVE           = 2;
    public static final byte ACTION_FOLLOW_MASTER  = 3;
    public static final byte ACTION_FOLLOW_GROUP   = 4;
    public static final byte ACTION_GET_ITEM       = 5;
    public static final byte ACTION_MOVE_TO_TARGET = 6;
    public static final byte ACTION_ATTACK         = 7;
    public static final byte ACTION_ESCAPE         = 8;
    public static final byte ACTION_NOTHING        = 9;
    public static final byte ACTION_COMPANION      = 10;
    public static final byte ACTION_MOVE_TO_TARGET_WAIT = 11;
    public static final byte ACTION_MOVE_AROUND_NATIVE  = 12;
    public static final byte ACTION_USE_SKILL = 13;
    public static final byte ACTION_MOVE_TO_TARGET_RELATIVE = 14;
    public static final byte ACTION_MOVE_TO_POINT = 15;
    public static final byte ACTION_MOVE_TO_OBJECT = 16;
    public static final byte ACTION_MOVE_SUPER_POINT = 17;

    public static final byte RESULT_RUNNING = 0;
    public static final byte RESULT_DONE    = 1;
    public static final byte RESULT_BLOCKED = 2;
    public static final byte RESULT_INVALID = 3;
    public static final byte RESULT_STOP    = 4;

    private static final long BASE_TICK_MS = 100L;

    private CNpcController() {
    }

    public static void submit(
            final CNPC creature,
            final byte action) {

        submit(creature, action, ACTION_NONE);
    }

    public static void submit(
            final CNPC creature,
            final byte action,
            final byte pendingAction) {

        if (creature == null) {
            return;
        }

        if (creature.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE) {
            return;
        }

        creature.npcActionClaimCadence();

        CIOThreadCallback.getInstance()
                .submitNpcAction(
                        creature,
                        action,
                        pendingAction);
    }

    public static void acceptFromAi(
            final CNPC creature,
            final byte action,
            final byte pendingAction) {

        if (creature != null) acceptFromAi(creature, action, pendingAction, creature.npcActionAdmissionEpoch());
    }

    public static void acceptFromAi(CNPC creature, byte action, byte pendingAction, int admissionEpoch) {
        if (creature == null || creature.npcActionAdmissionEpoch() != admissionEpoch) return;
        int generation = creature.npcActionGeneration();
        try {
            if (!creature.aiEngineIsRunning()
                    || creature.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE) {
                creature.npcActionReleaseCadence();
                return;
            }

            if (dMoveTo.isReturningHome(creature)
                    && action != ACTION_MOVE_TO_POINT) {
                return;
            }

            if (action == ACTION_THINK && currentAction(creature) == ACTION_MOVE_AROUND_NATIVE) {
                if (creature instanceof CMonster monster && CDesirePQ.isActive(monster)
                        && CDesirePQ.isMoveAroundTop(monster, System.currentTimeMillis())) {
                    return;
                }
                generation = creature.npcActionNextGeneration();
                if (creature.npcActionAdmissionEpoch() != admissionEpoch) return;
                CMoveAroundAction.onEnd(creature, RESULT_DONE);
                creature.npcActionReleaseCadence();
                creature._nextAllowedTickMs = System.currentTimeMillis();
                CNPCServer.getInstance().wake(creature);
                return;
            }

            generation = creature.npcActionNextGeneration();
            if (creature.npcActionAdmissionEpoch() != admissionEpoch) return;
            applySubmittedAction(creature, action, pendingAction);
            runOwnerTick(creature, generation, System.currentTimeMillis(), false);
        } catch (RuntimeException failure) {
            CNPCServer.getInstance().recoverActionFailure(creature, generation, admissionEpoch, failure);
        }
    }

    public static void TimerExpired(
            final CNPC creature,
            final int generation) {

        if (creature == null
                || generation != creature.npcActionGeneration()
                || !creature.aiEngineIsRunning()) {
            return;
        }

        final int admissionEpoch = creature.npcActionAdmissionEpoch();
        try {
            if (currentAction(creature) == ACTION_THINK) {
                creature.npcActionReleaseCadence();
                creature._nextAllowedTickMs = System.currentTimeMillis();
                CNPCServer.getInstance().wake(creature);
                return;
            }
            runOwnerTick(creature, generation, System.currentTimeMillis(), true);
        } catch (RuntimeException failure) {
            CNPCServer.getInstance().recoverActionFailure(creature, generation, admissionEpoch, failure);
        }
    }

    public static boolean tick(
            final CNPC creature,
            final long nowMs) {

        if (creature == null) {
            return true;
        }

        if (creature instanceof CMonster monster && nowMs < monster.initialAiDeadlineMs()) {
            return false;
        }
        return executeAction(creature, creature.npcActionGeneration(), nowMs);
    }

    private static void runOwnerTick(
            final CNPC creature,
            final int generation,
            final long nowMs,
            final boolean runLegacyPreflight) {

        if (creature == null
                || generation != creature.npcActionGeneration()
                || !creature.aiEngineIsRunning()) {
            return;
        }

        // Even an explicitly submitted action must wait out the initial AI deadline.
        if (creature instanceof CMonster monster) {
            final long startAt = monster.initialAiDeadlineMs();
            if (nowMs < startAt) {
                CIOThreadCallback.getInstance().scheduleNpcActionTimer(
                        creature, generation, startAt - nowMs);
                return;
            }
        }

        if (creature.waitingForOwnerTeleport()) {
            armNext(creature, generation, nowMs);
            return;
        }

        if (SetMoving.debugTraceActor(creature)) {
            System.out.println(
                    "[CHASE-OWNER] t=" + nowMs
                    + " actor=" + creature.getId()
                    + " action=" + CNpcController.currentAction(creature)
                    + " preflight=" + runLegacyPreflight
                    + " sleepBefore=" + creature.getSleepTime()
                    + " pos=" + creature.getX() + "," + creature.getY());
        }

        if (runLegacyPreflight) {
            final byte pre = CNpcAI.beforeActionTick(creature, nowMs);
            if (generation != creature.npcActionGeneration()) return;

            if (pre == CNpcAI.PRE_STOP) {
                creature.npcActionInvalidateGeneration();
                CNpcAI.stopFromController(creature);
                return;
            }

            if (pre == CNpcAI.PRE_WAIT) {
                armNext(creature, generation, nowMs);
                return;
            }

            if (pre == CNpcAI.PRE_RETHINK) {
                creature.npcActionReleaseCadence();
                creature._nextAllowedTickMs = nowMs;
                CNPCServer.getInstance().wake(creature);
                return;
            }
        } else {
            if (creature.isCastingSkill()) {
                creature.setSleepTime(200L);
                armNext(creature, generation, nowMs);
                return;
            }

            final int paralysisTime = creature.getParalysisTime();
            if (paralysisTime > 0) {
                creature.setSleepTime(paralysisTime);
                creature.setParalysisTime(0);
                creature.setParalyzed(false);
                armNext(creature, generation, nowMs);
                return;
            }

            if (!CCreatureSkillMod.CanActNpc(creature)) {

                creature.setSleepTime(200L);
                armNext(creature, generation, nowMs);
                return;
            }
        }

        if (CNpcController.currentAction(creature) == ACTION_THINK) {
            armNext(creature, generation, nowMs);
            return;
        }

        final boolean stop = executeAction(creature, generation, nowMs);

        if (stop) {
            if (generation != creature.npcActionGeneration()) return;
            creature.npcActionInvalidateGeneration();
            creature.npcActionReleaseCadence();
            CNpcAI.stopFromController(creature);
            return;
        }

        armNext(creature, generation, nowMs);
    }

    private static void armNext(
            final CNPC creature,
            final int generation,
            final long nowMs) {

        if (creature == null
                || generation != creature.npcActionGeneration()
                || !creature.aiEngineIsRunning()) {
            return;
        }

        final long delay =
                Math.max(
                        creature.getSleepTime(),
                        BASE_TICK_MS);

        if (SetMoving.debugTraceActor(creature)) {
            System.out.println(
                    "[CHASE-SCHED] t=" + nowMs
                    + " actor=" + creature.getId()
                    + " action=" + CNpcController.currentAction(creature)
                    + " sleep=" + creature.getSleepTime()
                    + " delay=" + delay
                    + " pos=" + creature.getX() + "," + creature.getY());
        }

        creature._nextAllowedTickMs = nowMs + delay;

        CIOThreadCallback.getInstance()
                .scheduleNpcActionTimer(
                        creature,
                        generation,
                        delay);
    }

    private static void applySubmittedAction(
            final CNPC creature,
            final byte action,
            final byte pendingAction) {

        if (action != ACTION_FOLLOW_GROUP && action != ACTION_THINK
                && creature.getMobGroupInfo() != null) {
            dMoveFormation.clearIfActive(creature);
        }
        switch (action) {
        case ACTION_USE_SKILL:
            set(creature, ACTION_USE_SKILL);
            return;

        case ACTION_ATTACK:
            CNpcAttackAction.set(creature);
            return;

        case ACTION_MOVE_TO_TARGET:
            CNpcMoveToTargetAction.set(
                    creature,
                    pendingAction);
            return;

        case ACTION_MOVE_TO_TARGET_RELATIVE:
            CMoveToTargetRelativeAction.set(creature, creature.getTarget(), pendingAction);
            return;

        case ACTION_MOVE_TO_TARGET_WAIT:
            CNpcMoveToTargetWaitAction.set(
                    creature,
                    creature.getTarget(),
                    Math.max(1, creature.getAttackRange()),
                    pendingAction);
            return;

        case ACTION_MOVE_SUPER_POINT:
            set(creature, ACTION_MOVE_SUPER_POINT);
            CNpcMoveAction.invalidatePath(creature);
            return;

        case ACTION_MOVE_AROUND_NATIVE:
            CMoveAroundAction.set(creature);
            return;

        case ACTION_ESCAPE:
            CEscapeAction.set(creature);
            return;

        case ACTION_GET_ITEM:
            CNpcGetItemAction.set(creature);
            return;

        case ACTION_FOLLOW_MASTER:
        case ACTION_FOLLOW_GROUP:
        case ACTION_MOVE:
        case ACTION_MOVE_TO_POINT:
        case ACTION_MOVE_TO_OBJECT:
            CNpcMoveAction.set(creature, action);
            return;

        case ACTION_STAND:
            CStandAction.set(creature);
            return;

        case ACTION_NOTHING:
            CNothingAction.set(creature);
            return;

        case ACTION_COMPANION:
            set(creature, ACTION_COMPANION);
            return;

        case ACTION_THINK:
        default:
            think(creature);
            return;
        }
    }

    private static boolean stillOwnsAction(CNPC creature, int generation, byte action) {
        return generation == creature.npcActionGeneration() && action == currentAction(creature);
    }

    static boolean ownsTargetAction(CNPC creature, CCreature target, int generation, byte action) {
        return creature.getTarget() == target && stillOwnsAction(creature, generation, action);
    }

    private static boolean executeAction(
            final CNPC creature,
            final int generation,
            final long nowMs) {

        final byte current = currentAction(creature);
        switch (current) {
        case ACTION_ATTACK:
        case ACTION_MOVE_TO_TARGET:
        case ACTION_MOVE_TO_TARGET_RELATIVE:
        case ACTION_MOVE_TO_TARGET_WAIT:
        case ACTION_ESCAPE:
            creature.onTarget();
            return false;

        case ACTION_USE_SKILL:
            dUseSkill.onDesireTick(creature);
            return false;

        case ACTION_MOVE_SUPER_POINT:
            dMoveSuperPoint.onTick(creature, nowMs);
            return false;

        case ACTION_MOVE_AROUND_NATIVE: {
            final byte result =
                    CMoveAroundAction.onTick(creature);

            if (result != RESULT_RUNNING && stillOwnsAction(creature, generation, current)) {
                CMoveAroundAction.onEnd(
                        creature,
                        result);
            }
            return false;
        }

        case ACTION_GET_ITEM: {
            final byte result = CNpcGetItemAction.onTick(creature);

            if (result != RESULT_RUNNING && stillOwnsAction(creature, generation, current)) {
                CNpcGetItemAction.onEnd(
                        creature,
                        result);
            }
            return false;
        }

        case ACTION_FOLLOW_MASTER:
        case ACTION_FOLLOW_GROUP:
        case ACTION_MOVE:
        case ACTION_MOVE_TO_POINT:
        case ACTION_MOVE_TO_OBJECT: {
            final byte result = CNpcMoveAction.onTick(
                    creature,
                    current);

            if (result == RESULT_RUNNING || !stillOwnsAction(creature, generation, current)) {
                return false;
            }
            CNpcMoveAction.onEnd(creature, current, result);

            return result == RESULT_INVALID
                    && current != ACTION_MOVE_TO_POINT
                    && current != ACTION_MOVE_TO_OBJECT;
        }

        case ACTION_STAND: {
            final byte result = CStandAction.onTick(creature);

            if (result != RESULT_RUNNING && stillOwnsAction(creature, generation, current)) {
                CStandAction.onEnd(
                        creature,
                        result);
            }
            return false;
        }

        case ACTION_NOTHING: {
            if (CStandAction.isGuard(creature)
                    && (creature.hasPendingHate() || creature.getTarget() != null)) {
                rethinkNow(creature);
                return false;
            }
            final byte result = CNothingAction.onTick(creature);
            if (CStandAction.isGuard(creature)
                    && (creature.hasPendingHate() || creature.getTarget() != null)) {
                rethinkNow(creature);
                return false;
            }

            if (result != RESULT_RUNNING) {
                CNothingAction.onEnd(
                        creature,
                        result);
            }

            return result == RESULT_STOP
                    || result == RESULT_INVALID;
        }

        case ACTION_COMPANION: {
            final boolean stop = creature.noTarget();
            if (!stillOwnsAction(creature, generation, current)) {
                return false;
            }
            if (stop) {

                if ((creature instanceof CGuard
                        || creature instanceof CCastleGuard)
                        && creature.hasPendingHate()) {

                    think(creature);
                    return false;
                }

                CNothingAction.set(creature);

                final byte result = CNothingAction.onTick(creature);

                if ((creature instanceof CGuard
                        || creature instanceof CCastleGuard)
                        && creature.hasPendingHate()) {

                    think(creature);
                    return false;
                }

                if (result != RESULT_RUNNING) {
                    CNothingAction.onEnd(creature, result);
                }

                return result == RESULT_STOP
                        || result == RESULT_INVALID;
            }

            think(creature);
            return false;
        }

        case ACTION_THINK:
        default:
            return false;
        }
    }

    public static void executeTargetAction(
            final CNPC creature,
            final CCreature target) {

        if (creature == null || target == null) {
            think(creature);
            return;
        }
        if (creature.isDead()
                || creature.getCurrentHp() <= 0
                || creature.getHiddenStatus()
                        != CNPC.HIDDEN_STATUS_NONE) {
            think(creature);
            return;
        }

        if (creature.getTarget() != target) {
            return;
        }

        final byte action = CNpcController.currentAction(creature);

        if (action == ACTION_ESCAPE) {
            executeEscapeAction(creature, target);
            return;
        }

        final int generation = creature.npcActionGeneration();
        final boolean flee = !creature.isActionable() && creature.isMovable();
        if (!ownsTargetAction(creature, target, generation, action)) return;
        if (flee) {
            CEscapeAction.set(creature);
            executeEscapeAction(creature, target);
            return;
        }

        if (action == ACTION_ATTACK) {
            executeAttackAction(creature, target);
            return;
        }

        if (action == ACTION_MOVE_TO_TARGET) {
            executeMoveToTargetAction(creature, target, true);
            return;
        }

        if (action == ACTION_MOVE_TO_TARGET_RELATIVE) {
            CMoveToTargetRelativeAction.tick(creature, target);
            return;
        }

        if (action == ACTION_MOVE_TO_TARGET_WAIT) {
            executeMoveToTargetWaitAction(creature, target);
            return;
        }

        CNpcMoveToTargetAction.set(creature, ACTION_ATTACK);
        executeMoveToTargetAction(creature, target, true);
    }

    private static void executeEscapeAction(
            final CNPC creature,
            final CCreature target) {

        final int generation = creature.npcActionGeneration();
        final byte result = CEscapeAction.onTick(creature, target);

        if (result != RESULT_RUNNING && ownsTargetAction(creature, target, generation, ACTION_ESCAPE)) {
            CEscapeAction.onEnd(
                    creature,
                    target,
                    result);
        }
    }

    private static void executeAttackAction(
            final CNPC creature,
            final CCreature target) {

        final int generation = creature.npcActionGeneration();
        final byte result = CNpcAttackAction.onTick(creature, target);

        if (result != RESULT_RUNNING && stillOwnsAction(creature, generation, ACTION_ATTACK)) {
            CNpcAttackAction.onEnd(
                    creature,
                    target,
                    result);
        }
    }

    private static void executeMoveToTargetAction(
            final CNPC creature,
            final CCreature target,
            final boolean tryCombatAbility) {

        final int generation = creature.npcActionGeneration();
        final byte result = CNpcMoveToTargetAction.onTick(
                creature,
                target,
                tryCombatAbility);

        if (result != RESULT_RUNNING && stillOwnsAction(creature, generation, ACTION_MOVE_TO_TARGET)) {
            CNpcMoveToTargetAction.onEnd(
                    creature,
                    target,
                    result);
        }
    }

    private static void executeMoveToTargetWaitAction(
            final CNPC creature,
            final CCreature target) {

        final int generation = creature.npcActionGeneration();
        final byte result =
                CNpcMoveToTargetWaitAction.onTick(
                        creature,
                        target);

        if (result != RESULT_RUNNING && stillOwnsAction(creature, generation, ACTION_MOVE_TO_TARGET_WAIT)) {
            CNpcMoveToTargetWaitAction.onEnd(
                    creature,
                    target,
                    result);
        }
    }

    public static void set(
            final CNPC creature,
            final byte action) {

        if (creature == null) {
            return;
        }

        transitionFrom(creature, action);
        CNpcController.currentAction(creature, action);
        CNpcController.pendingAction(creature, ACTION_NONE);
    }

    public static void set(
            final CNPC creature,
            final byte action,
            final byte pendingAction) {

        if (creature == null) {
            return;
        }

        transitionFrom(creature, action);
        CNpcController.currentAction(creature, action);
        CNpcController.pendingAction(creature, pendingAction);
    }

    private static void transitionFrom(
            final CNPC creature,
            final byte nextAction) {

        final byte previous = CNpcController.currentAction(creature);
        if (previous == nextAction) {
            return;
        }
        if (previous == ACTION_MOVE_TO_TARGET
                || previous == ACTION_MOVE_TO_TARGET_RELATIVE) {
            CNpcMoveToTargetAction.onInterrupted(
                    creature,
                    nextAction == ACTION_MOVE_TO_TARGET_WAIT);
            if (previous == ACTION_MOVE_TO_TARGET_RELATIVE) {
                CMoveToTargetRelativeAction.clear(creature);
            }
        } else if (previous == ACTION_MOVE_SUPER_POINT) {
            CNpcMoveAction.invalidatePath(creature);
            if (creature._moveSuperPointContext != null) {
                creature._moveSuperPointContext.resumeAt = 0;
                creature._moveSuperPointContext.blocked = 0;
            }
        } else if (previous == ACTION_MOVE_AROUND_NATIVE) {
            CMoveAroundAction.onInterrupted(creature);
        } else if (previous == ACTION_GET_ITEM) {
            CNpcGetItemAction.onInterrupted(creature);
        } else if (previous == ACTION_FOLLOW_GROUP && nextAction != ACTION_THINK) {
            dMoveFormation.clearIfActive(creature);
        } else if (previous == ACTION_MOVE_TO_TARGET_WAIT) {
            CNpcMoveToTargetWaitAction.clear(creature);
        } else if ((previous == ACTION_MOVE_TO_POINT
                    || previous == ACTION_MOVE_TO_OBJECT)
                && nextAction != ACTION_MOVE_TO_POINT
                && nextAction != ACTION_MOVE_TO_OBJECT
                && creature._scriptMoveMapId != -1) {
            CNpcMoveAction.clearScriptMove(creature);
        }
    }

    public static void doPendingAction(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        final byte pending = CNpcController.pendingAction(creature);

        if (pending != ACTION_NONE) {
            CNpcController.pendingAction(creature, ACTION_NONE);

            if (pending == ACTION_ATTACK) {
                CNpcAttackAction.set(creature);
            } else {
                set(creature, pending);
            }
            return;
        }

        think(creature);
    }

    public static void think(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        transitionFrom(creature, ACTION_THINK);
        CNpcController.pendingAction(creature, ACTION_NONE);
        CNpcController.currentAction(creature, ACTION_THINK);
    }

    public static void rethinkNow(final CNPC creature) {
        if (creature == null) {
            return;
        }
        think(creature);
        creature.npcActionInvalidateGeneration();
        creature.npcActionReleaseCadence();
        creature._nextAllowedTickMs = System.currentTimeMillis();
        CNPCServer.getInstance().wake(creature);
    }

    public static void cancelFromAi(final CNPC creature) {
        if (creature == null) {
            return;
        }

        creature.npcActionInvalidateGeneration();
        creature.npcActionReleaseCadence();

        CNpcMoveToTargetAction.clearBlocked(creature);
        CNpcMoveToTargetWaitAction.clear(creature);
        CMoveToTargetRelativeAction.clear(creature);
        SetMoving.clearActionMoveState(creature);
        if (CNpcController.currentAction(creature) == ACTION_MOVE_AROUND_NATIVE) {
            CMoveAroundAction.onInterrupted(creature);
        } else if (CNpcController.currentAction(creature) == ACTION_GET_ITEM) {
            CNpcGetItemAction.onInterrupted(creature);
        } else if ((CNpcController.currentAction(creature) == ACTION_MOVE_TO_POINT
                        || CNpcController.currentAction(creature) == ACTION_MOVE_TO_OBJECT)
                && creature._scriptMoveMapId != -1) {
            CNpcMoveAction.clearScriptMove(creature);
        } else {
            SetMoving.clear(creature);
        }
        CNpcController.pendingAction(creature, ACTION_NONE);
        CNpcController.currentAction(creature, ACTION_THINK);

        if (creature.isDead() && !creature.isDestroyed()) {
            CSkillAction2.resetAllSkillUseCount(creature);
            if (!creature.isDeathProcessing()) {
                synchronized (creature) {
                    if (creature.isDead() && !creature.isDestroyed()
                            && !creature.isDeathProcessing()) {
                        creature.allTargetClear();
                    }
                }
            }
        }
    }

    public static boolean isCombatAction(final byte action) {
        return action == ACTION_MOVE_TO_TARGET
                || action == ACTION_MOVE_TO_TARGET_RELATIVE
                || action == ACTION_MOVE_TO_TARGET_WAIT
                || action == ACTION_ATTACK
                || action == ACTION_USE_SKILL
                || action == ACTION_ESCAPE;
    }

    public static byte currentAction(final CNPC npc) {
        return npc._aiAction;
    }

    public static void currentAction(
            final CNPC npc,
            final byte action) {
        npc._aiAction = action;
    }

    public static byte pendingAction(final CNPC npc) {
        return npc._pendingAiAction;
    }

    public static void pendingAction(
            final CNPC npc,
            final byte action) {
        npc._pendingAiAction = action;
    }

    public static void sleep(
            final CNPC npc,
            final long sleepTime) {
        npc.setSleepTime(sleepTime);
    }
}
