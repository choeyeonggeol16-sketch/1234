// 대상을 추적하는 NPC의 이동과 추적 중단을 처리한다.
package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CCastleGuard;
import l1j.server.server.model.Instance.CGuard;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.ai.core.PathFinder;
import l1j.server.server.model.ai.core.PathNodeWorld;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.npc.ai.AstarProvider;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.shared.GameRandom;

public final class CNpcMoveToTargetAction {

    private static final int PATH_FAIL_LIMIT = 30;
    private static final int TARGET_CLEAR_DISTANCE = 40;
    private static final byte RESULT_PATH_FAILED = 5;
    private static final byte RESULT_TARGET_TOO_FAR = 6;
    private static final long PATH_FAIL_DISPATCH_DELAY_MS = 1_000L;
    private static final long DYNAMIC_BLOCK_RETRY_MS = 300L;
    private static final long MELEE_POSITION_RETRY_MS = 1_000L;
    private static final int RESERVED_SLOT_BLOCK_RETRY_LIMIT = 3;
    private static final long RESERVED_SLOT_CLAIM_MS = 6_000L;
    private static final long FAILED_MELEE_POSITION_COOLDOWN_MS = 2_000L;
    private static final long PASSING_INTENT_MS = 6_000L;

    private static final int[] DX =
            { 0, 1, 1, 1, 0, -1, -1, -1 };
    private static final int[] DY =
            { -1, -1, 0, 1, 1, 1, 0, -1 };

    private static final WorldCollisionHash COLLISION =
            WorldCollisionHash.getInstance();

    private CNpcMoveToTargetAction() {
    }

    public static void set(
            final CNPC creature,
            final byte pendingAction) {

        if (creature == null) {
            return;
        }

        final CCreature currentTarget = creature.getTarget();
        if (CNpcController.currentAction(creature)
                    == CNpcController.ACTION_MOVE_TO_TARGET
                && currentTarget != null
                && currentTarget.getId() != 0
                && creature._moveTargetId == currentTarget.getId()) {
            CNpcController.pendingAction(creature, pendingAction);
            return;
        }

        CNpcController.set(
                creature,
                CNpcController.ACTION_MOVE_TO_TARGET,
                pendingAction);

        onStart(creature);
    }

    public static void onStart(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        final int pathFindFailCount =
                creature._pathFindFailCount;

        if (creature instanceof CMonster) {
            final CMonster monster = (CMonster) creature;
            AbandonObsoleteAttackLeader(monster, creature.getTarget());
        }

        SetMoving.clearPassingDestination(creature);
        SetMoving.clear(creature);
        CNpcMoveToTargetWaitAction.clear(creature);
        CNpcMoveAction.resetMoveBlockedState(creature);

        creature._pathFindFailCount =
                pathFindFailCount;
    }

    public static byte onTick(
            final CNPC creature,
            final CCreature target,
            final boolean tryCombatAbility) {
        return onTick(creature, target, tryCombatAbility,
                CNpcController.ACTION_MOVE_TO_TARGET);
    }

    static byte onTick(
            final CNPC creature,
            final CCreature target,
            final boolean tryCombatAbility,
            final byte expectedAction) {

        final int actionGeneration = creature.npcActionGeneration();

        if (creature instanceof CMonster monster
                && target != null && creature.getTarget() == target) {
            discardObsoleteAttackSlot(monster, target);
        }

        if (target == null || creature.isDead()
                || creature.getTarget() != target) {
            return CNpcController.RESULT_INVALID;
        }

        if (creature instanceof CMonster) {
            if (target.getMapId() != creature.getMapId()) {
                return CNpcController.RESULT_INVALID;
            }

            final int targetDistance =
                    creature.getTileLineDistance(target);

            if (targetDistance >= TARGET_CLEAR_DISTANCE) {
                return RESULT_TARGET_TOO_FAR;
            }
        }

        if (!CMoveToTargetActionBase.validTarget(creature, target)) {
            return CNpcController.RESULT_INVALID;
        }

        if (creature instanceof CMonster) {
            CDesirePQ.boostExecutedAttack((CMonster) creature, target);
        }

        if (tryCombatAbility
                && CNpcAttackAction.tryCombatAbility(
                        creature,
                        target)) {

            return CNpcController.RESULT_RUNNING;
        }

        if (creature.isAttackPosition(
                target,
                creature.getAttackRange())) {

            creature._pathFindFailCount = 0;
            return CNpcController.RESULT_DONE;
        }

        if (!creature.isMovable()) {
            return CNpcController.RESULT_INVALID;
        }

        if (!CCreatureSkillMod.CanMoveNpc(creature)) {
            creature._pathFindFailCount = 0;
            return CNpcController.RESULT_RUNNING;
        }

        if (CNpcMoveToTargetAction.tryMoveToTargetTeleport(
                creature,
                target)) {
            return CNpcController.RESULT_RUNNING;
        }

        final int desiredDistance =
                CMoveToTargetActionBase.computeDistance(creature, target);

        if (creature instanceof CMonster) {
            final CMonster monster =
                    (CMonster) creature;

            final byte resumeResult =
                    SetMoving(
                            monster,
                            target,
                            actionGeneration);

            if (resumeResult >= 0) {
                return resumeResult;
            }

            final long passing = SetMoving.getPassingDestination(
                    monster, target, System.currentTimeMillis());
            if (passing != SetMoving.NO_POS) {
                final byte result = stepPassingDestination(monster, target, actionGeneration,
                        expectedAction, SetMoving.unpackX(passing), SetMoving.unpackY(passing));
                if (result >= 0) return result;
            }
        }

        if (creature.isDead() || creature.getTarget() != target
                || creature.npcActionGeneration() != actionGeneration
                || CNpcController.currentAction(creature) != expectedAction) {
            return CNpcController.RESULT_INVALID;
        }

        final int stepBeforeX = creature.getX();
        final int stepBeforeY = creature.getY();
        final byte move =
                expectedAction == CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE
                        ? SetMoving.tickRelative(creature, target, desiredDistance)
                        : SetMoving.tick(creature, target, desiredDistance);

        if (move == SetMoving.RUNNING
                && (creature.getX() != stepBeforeX || creature.getY() != stepBeforeY)
                && creature instanceof CMonster
                && creature.getTarget() == target
                && creature.npcActionGeneration() == actionGeneration
                && CNpcController.currentAction(creature) == expectedAction) {
            final CMonster monster = (CMonster) creature;
            monster.onChaseStep(monster._moveLocalAstar);
            UpdateAttackLeaderRelated(monster, target);
            if (SetMoving.reportChaseStep(monster, target,
                    stepBeforeX, stepBeforeY, creature.getX(), creature.getY())) {
                SetMoving.clear(monster);
                if (CMoveToTargetRelativeAction.GetMeleeAttackPosition(monster, target)) {
                    monster._pathFindFailCount = 0;
                    return CNpcController.RESULT_RUNNING;
                }
                final int h = monster.targetDirection(target.getX(), target.getY());
                final int bx = monster.getX() + (h >= 0 && h < 8 ? DX[h] : 0);
                final int by = monster.getY() + (h >= 0 && h < 8 ? DY[h] : 0);
                CDesirePQ.blockAttackForMoveAround(monster, target, bx, by);
                monster._pathFindFailCount = 0;
                CNpcController.think(monster);
                return CNpcController.RESULT_RUNNING;
            }
        }

        if (move == SetMoving.DYNAMIC_BLOCKED) {
            creature._pathFindFailCount = 0;

            if (creature instanceof CMonster) {
                final CMonster monster =
                        (CMonster) creature;

                int blockedHeading =
                        creature._moveSide;

                if (blockedHeading < 0
                        || blockedHeading >= 8) {
                    blockedHeading =
                            creature.targetDirection(
                                    target.getX(),
                                    target.getY());
                }

                int blockedX = creature.getX();
                int blockedY = creature.getY();

                if (blockedHeading >= 0
                        && blockedHeading < 8) {
                    blockedX += DX[blockedHeading];
                    blockedY += DY[blockedHeading];
                }

                final byte passing = tryPassBlockedChase(
                        monster, target, actionGeneration, expectedAction);
                if (passing >= 0) return passing;

                if (CDesirePQ.GetTopDesire(
                        monster,
                        target.getId()) != null) {

                    CDesirePQ.blockAttackForMoveAround(
                            monster,
                            target,
                            blockedX,
                            blockedY);

                    CNpcController.rethinkNow(creature);
                    return CNpcController.RESULT_RUNNING;
                }

                if (NpcEventFactory.addBlockedBodyAttackDesire(
                        monster, target, blockedX, blockedY,
                        System.currentTimeMillis()) != null) {

                    CDesirePQ.blockAttackForMoveAround(
                            monster, target, blockedX, blockedY);
                    CNpcController.rethinkNow(creature);
                    return CNpcController.RESULT_RUNNING;
                }

                if (desiredDistance == 1
                        && isMeleeAttackRingFull(monster, target)) {
                    CDesirePQ.blockAttackForMoveAroundRing(
                            monster, target);
                    SetMoving.clear(monster);
                    CNpcController.sleep(creature, DYNAMIC_BLOCK_RETRY_MS);
                    CNpcController.think(creature);
                    return CNpcController.RESULT_RUNNING;
                }

                CDesirePQ.blockAttackForMoveAround(
                        monster,
                        target,
                        blockedX,
                        blockedY);

                CNpcController.sleep(
                        creature,
                        DYNAMIC_BLOCK_RETRY_MS);

                CNpcController.think(creature);
                return CNpcController.RESULT_RUNNING;
            }

            if (isPetFamily(creature)
                    && tryPetFamilyRetargetWhenBlocked(
                            creature,
                            target)) {

                creature._pathFindFailCount = 0;
                CNpcController.think(creature);
                return CNpcController.RESULT_RUNNING;
            }

            CNpcController.sleep(
                    creature,
                    DYNAMIC_BLOCK_RETRY_MS);
            return CNpcController.RESULT_RUNNING;
        }

        if (move == SetMoving.PATH_FAILED) {
            if (isGuard(creature)) {
                creature._pathFindFailCount = 0;
                return RESULT_PATH_FAILED;
            }

            if (creature instanceof CMonster) {
                final CMonster monster = (CMonster) creature;
                if (creature._pathFindFailCount % 3 == 0) {
                    final byte passing = tryPassBlockedChase(
                            monster, target, actionGeneration, expectedAction);
                    if (passing >= 0) return passing;
                }
                final int heading = creature.targetDirection(target.getX(), target.getY());
                if (heading >= 0 && heading < 8) {
                    final int x = creature.getX() + DX[heading];
                    final int y = creature.getY() + DY[heading];
                    final int block = COLLISION.testStep((short) creature.getMapId(),
                            x, y, creature.getId());
                    if (block == WorldCollisionHash.MOVE_NPC
                            || block == WorldCollisionHash.MOVE_PC
                            || block == WorldCollisionHash.MOVE_RESERVED) {
                        creature._pathFindFailCount = 0;
                        CDesirePQ.blockAttackForMoveAround(monster, target, x, y);
                        CNpcController.sleep(creature, DYNAMIC_BLOCK_RETRY_MS);
                        CNpcController.think(creature);
                        return CNpcController.RESULT_RUNNING;
                    }
                }
            }

            final int failCount = ++creature._pathFindFailCount;

            if (failCount <= PATH_FAIL_LIMIT) {
                return CNpcController.RESULT_RUNNING;
            }

            if (isPetFamily(creature)
                    && tryPetFamilyRetargetWhenBlocked(
                            creature,
                            target)) {

                creature._pathFindFailCount = 0;
                CNpcController.think(creature);
                return CNpcController.RESULT_RUNNING;
            }

            creature._pathFindFailCount = 0;
            return RESULT_PATH_FAILED;
        }

        creature._pathFindFailCount = 0;

        if (move == SetMoving.RUNNING) {
            return CNpcController.RESULT_RUNNING;
        }

        if (move == SetMoving.AT_DISTANCE) {
            if (creature instanceof CMonster monster && monster.getAttackRange() == 1) {
                if (monster.isDead() || !CNpcController.ownsTargetAction(
                        monster, target, actionGeneration, expectedAction)) {
                    return CNpcController.RESULT_INVALID;
                }
                if (monster.isAttackPosition(target, 1)) return CNpcController.RESULT_DONE;
                if (CMoveToTargetRelativeAction.GetMeleeAttackPosition(monster, target)) {
                    final byte step = SetMoving(monster, target, actionGeneration);
                    if (step >= 0) return step;
                }
                if (monster.isDead() || !CNpcController.ownsTargetAction(
                        monster, target, actionGeneration, expectedAction)) {
                    return CNpcController.RESULT_INVALID;
                }
                CNpcController.sleep(monster, MELEE_POSITION_RETRY_MS);
                return CNpcController.RESULT_RUNNING;
            }
            CNpcMoveToTargetWaitAction.set(
                    creature,
                    target,
                    desiredDistance,
                    CNpcController.pendingAction(
                            creature));

            return CNpcController.RESULT_RUNNING;
        }

        return CNpcController.RESULT_INVALID;
    }

    public static void onEnd(
            final CNPC creature,
            final CCreature target,
            final byte result) {
        onEnd(creature, target, result,
                CNpcController.ACTION_MOVE_TO_TARGET);
    }

    static void onEnd(
            final CNPC creature,
            final CCreature target,
            final byte result,
            final byte expectedAction) {

        if (creature == null
                || CNpcController.currentAction(creature) != expectedAction) {
            return;
        }

        if (creature.getTarget() != target) {
            if (creature instanceof CMonster && target != null) {
                final CMonster monster =
                        (CMonster) creature;
                if (monster._desireResumeAttackTargetId == target.getId()) {
                    clearReservedAttackSlot(monster);
                }
            }
            return;
        }

        final int generation = creature.npcActionGeneration();
        switch (result) {
        case RESULT_TARGET_TOO_FAR:
        case RESULT_PATH_FAILED:
            SetMoving.clear(creature);
            CNpcMoveToTargetWaitAction.clear(creature);
            CNpcMoveAction.resetMoveBlockedState(creature);

            if (creature instanceof CMonster && target != null) {
                if (creature.getTarget() == target) {
                    creature.targetRemove(target);
                } else {
                    CDesirePQ.removeAttack(
                            (CMonster) creature, target);
                    creature.GetHateInfoListOrEmpty().RemoveByCreature(target);
                }
            } else if ((creature instanceof CGuard
                    || creature instanceof CCastleGuard)
                    && target != null) {
                creature.tagertClear();
            }

            CNpcController.pendingAction(
                    creature,
                    CNpcController.ACTION_NONE);

            CNpcController.sleep(
                    creature,
                    PATH_FAIL_DISPATCH_DELAY_MS);

            CNpcController.think(creature);
            return;

        case CNpcController.RESULT_DONE:
            clearBlocked(creature);
            CNpcController.doPendingAction(
                    creature);

            if (CNpcController.currentAction(creature)
                    == CNpcController.ACTION_ATTACK
                    && creature.getTarget() == target
                    && CMoveToTargetActionBase.validTarget(creature, target)
                    && creature.isAttackPosition(
                            target,
                            creature.getAttackRange())
                    && CNpcController.ownsTargetAction(
                            creature, target, generation, CNpcController.ACTION_ATTACK)) {

                CNpcAttackAction.basicAttack(creature, target);
            }
            return;

        case CNpcController.RESULT_INVALID:
            clearBlocked(creature);

            final boolean valid = CMoveToTargetActionBase.validTarget(creature, target);
            if (!CNpcController.ownsTargetAction(creature, target, generation, expectedAction)) {
                return;
            }
            if (!valid) {
                creature.tagertClear();
            } else {
                CNpcController.think(creature);
            }
            return;

        case CNpcController.RESULT_RUNNING:
        case CNpcController.RESULT_BLOCKED:
        case CNpcController.RESULT_STOP:
        default:
            return;
        }
    }

    public static void onInterrupted(
            final CNPC creature,
            final boolean enteringWait) {

        if (creature == null) {
            return;
        }
        if (creature instanceof CMonster) {
            final CMonster monster = (CMonster) creature;
            AbandonObsoleteAttackLeader(monster, creature.getTarget());
            clearReservedAttackSlot(monster);
        }
        SetMoving.clearPassingDestination(creature);
        if (!enteringWait) {
            SetMoving.clear(creature);
            CNpcMoveToTargetWaitAction.clear(creature);
            CNpcMoveAction.resetMoveBlockedState(creature);
        }
    }

    public static boolean handleBlocked(
            final CNPC creature,
            final CCreature target) {

        return !CMoveToTargetActionBase.validTarget(creature, target)
                || target != creature._target;
    }

    public static void onBlockDecayHate(
            final CNPC creature) {
    }

    public static void clearBlocked(
            final CNPC creature) {

        if (creature == null) {
            return;
        }

        if (creature instanceof CMonster) {
            final CMonster monster =
                    (CMonster) creature;

            clearReservedAttackSlot(monster);
            CDesirePQ.releaseBlockedAttack(monster);
        }

        SetMoving.clearPassingDestination(creature);
        SetMoving.clear(creature);
        CNpcMoveToTargetWaitAction.clear(creature);
        CNpcMoveAction.resetMoveBlockedState(creature);
        creature._pathFindFailCount = 0;
    }

    private static byte tryPassBlockedChase(
            final CMonster monster,
            final CCreature target,
            final int generation,
            final byte expectedAction) {
        if (monster.isDead() || monster.getTarget() != target
                || monster.npcActionGeneration() != generation
                || CNpcController.currentAction(monster) != expectedAction) {
            return CNpcController.RESULT_INVALID;
        }
        if (CMoveToTargetRelativeAction.GetMeleeAttackPosition(monster, target)) {
            final byte result = SetMoving(monster, target, generation);
            if (result >= 0) return result;
        }
        if (monster.isDead() || monster.getTarget() != target
                || monster.npcActionGeneration() != generation
                || CNpcController.currentAction(monster) != expectedAction) {
            return CNpcController.RESULT_INVALID;
        }
        final int tx = target.getX();
        final int ty = target.getY();
        final PathFinder pathFinder = AstarProvider.get();
        final long preferred = target.GetPassingPosOnSight(
                monster, tx, ty, pathFinder.targetPassingPositions(),
                pathFinder.leaderPassingPositions());
        if (preferred == PathNodeWorld.NO_PATH) return -1;
        final int x = PathNodeWorld.unpackX(preferred);
        final int y = PathNodeWorld.unpackY(preferred);
        if ((x == tx && y == ty)
                || (x == monster.getX() && y == monster.getY())
                || !COLLISION.canEnter(
                        (short) monster.getMapId(), x, y, monster.getId())) {
            return -1;
        }
        if (monster.isDead() || monster.getTarget() != target
                || target.isDead() || target.getCurrentHp() <= 0
                || target.getMapId() != monster.getMapId()
                || target.getX() != tx || target.getY() != ty
                || monster.npcActionGeneration() != generation
                || CNpcController.currentAction(monster) != expectedAction) {
            return CNpcController.RESULT_INVALID;
        }
        SetMoving.setPassingDestination(monster, target,
                x, y, System.currentTimeMillis() + PASSING_INTENT_MS);
        return stepPassingDestination(monster, target, generation, expectedAction, x, y);
    }

    private static byte stepPassingDestination(final CMonster monster, final CCreature target,
            final int generation, final byte expectedAction, final int x, final int y) {
        final int beforeX = monster.getX();
        final int beforeY = monster.getY();
        if (beforeX == x && beforeY == y) {
            SetMoving.clearPassingDestination(monster);
            return -1;
        }
        final byte code = SetMoving.tickToPoint(monster, x, y);
        if (monster.isDead() || monster.getTarget() != target
                || monster.npcActionGeneration() != generation
                || CNpcController.currentAction(monster) != expectedAction) {
            SetMoving.clearPassingDestination(monster);
            return CNpcController.RESULT_INVALID;
        }
        if (code == SetMoving.RUNNING) {
            if (beforeX != monster.getX() || beforeY != monster.getY()) {
                monster.onChaseStep(false);
                UpdateAttackLeaderRelated(monster, target);
            }
            return CNpcController.RESULT_RUNNING;
        }
        SetMoving.clearPassingDestination(monster);
        if (code == SetMoving.AT_DISTANCE) return -1;
        CNpcController.sleep(monster, DYNAMIC_BLOCK_RETRY_MS);
        return CNpcController.RESULT_RUNNING;
    }

    private static byte reblockReservedChase(final CMonster monster,
            final CCreature target, final int generation, final boolean stepped) {
        if (monster.npcActionGeneration() != generation || monster.getTarget() != target)
            return CNpcController.RESULT_RUNNING;
        if (monster.isDead() || monster.isDestroyed() || monster.getCurrentHp() <= 0
                || !CMoveToTargetActionBase.validTarget(monster, target)) return CNpcController.RESULT_INVALID;
        if (monster.isAttackPosition(target, monster.getAttackRange()))
            return stepped ? CNpcController.RESULT_RUNNING : CNpcController.RESULT_DONE;
        CDesirePQ.blockAttackForMoveAroundRing(monster, target);
        if (!stepped) CNpcController.sleep(monster, DYNAMIC_BLOCK_RETRY_MS);
        CNpcController.think(monster);
        return CNpcController.RESULT_RUNNING;
    }

    private static byte SetMoving(
            final CMonster monster,
            final CCreature target,
            final int actionGeneration) {

        int packed = monster._desireResumeAttackPos;

        if (packed == 0
                || monster._desireResumeAttackTargetId
                        != target.getId()) {

            if (packed != 0
                    || monster._desireResumeAttackTargetId != 0) {

                clearReservedAttackSlot(monster);
            }

            return -1;
        }

        int slotX = (packed >>> 16) & 0xffff;
        int slotY = packed & 0xffff;

        if (monster._desireResumeAttackTerrain != monster.getMap()
                || monster._desireResumeAttackTargetPos
                        != (((target.getX() & 0xffff) << 16)
                            | (target.getY() & 0xffff))
                || target.getMapId() != monster.getMapId()
                || Math.max(
                        Math.abs(slotX - target.getX()),
                        Math.abs(slotY - target.getY())) != 1
                || !CMoveToTargetActionBase.isUsableMeleeSlot(target, slotX, slotY)) {

            clearReservedAttackSlot(monster);
            return -1;
        }

        if (!COLLISION.reserveNpcMove(
                monster._desireResumeAttackTerrain,
                slotX,
                slotY,
                monster.getId(),
                RESERVED_SLOT_CLAIM_MS)) {

            clearReservedAttackSlot(monster);
            return -1;
        }

        final int oldX = monster.getX();
        final int oldY = monster.getY();
        final int tx = target.getX();
        final int ty = target.getY();
        byte move = SetMoving.tickToReservedAttackSlot(
                monster, target, tx, ty, slotX, slotY, actionGeneration);
        if (move == SetMoving.DYNAMIC_BLOCKED
                && monster.npcActionGeneration() == actionGeneration
                && monster.getTarget() == target && monster._desireResumeAttackPos == packed
                && monster.getX() == oldX && monster.getY() == oldY
                && target.getX() == tx && target.getY() == ty) {
            final PathFinder scannedRoute = AstarProvider.get();
            if (CMoveToTargetRelativeAction.GetMeleeAttackPosition(monster, target, scannedRoute)) {
                packed = monster._desireResumeAttackPos;
                slotX = packed >>> 16;
                slotY = packed & 0xffff;
                move = SetMoving.tickToReservedAttackSlot(
                        monster, target, tx, ty, slotX, slotY, actionGeneration, scannedRoute);
            }
        }

        final boolean stepped = oldX != monster.getX()
                || oldY != monster.getY();
        if (monster._desireResumeAttackPos != packed
                || monster._desireResumeAttackTargetId != target.getId()) {
            if (monster._desireResumeAttackPos != 0)
                return CNpcController.RESULT_RUNNING;
            return reblockReservedChase(monster, target, actionGeneration, stepped);
        }
        if (monster.isDead() || monster.getCurrentHp() <= 0
                || !CMoveToTargetActionBase.validTarget(monster, target)
                || monster.getTarget() != target
                || monster._desireResumeAttackTargetPos
                        != (((target.getX() & 0xffff) << 16)
                            | (target.getY() & 0xffff))
                || target.getMapId() != monster.getMapId()
                || Math.max(Math.abs(slotX - target.getX()),
                            Math.abs(slotY - target.getY())) != 1) {
            clearReservedAttackSlot(monster);
            return reblockReservedChase(monster, target, actionGeneration, stepped);
        }

        if (move == SetMoving.RUNNING
                && (oldX != monster.getX() || oldY != monster.getY())) {
            UpdateAttackLeaderRelated(monster, target);
            monster._desireResumeAttackBlockedRetries = 0;
            monster._pathFindFailCount = 0;
            if (SetMoving.reportChaseStep(monster, target,
                    oldX, oldY, monster.getX(), monster.getY())) {
                CMoveToTargetRelativeAction.rejectMeleeAttackPosition(
                        monster, target, slotX, slotY,
                        System.currentTimeMillis() + FAILED_MELEE_POSITION_COOLDOWN_MS);
                clearReservedAttackSlot(monster);
                return reblockReservedChase(monster, target, actionGeneration, true);
            }
            return CNpcController.RESULT_RUNNING;
        }

        if (move == SetMoving.DYNAMIC_BLOCKED || move == SetMoving.RUNNING) {
            if (++monster._desireResumeAttackBlockedRetries
                    < RESERVED_SLOT_BLOCK_RETRY_LIMIT) {
                CNpcController.sleep(monster, DYNAMIC_BLOCK_RETRY_MS);
                monster._pathFindFailCount = 0;
                return CNpcController.RESULT_RUNNING;
            }
            CMoveToTargetRelativeAction.rejectMeleeAttackPosition(
                    monster, target, slotX, slotY,
                    System.currentTimeMillis() + FAILED_MELEE_POSITION_COOLDOWN_MS);
            clearReservedAttackSlot(monster);
            return reblockReservedChase(monster, target, actionGeneration, false);
        }

        if (move == SetMoving.AT_DISTANCE) {
            final boolean attackable = monster.isAttackPosition(
                    target, monster.getAttackRange());
            if (!attackable) {
                CMoveToTargetRelativeAction.rejectMeleeAttackPosition(
                        monster, target, slotX, slotY,
                        System.currentTimeMillis() + FAILED_MELEE_POSITION_COOLDOWN_MS);
            }
            clearReservedAttackSlot(monster);
            monster._pathFindFailCount = 0;
            return attackable ? CNpcController.RESULT_DONE
                    : reblockReservedChase(monster, target, actionGeneration, stepped);
        }

        clearReservedAttackSlot(monster);
        return reblockReservedChase(monster, target, actionGeneration, stepped);
    }

    private static void discardObsoleteAttackSlot(
            final CMonster monster,
            final CCreature target) {
        final int packed = monster._desireResumeAttackPos;
        if (packed == 0) {
            if (monster._desireResumeAttackTargetId != 0) {
                clearReservedAttackSlot(monster);
            }
            return;
        }
        final int x = (packed >>> 16) & 0xffff;
        final int y = packed & 0xffff;
        if (monster.isDead() || monster.getCurrentHp() <= 0
                || target == null || !CMoveToTargetActionBase.validTarget(monster, target)
                || monster._desireResumeAttackTargetId != target.getId()
                || monster._desireResumeAttackTargetPos
                        != (((target.getX() & 0xffff) << 16)
                            | (target.getY() & 0xffff))
                || monster._desireResumeAttackTerrain != monster.getMap()
                || Math.max(Math.abs(x - target.getX()),
                            Math.abs(y - target.getY())) != 1
                || !CMoveToTargetActionBase.isUsableMeleeSlot(target, x, y)) {
            clearReservedAttackSlot(monster);
        }
    }

    static void clearReservedAttackSlot(
            final CMonster monster) {

        final int packed =
                monster._desireResumeAttackPos;

        if (packed != 0) {
            COLLISION.cancelNpcMove(
                    monster._desireResumeAttackTerrain,
                    (packed >>> 16) & 0xffff,
                    packed & 0xffff,
                    monster.getId());
        }

        monster._desireResumeAttackTargetId = 0;
        monster._desireResumeAttackTargetPos = 0;
        monster._desireResumeAttackPos = 0;
        monster._desireResumeAttackTerrain = null;
        monster._desireResumeAttackBlockedRetries = 0;
    }

    private static void AbandonObsoleteAttackLeader(
            final CMonster monster, final CCreature currentTarget) {
        final int oldId = monster._ncAttackLeaderTargetId;
        if (oldId == 0 || (currentTarget != null && oldId == currentTarget.getId())) {
            return;
        }
        final CWorldObject object = CWorld.getInstance()
                .findObject(oldId);
        if (object instanceof CCreature) {
            ((CCreature) object).AbandonAttackLeaderOf(monster);
        }
        monster._ncAttackLeaderTargetId = 0;
    }

    private static void UpdateAttackLeaderRelated(
            final CMonster monster, final CCreature target) {
        if (target == null || monster.isDead() || monster.getCurrentHp() <= 0
                || !monster.isMovable() || monster.getTarget() != target
                || monster.getMapId() != target.getMapId()) {
            return;
        }
        AbandonObsoleteAttackLeader(monster, target);
        final int position = monster.GetMyPositionFrom(target);
        final int existingId = target.GetAttackLeaderId(position);
        if (existingId == monster.getId()) {
            monster._ncAttackLeaderTargetId = target.getId();
            return;
        }
        if (existingId != 0) {
            final CWorldObject object = CWorld.getInstance()
                    .findObject(existingId);
            if (object instanceof CMonster) {
                final CMonster previous = (CMonster) object;
                if (previous != monster && !previous.isDead()
                        && previous.getCurrentHp() > 0 && previous.isMovable()
                        && previous.getTarget() == target
                        && previous.getMapId() == target.getMapId()
                        && !monster.IsCloserThan(previous, target)) {
                    return;
                }
            }
        }
        if (target.SetAttackLeaderRelated(monster, existingId)) {
            monster._ncAttackLeaderTargetId = target.getId();
        }
    }

    private static boolean isMeleeAttackRingFull(
            final CMonster monster,
            final CCreature target) {

        if (monster == null
                || target == null
                || target.getMap() == null
                || target.getMapId() != monster.getMapId()) {

            return false;
        }

        final short mapId =
                (short) monster.getMapId();

        final int tx = target.getX();
        final int ty = target.getY();

        for (int heading = 0;
             heading < 8;
             heading++) {

            final int x = tx + DX[heading];
            final int y = ty + DY[heading];

            if (!CMoveToTargetActionBase.isUsableMeleeSlot(
                    target,
                    x,
                    y)) {

                return false;
            }

            if (COLLISION.canEnter(
                    mapId,
                    x,
                    y,
                    monster.getId())) {

                return false;
            }
        }

        return true;
    }

    private static boolean tryPetFamilyRetargetWhenBlocked(
            final CNPC creature,
            final CCreature currentTarget) {

        if (!isPetFamily(creature)
                || currentTarget == null
                || currentTarget != creature._target) {

            return false;
        }

        final CCreature candidate =
                findNearestHatedTarget(
                        creature,
                        currentTarget);

        if (candidate == null) {
            return false;
        }

        creature._target = candidate;

        SetMoving.clear(creature);
        CNpcMoveToTargetWaitAction.clear(creature);
        CNpcMoveAction.resetMoveBlockedState(creature);
        creature._pathFindFailCount = 0;

        return true;
    }

    private static CCreature findNearestHatedTarget(
            final CNPC creature,
            final CCreature currentTarget) {

        final CCreature master = creature.getMaster();

        if (master == null) {
            return null;
        }

        CCreature best = null;
        int bestDistance = Integer.MAX_VALUE;

        for (CWorldObject obj : creature.getKnownObjects()) {
            if (!(obj instanceof CMonster)) {
                continue;
            }

            final CMonster candidate =
                    (CMonster) obj;

            if (candidate == currentTarget
                    || candidate.isDead()
                    || candidate.getCurrentHp() <= 0
                    || candidate.getMapId() != creature.getMapId()
                    || candidate.GetHateInfoListOrEmpty().GetHateValue(master) <= 0) {
                continue;
            }

            final int distance =
                    creature.getTileLineDistance(candidate);

            if (distance >= bestDistance) {
                continue;
            }

            best = candidate;
            bestDistance = distance;
        }

        return best;
    }

    private static boolean isPetFamily(
            final CNPC creature) {

        return creature instanceof CSummon
                || creature instanceof CPet;
    }

    private static boolean isGuard(
            final CNPC creature) {

        return creature instanceof CGuard
                || creature instanceof CCastleGuard;
    }

    public static boolean tryMoveToTargetTeleport(
            final CNPC npc,
            final CCreature target) {
        if (!CMoveToTargetActionBase.validTarget(npc, target) || npc.getTarget() != target
                || !npc.getNpcTemplate().is_teleport()
                || npc.getCurrentMp() < 10) {
            return false;
        }

        final int distance = npc.getTileDistance(target);
        if (npc.firstFound && distance > 3 && distance < 15) {
            if (TeleportToUser(npc, target)) {
                npc.firstFound = false;
                return true;
            }
        }

        return 20 > GameRandom.nextInt(100)
                && distance > 6 && distance < 15
                && TeleportToUser(npc, target);
    }

    private static boolean TeleportToUser(CNPC npc, CCreature target) {
        if (!CMoveToTargetActionBase.validTarget(npc, target) || npc.getTarget() != target) return false;
        if (!npc.nearTeleport(target.getX(), target.getY())) return false;
        OnTeleport(npc);
        return true;
    }

    private static void OnTeleport(CNPC npc) {
        clearBlocked(npc);
        SetMoving.clearActionMoveState(npc);
    }
}
