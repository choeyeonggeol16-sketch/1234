package l1j.server.server.model.npc.ai.action;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.ai.core.PathFinder;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.npc.ai.AstarProvider;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.CCreature;

public final class CMoveToTargetRelativeAction {
    private static final long OPEN_LANE_CLAIM_MAX_MS = 6_000L;
    private static final int[] DX = { 0, 1, 1, 1, 0, -1, -1, -1 };
    private static final int[] DY = { -1, -1, 0, 1, 1, 1, 0, -1 };
    private static final WorldCollisionHash COLLISION =
            WorldCollisionHash.getInstance();

    private CMoveToTargetRelativeAction() {
    }

    public static void set(
            final CNPC creature,
            final CCreature target,
            final byte pendingAction) {
        if (creature == null) return;
        final int generation = creature.npcActionGeneration();
        final byte previous = CNpcController.currentAction(creature);
        final int targetId = target == null ? 0 : target.getId();
        final short mapId = creature.getMapId();
        final boolean valid = target != null && targetId != 0 && target.getMapId() == mapId
                && creature.getTarget() == target;
        // WAIT may have been cancelled while resolving this relative goal.
        if (generation != creature.npcActionGeneration()
                || previous != CNpcController.currentAction(creature)) return;
        if (!valid) {
            if (!hasReplacement(creature, target)) {
                CNpcController.rethinkNow(creature);
            }
            return;
        }

        if (previous == CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE
                && creature._relativeTargetId == targetId
                && creature._relativeMapId == mapId) {
            CNpcController.pendingAction(creature, pendingAction);
            return;
        }

        CNpcController.set(creature,
                CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE,
                pendingAction);
        // Preserve existing chase movement/collision initialization.
        CNpcMoveToTargetAction.onStart(creature);
        creature._relativeTargetId = targetId;
        creature._relativeMapId = mapId;
    }

    public static void tick(
            final CNPC creature,
            final CCreature target) {
        if (creature == null || CNpcController.currentAction(creature)
                != CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE) {
            return;
        }

        final int generation = creature.npcActionGeneration();
        if (target == null || creature.getTarget() != target
                || target.getId() != creature._relativeTargetId
                || creature.getMapId() != creature._relativeMapId
                || target.getMapId() != creature._relativeMapId) {
            if (generation == creature.npcActionGeneration()
                    && CNpcController.currentAction(creature)
                        == CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE
                    && !hasReplacement(creature, target)) {
                CNpcController.rethinkNow(creature);
            }
            return;
        }

        final byte result = CNpcMoveToTargetAction.onTick(
                creature, target, true,
                CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE);
        if (result != CNpcController.RESULT_RUNNING
                && creature.npcActionGeneration() == generation
                && CNpcController.currentAction(creature)
                    == CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE
                && creature.getTarget() == target
                && creature._relativeTargetId == target.getId()
                && creature._relativeMapId == creature.getMapId()
                && creature._relativeMapId == target.getMapId()) {
            CNpcMoveToTargetAction.onEnd(
                    creature, target, result,
                    CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE);
        }
    }

    // An old request for A may arrive after B already owns a relative chase.
    // A changed target alone is insufficient: an unbound chase still needs THINK.
    private static boolean hasReplacement(final CNPC creature, final CCreature previous) {
        if (previous == null) return false;
        final CCreature current = creature.getTarget();
        return current != null && current != previous
                && CNpcController.currentAction(creature)
                    == CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE
                && creature._relativeTargetId == current.getId()
                && creature._relativeMapId == creature.getMapId()
                && creature._relativeMapId == current.getMapId();
    }

    static long getDestination(final int actorX,
                               final int actorY,
                               final int targetX,
                               final int targetY,
                               final int distance) {
        final long dx = (long) actorX - targetX;
        final long dy = (long) actorY - targetY;
        final double length = Math.sqrt((double) dx * dx + (double) dy * dy);
        if (length < 1.0e-9d || distance <= 0) {
            return ((long) targetX << 32) | (targetY & 0xffffffffL);
        }
        final double scale = (double) distance / length;
        final int x = targetX + (int) Math.round(dx * scale);
        final int y = targetY + (int) Math.round(dy * scale);
        return ((long) x << 32) | (y & 0xffffffffL);
    }

    /**
     * Check all eight melee positions from the current NPC position, not the
     * two sides of an obsolete blocked heading. Use a local static straight
     * test only; dynamic ownership is decided by one atomic reservation.
     */
    static boolean GetMeleeAttackPosition(
            final CMonster monster,
            final CCreature target) {

        if (monster.getMap() == null) {
            return false;
        }
        final int mx = monster.getX();
        final int my = monster.getY();
        final int tx = target.getX();
        final int ty = target.getY();
        // The router tries its local window first, then a larger reusable
        // window covering both actor and target. Do not reject by old 12-tile
        // distance before asking whether another entrance can be reached.
        final var terrain = monster.getMap();
        final short mapId = (short) terrain.getId();
        final int baseHeading = target.targetDirection(mx, my);
        final boolean clockwiseFirst =
                ((monster.getId() ^ target.getId()) & 1) == 0;

        // Fully occupied melee rings are common during mass pulls. Avoid a
        // 25x25 occupancy scan until a physically usable attack slot exists.
        int openSlotMask = 0;
        final long nowMs = System.currentTimeMillis();
        for (int h = 0; h < 8; h++) {
            final int x = tx + DX[h];
            final int y = ty + DY[h];
            if (CMoveToTargetActionBase.isUsableMeleeSlot(target, x, y)
                    && !CMoveToTargetRelativeAction.rejectedMeleeAttackPosition(
                            monster, target, x, y, nowMs)
                    && COLLISION.canEnter(mapId, x, y, monster.getId())) {
                openSlotMask |= 1 << h;
            }
        }
        if (openSlotMask == 0) {
            return false;
        }

        // Scan all currently usable ring candidates with the existing bounded
        // workspace. Expand only if the local window cannot reach any of them.
        final PathFinder pathFinder = AstarProvider.get();
        pathFinder.scanBodyRouteToMeleeRing(monster, tx, ty, openSlotMask);
        final boolean recovering = CNpcController.currentAction(monster)
                == CNpcController.ACTION_MOVE_AROUND_NATIVE
                && monster._desireBlockedAttackTargetId == target.getId();
        final int generation = monster.npcActionGeneration();

        int attempted = 0;
        // Admission is atomic per destination tile. If another monster claims
        // our preferred slot between canEnter() and reserveNpcMove(), try the
        // next eligible slot instead of stalling despite free neighboring tiles.
        for (int attempt = 0; attempt < 8; attempt++) {
            int bestHeading = -1;
            int bestDistance = Integer.MAX_VALUE;
            int bestTurn = Integer.MAX_VALUE;
            int bestX = 0;
            int bestY = 0;
            for (int heading = 0; heading < 8; heading++) {
                if ((openSlotMask & (1 << heading)) == 0
                        || (attempted & (1 << heading)) != 0) {
                    continue;
                }
                final int x = tx + DX[heading];
                final int y = ty + DY[heading];
                final int distance = pathFinder.bodyRouteDistanceTo(x, y);
                final int turn = ringTurnRank(
                        baseHeading, heading, clockwiseFirst);
                if (distance <= 0
                        || distance > bestDistance
                        || (distance == bestDistance && turn >= bestTurn)
                        || !CMoveToTargetActionBase.isUsableMeleeSlot(target, x, y)
                        || !COLLISION.canEnter(mapId, x, y, monster.getId())) {
                    continue;
                }
                bestHeading = heading;
                bestDistance = distance;
                bestTurn = turn;
                bestX = x;
                bestY = y;
            }
            if (bestHeading < 0) {
                return false;
            }
            attempted |= 1 << bestHeading;
            if (recovering) {
                pathFinder.scanBodyRoute(monster, bestX, bestY, true);
                final int distance = pathFinder.bodyRouteDistanceTo(bestX, bestY);
                if (distance <= 0 || hasCloserWaitingMonster(monster, target,
                        bestX, bestY, distance, pathFinder, nowMs)) {
                    pathFinder.scanBodyRouteToMeleeRing(monster, tx, ty, openSlotMask);
                    continue;
                }
                // The contender scans reuse this owner's BFS workspace.
                // Re-prove our own exact point route before reserving it.
                pathFinder.scanBodyRoute(monster, bestX, bestY, true);
                if (pathFinder.bodyRouteDistanceTo(bestX, bestY) <= 0) {
                    pathFinder.scanBodyRouteToMeleeRing(monster, tx, ty, openSlotMask);
                    continue;
                }
            }
            // The destination was computed for a snapshot of the target.
            // Never publish a claim after the target moved or the NPC died.
            if (monster.isDead() || monster.getCurrentHp() <= 0
                    || monster.getTarget() != target
                    || target.isDead() || target.getCurrentHp() <= 0
                    || target.getMap() != terrain || monster.getMap() != terrain
                    || target.getX() != tx || target.getY() != ty
                    || (recovering && !sameRecovery(monster, target, generation, mx, my))) {
                return false;
            }
            // The destination hand-off can cross a slow NPC animation or
            // owner wake. Use the same bounded claim lifetime as subsequent
            // chase ticks, never a shorter distance-based first lease.
            if (!COLLISION.reserveNpcMove(
                    terrain, bestX, bestY, monster.getId(),
                    OPEN_LANE_CLAIM_MAX_MS)) {
                if (recovering) pathFinder.scanBodyRouteToMeleeRing(monster, tx, ty, openSlotMask);
                continue;
            }
            // The claim and route scan are separate operations. Revalidate
            // before handing this exact destination to the next action.
            if (monster.isDead() || monster.getCurrentHp() <= 0
                    || monster.getTarget() != target
                    || target.isDead() || target.getCurrentHp() <= 0
                    || target.getMap() != terrain || monster.getMap() != terrain
                    || target.getX() != tx || target.getY() != ty
                    || (recovering && !sameRecovery(monster, target, generation, mx, my))
                    || !CMoveToTargetActionBase.isUsableMeleeSlot(target, bestX, bestY)) {
                COLLISION.cancelNpcMove(terrain, bestX, bestY, monster.getId());
                return false;
            }
            // The new claim already belongs to this NPC. Retire only an
            // obsolete DIFFERENT slot: canceling the same tile here would
            // revoke the claim we just refreshed. An old different claim
            // must also be released when no blocked ATTACK gate was set.
            final int newPacked =
                    ((bestX & 0xffff) << 16) | (bestY & 0xffff);
            final int oldPacked = monster._desireResumeAttackPos;
            if (oldPacked != 0
                    && (oldPacked != newPacked
                        || monster._desireResumeAttackTerrain != terrain)) {
                CNpcMoveToTargetAction.clearReservedAttackSlot(monster);
            }
            monster._desireResumeAttackTerrain = terrain;
            monster._desireResumeAttackBlockedRetries = 0;
            monster._desireResumeAttackTargetId = target.getId();
            monster._desireResumeAttackTargetPos =
                    ((tx & 0xffff) << 16) | (ty & 0xffff);
            monster._desireResumeAttackPos = newPacked;
            // Death/retarget can finish during publication. Cancel this exact
            // claim rather than calling releaseBlockedAttack(), which only
            // clears an active blocked gate and can leave a ghost reservation.
            if (monster.isDead() || monster.getCurrentHp() <= 0
                    || monster.getTarget() != target
                    || target.isDead() || target.getCurrentHp() <= 0
                    || target.getMap() != terrain || monster.getMap() != terrain
                    || target.getX() != tx || target.getY() != ty
                    || (recovering && !sameRecovery(monster, target, generation, mx, my))) {
                if (monster._desireResumeAttackTargetId == target.getId()
                        && monster._desireResumeAttackPos
                                == (((bestX & 0xffff) << 16) | (bestY & 0xffff))) {
                    CNpcMoveToTargetAction.clearReservedAttackSlot(monster);
                } else {
                    COLLISION.cancelNpcMove(terrain, bestX, bestY, monster.getId());
                }
                return false;
            }
            // A blocked wander retains its gate through slot publication.
            // Only the successful physical hand-off in CMoveAroundAction
            // releases it. Ordinary chase callers keep their prior behavior.
            if (!recovering) CDesirePQ.releaseBlockedAttackGateOnly(monster, target);
            return true;
        }
        return false;
    }

    private static boolean sameRecovery(final CMonster monster,
            final CCreature target, final int generation, final int x, final int y) {
        return monster.npcActionGeneration() == generation
                && CNpcController.currentAction(monster) == CNpcController.ACTION_MOVE_AROUND_NATIVE
                && monster._desireBlockedAttackTargetId == target.getId()
                && monster.getTarget() == target && monster.getX() == x && monster.getY() == y;
    }

    // An open slot is awarded by reachable path distance, not timer order.
    // No other NPC's Action/PQ is modified; use only live AOI candidates and
    // this owner's existing reusable PathFinder workspace.
    private static boolean hasCloserWaitingMonster(final CMonster monster,
            final CCreature target, final int slotX, final int slotY,
            final int ownDistance, final PathFinder pathFinder, final long nowMs) {
        final var grid = l1j.server.server.model.CWorld.getInstance().getClusterGrid();
        final var nearby = grid.borrowNearby(target, Math.min(40, ownDistance + 1));
        try {
            for (int i = 0, n = nearby.size(); i < n; i++) {
                if (!(nearby.get(i) instanceof CMonster other) || other == monster
                        || !waitingForSlot(other, monster, target, slotX, slotY, nowMs)) continue;
                final int ox = other.getX(), oy = other.getY();
                final int lower = Math.max(Math.abs(ox - slotX), Math.abs(oy - slotY));
                final boolean winsTie = Integer.compareUnsigned(other.getId(), monster.getId()) < 0;
                if (lower > ownDistance || (lower == ownDistance && !winsTie)) continue;
                pathFinder.scanBodyRoute(other, slotX, slotY, true);
                final int distance = pathFinder.bodyRouteDistanceTo(slotX, slotY);
                if (distance > 0 && (distance < ownDistance || (distance == ownDistance && winsTie))
                        && other.getX() == ox && other.getY() == oy
                        && waitingForSlot(other, monster, target, slotX, slotY, nowMs)) return true;
            }
            return false;
        } finally {
            grid.releaseNearby(nearby);
        }
    }

    private static boolean waitingForSlot(final CMonster other,
            final CMonster monster, final CCreature target,
            final int slotX, final int slotY, final long nowMs) {
        final byte action = CNpcController.currentAction(other);
        return (action == CNpcController.ACTION_MOVE_AROUND_NATIVE
                    || action == CNpcController.ACTION_THINK)
                && other._desireBlockedAttackTargetId == target.getId()
                && other.getTarget() == target && other.getMap() == monster.getMap()
                && other.aiEngineIsRunning()
                && !other.isDead() && !other.isDestroyed() && other.getCurrentHp() > 0
                && other.isMovable() && other.isActionable() && !other.isRest()
                && !other.isParalyzed() && !CCreatureSkillMod.IsAsleep(other) && other.getParalysisTime() <= 0
                && CCreatureSkillMod.CanMoveNpc(other) && !other.isCastingSkill()
                && other.getHiddenStatus() == CNPC.HIDDEN_STATUS_NONE
                && !CCreatureSkillMod.IsFrozen(other)
                && (!target.isInvisble() || other.getNpcTemplate().is_agrocoi())
                && !other.isAttackPosition(target, Math.max(1, other.getAttackRange()))
                && !rejectedMeleeAttackPosition(other, target, slotX, slotY, nowMs);
    }

    private static int ringTurnRank(
            final int baseHeading,
            final int heading,
            final boolean clockwiseFirst) {

        if (baseHeading < 0
                || baseHeading >= 8) {

            return heading;
        }

        final int clockwise =
                (heading - baseHeading) & 7;

        final int counterClockwise =
                (baseHeading - heading) & 7;

        final int turn =
                Math.min(
                        clockwise,
                        counterClockwise);

        if (clockwise == counterClockwise) {
            return turn << 1;
        }

        final boolean isClockwise =
                clockwise < counterClockwise;

        return (turn << 1)
                + (isClockwise == clockwiseFirst
                        ? 0
                        : 1);
    }

    public static void clear(final CNPC creature) {
        if (creature == null) {
            return;
        }
        creature._relativeTargetId = 0;
        creature._relativeMapId = -1;
    }

    static void rejectMeleeAttackPosition(final CNPC npc,
            final CCreature target, final int x, final int y,
            final long untilMs) {
        if (npc == null || target == null || npc.getId() == 0) return;
        final int bit = meleePositionBit(target.getX(), target.getY(), x, y);
        if (bit == 0) return;

        SetMoving.initActionMoveState(npc);
        final long targetPos = SetMoving.pack(target.getX(), target.getY());
        final long nowMs = System.currentTimeMillis();
        if (npc._actionMoveKind != SetMoving.KIND_COMBAT
                || npc._actionMoveAnchorId != target.getId()
                || npc._actionMoveAnchorPos != targetPos
                || npc._actionMoveWaitReason != 1
                || nowMs >= npc._actionMoveWaitUntil) {
            npc._actionMoveRejectedMeleeMask = 0;
            npc._actionMoveWaitUntil = 0L;
        }
        npc._actionMoveKind = SetMoving.KIND_COMBAT;
        npc._actionMoveAnchorId = target.getId();
        npc._actionMoveAnchorPos = targetPos;
        npc._actionMoveRejectedMeleeMask |= (byte) bit;
        npc._actionMoveWaitReason = 1;
        npc._actionMoveWaitUntil = Math.max(npc._actionMoveWaitUntil, untilMs);
        npc._actionMovePreviousOrigin = SetMoving.NO_POS;
        npc._actionMoveNoProgress = 0;
    }

    static boolean rejectedMeleeAttackPosition(final CNPC npc,
            final CCreature target, final int x, final int y,
            final long nowMs) {
        if (npc == null || target == null || npc.getId() == 0) return false;
        final int bit = meleePositionBit(target.getX(), target.getY(), x, y);
        if (bit == 0) return false;
        return SetMoving.hasActionMoveState(npc)
                && npc._actionMoveKind == SetMoving.KIND_COMBAT
                && npc._actionMoveAnchorId == target.getId()
                && npc._actionMoveAnchorPos == SetMoving.pack(target.getX(), target.getY())
                && npc._actionMoveWaitReason == 1
                && nowMs < npc._actionMoveWaitUntil
                && ((npc._actionMoveRejectedMeleeMask & 0xff) & bit) != 0;
    }

    private static int meleePositionBit(final int tx, final int ty,
            final int x, final int y) {
        final int dx = x - tx;
        final int dy = y - ty;
        if (dx < -1 || dx > 1 || dy < -1 || dy > 1
                || (dx | dy) == 0) return 0;
        final int heading;
        if (dy < 0) {
            heading = dx < 0 ? 7 : (dx > 0 ? 1 : 0);
        } else if (dy > 0) {
            heading = dx < 0 ? 5 : (dx > 0 ? 3 : 4);
        } else {
            heading = dx > 0 ? 2 : 6;
        }
        return 1 << heading;
    }
}
