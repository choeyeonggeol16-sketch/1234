package l1j.server.server.model.npc.ai.action;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CGuardian;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.npc.spawn.group.CMobGroupInfo;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.npc.ai.CDesirePQ;
import l1j.server.server.model.npc.ai.CDesireFactory;
import l1j.server.server.model.npc.ai.CNPCEvent;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.npc.ai.CNPCServer;

/**
 * NPC AI decision/event runtime.
 *
 * reference design split:
 * - this class owns event/hate drain and next-action selection only.
 * - CCreatureController/Action execution is submitted to the NPC's fixed CIO owner.
 * - active action cadence is no longer driven by AiEngine polling.
 *
 * Existing L1 target/action priority is intentionally preserved.
 */
public final class CNpcAI {

    private static final Logger LOG =
            Logger.getLogger(CNpcAI.class.getName());

    static final long BASE_TICK_MS = 100L;

    static final byte PRE_EXECUTE = 0;
    static final byte PRE_WAIT = 1;
    static final byte PRE_RETHINK = 2;
    static final byte PRE_STOP = 3;

    private CNpcAI() {
    }

    /** Base NPC keeps virtual hooks; decision and group policy live here. */
    public static boolean noTarget(final CNPC npc) {
        final CCreature master = npc.getMaster();
        if (master != null && master.getMapId() == npc.getMapId()
                && npc.getTileLineDistance(master) > 2) {
            return npc.noTargetMaster();
        }
        if (!CWorld.getInstance().hasRecognizePlayerFast(npc)) return true;
        if (master == null && npc.isMovable() && !npc.isRest()) {
            final CMobGroupInfo group = npc.getMobGroupInfo();
            final CNPC leader = group == null ? null : group.getActiveLeader();
            if (group == null || leader == npc) {
                npc.noTargetNormal();
            } else {
                return npc.noTargetGroup(leader);
            }
        }
        return false;
    }

    private static boolean idleGroupFollower(final CMonster monster) {
        // Preserve the L1 blocked-combat random-walk fallback.
        return monster.getTarget() == null
                && monster._desireBlockedAttackTargetId == 0
                && CMobGroupInfo.isFollower(monster);
    }

    /**
     * AiEngine owner entry.
     *
     * return > 0 : explicit AI-side deadline (condition/cast/freeze defer)
     * return <= 0: no AI polling; action side or external event will wake us.
     */
    public static long tick(
            final CNPC npc,
            final long nowMs) {

        if (npc == null) {
            return -1L;
        }

        try {
            final boolean targetChecked =
                    HandleEvent(npc, nowMs);

            if (notContinued(npc)) {
                stop(npc);
                return -1L;
            }

            /*
             * Active action cadence is owned by CIO. External hate/sight wakeups
             * are still drained above, but must never punch through the current
             * movement/attack/skill cooldown. The CIO action deadline will either
             * continue the action or wake AI for a new decision when due.
             */
            if (npc.npcActionOwnsCadence()) {
                return -1L;
            }

            // Preserve the original CNpcAI deadline gate (including startAI).
            if (nowMs < npc._nextAllowedTickMs) {
                return npc._nextAllowedTickMs;
            }

            if (npc.isCastingSkill()) {
                npc._nextAllowedTickMs = nowMs + 200L;
                return npc._nextAllowedTickMs;
            }

            final int paralysisTime = npc.getParalysisTime();
            if (paralysisTime > 0) {
                npc.setParalysisTime(0);
                npc.setParalyzed(false);
                npc._nextAllowedTickMs = nowMs + paralysisTime;
                return npc._nextAllowedTickMs;
            }

            if (!CCreatureSkillMod.CanActNpc(npc)) {

                npc._nextAllowedTickMs = nowMs + 200L;
                return npc._nextAllowedTickMs;
            }

            final byte prep = prepareDecision(npc, targetChecked, nowMs);

            if (prep == PRE_STOP) {
                stop(npc);
                return -1L;
            }

            if (prep != PRE_EXECUTE) {
                final long sleep = Math.max(npc.getSleepTime(), BASE_TICK_MS);
                npc._nextAllowedTickMs = nowMs + sleep;
                return npc._nextAllowedTickMs;
            }

            selectAction(npc);

            return -1L;

        } catch (Throwable t) {
            LOG.log(
                    Level.WARNING,
                    "NpcAI 예외 — 재시도 예약. NPC: "
                            + npc.getNpcTemplate().get_npcId(),
                    t);

            return nowMs + 1000L;
        }
    }

    /**
     * CIO action timer preflight.
     *
     * The old CNpcAI ran these checks before every action tick. They remain
     * in the same order, but execute on the action owner so the original
     * semantics are not lost when action cadence leaves AiEngine.
     */
    public static byte beforeActionTick(
            final CNPC npc,
            final long nowMs) {

        if (npc == null || notContinued(npc)) {
            return PRE_STOP;
        }

        if (npc.isCastingSkill()) {
            npc.setSleepTime(200L);
            return PRE_WAIT;
        }

        final int paralysisTime = npc.getParalysisTime();
        if (paralysisTime > 0) {
            npc.setSleepTime(paralysisTime);
            npc.setParalysisTime(0);
            npc.setParalyzed(false);
            return PRE_WAIT;
        }

        if (!CCreatureSkillMod.CanActNpc(npc)) {

            npc.setSleepTime(200L);
            return PRE_WAIT;
        }

        // Absolute return owns the current positional action until completion.
        if (dMoveTo.isReturningHome(npc)) return PRE_EXECUTE;

        if (npc.checkCondition()) {
            /*
             * Legacy process() returned without executing the controller and
             * waited getSleepTime() before the next THINK. Keep that delay.
             */
            CNpcController.think(npc);
            return PRE_WAIT;
        }

        npc.ExecuteSpecialAction();

        if (npc instanceof CSummon) {
            final CCreature master = npc.getMaster();

            if (master != null
                    && master.get_Summonre() != 0) {

                npc.deleteMe();
                CNpcController.set(
                        npc,
                        CNpcController.ACTION_NOTHING);
                return PRE_STOP;
            }
        }

        // Legacy per-AI-tick default. Individual actions overwrite this.
        npc.setSleepTime(300L);
        if (npc instanceof CMonster monster && CDesirePQ.refreshCloakFocus(monster)) {
            CNpcController.think(npc);
            return PRE_RETHINK;
        }
        npc.checkTarget();

        final byte runningAction = CNpcController.currentAction(npc);
        if (npc.mobTeleport()) {
            // ReturnStartPoint submits on this owner and advances generation.
            // PRE_WAIT cannot execute or rearm the retired action.
            return PRE_WAIT;
        }
        npc.onItemUse();

        // A hot reload may have enabled a patrol while a long-lived native
        // wander or guard stand owns cadence. Re-enter normal PQ arbitration.
        if ((runningAction == CNpcController.ACTION_MOVE_AROUND_NATIVE
                || runningAction == CNpcController.ACTION_STAND)
                && CDesireFactory.MakeMoveSuperPoint(npc) == CDesirePQ.PS_MOVE_SUPER_PT
                && CWorld.getInstance().hasRecognizePlayerFast(npc)) {
            CNpcController.think(npc);
            return PRE_RETHINK;
        }

        if (npc instanceof CMonster
                && acceptsCombatRetarget(runningAction)) {

            final CCreature requested = npc.npcChaseRetargetConsume();
            if (requested != null) {
                final CMonster monster = (CMonster) npc;
                final CCreature winner =
                        CDesirePQ.topAttackTarget(monster, nowMs);
                if (winner != null
                        && winner != npc._target
                        && !winner.isDead()
                        && winner.getCurrentHp() > 0
                        && winner.getMapId() == npc.getMapId()
                        && npc.canSeeCombatTarget(winner)
                        && monster._desireBlockedAttackTargetId
                                != winner.getId()) {
                    npc._target = winner;
                    CNpcController.think(npc);
                    return PRE_RETHINK;
                }
            }
        }

        /*
         * Idle movement must die immediately when the NPC is not allowed to
         * roam or when no player is recognizing this monster anymore.
         *
         * This check belongs on the CIO action preflight, not only in
         * selectAction(): MOVE_AROUND owns its own cadence and otherwise never
         * returns to THINK after the last player leaves the map.
         */
        if (npc instanceof CMonster) {
            final byte currentAction =
                    CNpcController.currentAction(npc);

            if (currentAction
                    == CNpcController.ACTION_MOVE_AROUND_NATIVE
                    && (!canMoveAround(npc)
                            || idleGroupFollower((CMonster) npc)
                            || (npc._target == null
                                    && !CWorld.getInstance()
                                            .hasRecognizePlayerFast(npc)))) {

                stopMoveAroundRuntime(
                        (CMonster) npc);

                CNpcController.think(npc);
                return PRE_RETHINK;
            }
        }

        if (npc._target != null) {
            if (npc.getHiddenStatus()
                    != CNPC.HIDDEN_STATUS_NONE) {

                CNpcController.set(
                        npc,
                        CNpcController.ACTION_NOTHING);
                return PRE_STOP;
            }

            final byte currentAction =
                    CNpcController.currentAction(npc);

            final boolean retailMoveAround =
                    npc instanceof CMonster
                    && currentAction
                            == CNpcController.ACTION_MOVE_AROUND_NATIVE
                    && CDesirePQ.isMoveAroundTop(
                            (CMonster) npc,
                            nowMs);

            final boolean fixedGuardHolding = CStandAction.isGuard(npc)
                    && currentAction == CNpcController.ACTION_STAND
                    && !CStandAction.canInterruptGuardStand(npc);
            if (!retailMoveAround && !fixedGuardHolding
                    && !CNpcController.isCombatAction(
                            currentAction)) {

                CNpcController.think(npc);
                return PRE_RETHINK;
            }

        } else if (CNpcController.isCombatAction(
                CNpcController.currentAction(npc))) {

            CNpcController.think(npc);
            return PRE_RETHINK;
        }

        return PRE_EXECUTE;
    }

    public static void stopFromController(final CNPC npc) {
        if (npc != null) {
            stop(npc);
        }
    }

    private static byte prepareDecision(
            final CNPC npc,
            final boolean targetChecked,
            final long nowMs) {

        if (npc.checkCondition()) {
            return PRE_WAIT;
        }

        npc.ExecuteSpecialAction();

        if (npc instanceof CSummon) {
            final CCreature master = npc.getMaster();

            if (master != null
                    && master.get_Summonre() != 0) {

                npc.deleteMe();
                return PRE_STOP;
            }
        }

        npc.setSleepTime(300L);

        if (!targetChecked) {
            npc.checkTarget();
        }

        if (npc.mobTeleport()) return PRE_WAIT;
        npc.onItemUse();

        if (npc._target != null
                && npc.getHiddenStatus()
                        != CNPC.HIDDEN_STATUS_NONE) {
            return PRE_STOP;
        }

        return PRE_EXECUTE;
    }

    /**
     * Existing CCreatureController.selectAction() policy moved here verbatim in
     * priority/order. Only the mutation point changes: CNpcAI submits a
     * primitive action id to the fixed CIO owner instead of executing it here.
     */
    private static void selectAction(final CNPC creature) {
        CCreature target = creature.getTarget();

        /*
         * Retail warrior desire dispatch.
         *
         * A target may deliberately stay selected and on the hate list while
         * MOVE_AROUND is the highest desire. Therefore target presence alone
         * must not force MOVE_TO_TARGET.
         */
        if (creature instanceof CMonster) {
            final CMonster monster =
                    (CMonster) creature;

            final long nowMs =
                    System.currentTimeMillis();

            /*
             * Retail warrior NO_DESIRE -> MOVE_AROUND is only runnable for an
             * NPC that is physically allowed to roam and is currently observed.
             *
             * The old order created PS_MOVE_AROUND before the generic
             * isMovable()/isRest()/recognize checks, so stationary objects such
             * as the map-103 orbs could enter MOVE_AROUND_NATIVE.
             *
             * Do not destroy the desire PQ here: a stationary monster can still
             * own a valid ATTACK desire and attack from its fixed position.
             */
            final boolean moveAroundRunnable =
                    canMoveAround(monster)
                    && !idleGroupFollower(monster)
                    && CWorld.getInstance()
                            .hasRecognizePlayerFast(monster);

            if (moveAroundRunnable) {
                CDesirePQ.onNoDesire(
                        monster,
                        nowMs);
            }

            final CDesirePQ queue = monster._desirePQ;
            final int life = monster.npcEventEpoch();
            byte desire = queue == null ? CDesirePQ.PS_IDLE : CDesirePQ.topState(monster, nowMs);
            // Only a direct attack can use this decision. Skill rejection and item
            // handling below may change the queue and must arbitrate again.
            final boolean directAttack = desire == CDesirePQ.PS_ATTACK;

            /*
             * A skill desire may expire or lose its target after selection.
             * Re-evaluate the heap after removing that exact key. The old
             * dispatch kept the stale PS_USE_SKILL value, then fell through
             * to the cached _target and could chase while MOVE_AROUND was
             * actually the next desire. No spell is executed in this loop.
             */
            int rejectedSkills = 0;
            while (desire == CDesirePQ.PS_USE_SKILL
                    && rejectedSkills < 64) {
                final int skillId = CDesirePQ.activeSkillId(monster);
                final CCreature skillTarget =
                        CDesirePQ.activeSkillTarget(monster);
                if (skillId > 0 && skillTarget != null) {
                    CNpcController.submit(
                            creature, CNpcController.ACTION_USE_SKILL);
                    return;
                }
                if (!CDesirePQ.removeUseSkillDesire(monster,
                        CDesirePQ.activeSkillTargetId(monster), skillId)) {
                    break;
                }
                rejectedSkills++;
                desire = CDesirePQ.topState(monster, nowMs);
            }
            if (desire == CDesirePQ.PS_USE_SKILL) {
                // Never execute an unrelated old target because a desire is
                // temporarily invalid. Let the existing owner re-evaluate.
                CNpcController.submit(
                        creature, CNpcController.ACTION_THINK);
                return;
            }

            if ((desire == CDesirePQ.PS_IDLE || desire == CDesirePQ.PS_MOVE_AROUND
                    || desire == CDesirePQ.PS_GET_ITEM)
                    && (monster.isPickupItem() || CNpcGetItemAction.targetItem(monster) != null
                            || desire == CDesirePQ.PS_GET_ITEM)) {
                if (CNpcGetItemAction.prepareMonsterItem(monster, nowMs)) {
                    CNpcController.submit(monster, CNpcController.ACTION_GET_ITEM);
                    return;
                }
                if (desire == CDesirePQ.PS_GET_ITEM) {
                    desire = CDesirePQ.topState(monster, nowMs);
                }
            }

            if (desire == CDesirePQ.PS_MOVE_AROUND) {
                if (moveAroundRunnable) {
                    if (AddMoveSuperPointDesire(monster)) return;
                    CNpcController.submit(
                            creature,
                            CNpcController.ACTION_MOVE_AROUND_NATIVE);
                    return;
                }

                // An immobile / resting NPC must never enter random walk.
                // A stationary target can still be attacked through the
                // existing L1 action checks below.
                stopMoveAroundRuntime(monster);
            }

            if (desire == CDesirePQ.PS_ATTACK) {
                target = directAttack && life == monster.npcEventEpoch()
                        ? queue.GetTopDesire(monster, target, nowMs)
                        : CDesirePQ.topAttackTarget(monster, nowMs);

                if (target == null) {
                    // L1 _target captured by the previous action.
                    if (moveAroundRunnable
                            && CDesirePQ.isMoveAroundTop(monster, nowMs)) {
                        CNpcController.submit(
                                creature,
                                CNpcController.ACTION_MOVE_AROUND_NATIVE);
                        return;
                    }
                    CNpcController.submit(
                            creature,
                            CNpcController.ACTION_THINK);
                    return;
                }
                creature._target = target;
                CDesirePQ.completeCloakResume(monster, target);
                CDesirePQ.leaveMoveAround(monster);
            }
        }

        if (target != null) {
            // AMT_STAND for a physically fixed guard. Preserve the existing
            // L1 target and attack rules; do not submit an impossible chase.
            if (CStandAction.isGuard(creature) && !creature.isMovable()
                    && !creature.isAttackPosition(target, creature.getAttackRange())) {
                CNpcController.submit(creature, CNpcController.ACTION_STAND);
                return;
            }
            if (!creature.isActionable()
                    && creature.isMovable()) {

                CNpcController.submit(
                        creature,
                        CNpcController.ACTION_ESCAPE);
                return;
            }

            if (creature.isAttackPosition(
                    target,
                    creature.getAttackRange())) {

                CNpcController.submit(
                        creature,
                        CNpcController.ACTION_ATTACK);
                return;
            }

            CNpcController.submit(
                    creature,
                    CNpcController.ACTION_MOVE_TO_TARGET,
                    CNpcController.ACTION_ATTACK);
            return;
        }

        // Monster candidates were already arbitrated against MOVE_AROUND.
        if (!(creature instanceof CMonster)) {
            creature.tickItemSearchCooldown();
            creature.checkTargetItem();
        }

        if (!(creature instanceof CMonster) && creature.isPickupItem()) {
            if (CNpcGetItemAction.targetItem(creature) == null) {
                creature.searchTargetItem();
            }

            if (CNpcGetItemAction.targetItem(creature) != null) {
                CNpcController.submit(
                        creature,
                        CNpcController.ACTION_GET_ITEM);
                return;
            }
        }

        // guard_stand remains the default unless a mobile post explicitly opts in.
        if (CStandAction.isGuard(creature)) {
            if (AddMoveSuperPointDesire(creature)) return;
            if (creature.isMovable() && !CStandAction.atHome(creature)) {
                if (dMoveTo.request(creature, creature.getHomeX(), creature.getHomeY())) {
                    return;
                }
            } else if (!CWorld.getInstance().hasRecognizePlayerFast(creature)) {
                CNpcController.submit(creature, CNpcController.ACTION_NOTHING);
                return;
            }
            CNpcController.submit(creature, CNpcController.ACTION_STAND);
            return;
        }

        if (creature instanceof CPet
                || creature instanceof CSummon) {
            CNpcController.submit(
                    creature,
                    CNpcController.ACTION_COMPANION);
            return;
        }

        final CCreature master = creature.getMaster();

        if (master != null
                && master.getMapId() == creature.getMapId()
                && creature.getTileLineDistance(master) > 2) {

            CNpcController.submit(
                    creature,
                    CNpcController.ACTION_FOLLOW_MASTER);
            return;
        }

        if (!CWorld.getInstance()
                .hasRecognizePlayerFast(creature)) {

            CNpcController.submit(
                    creature,
                    CNpcController.ACTION_NOTHING);
            return;
        }

        if (master == null
                && creature.isMovable()
                && !creature.isRest()) {

            if (CMobGroupInfo.isFollower(creature)) {

                CNpcController.submit(
                        creature,
                        CNpcController.ACTION_FOLLOW_GROUP);
                return;
            }

            CNpcController.submit(
                    creature,
                    CNpcController.ACTION_MOVE);
            return;
        }

        CNpcController.submit(
                creature,
                CNpcController.ACTION_STAND);
    }

    /**
     * True only when this NPC is allowed to perform idle roaming.
     *
     * isMovable=false covers fixed/non-moving NPCs.
     * isRest=true covers NPCs configured to stay in place while idle.
     */
    private static boolean canMoveAround(
            final CNPC npc) {

        return npc != null
                && npc.isMovable()
                && !npc.isRest();
    }

    /**
     * Clears only MOVE_AROUND physical/runtime state.
     * ATTACK desires and hate are intentionally preserved.
     */
    private static void stopMoveAroundRuntime(
            final CMonster monster) {

        if (monster == null) {
            return;
        }

        SetMoving.clear(monster);
        CNpcMoveToTargetWaitAction.clear(monster);
        CDesirePQ.leaveMoveAround(monster);
    }

    private static boolean AddMoveSuperPointDesire(CNPC npc) {
        if (CDesireFactory.MakeMoveSuperPoint(npc) != CDesirePQ.PS_MOVE_SUPER_PT
                || !CWorld.getInstance().hasRecognizePlayerFast(npc)) return false;
        CNpcController.submit(npc, CNpcController.ACTION_MOVE_SUPER_POINT);
        return true;
    }

    private static void stop(final CNPC npc) {
        CSkillAction2.resetAllSkillUseCount(npc);

        // Clear CIO-owner movement/action state before objectId can be reused.
        CIOThreadCallback.getInstance().cancelNpcAction(npc);
        // A living hidden NPC suspends its AI, never enters death polling.
        // Clear on its owner before publishing the stopped state.
        if (npc.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE
                && !npc.isDead() && !npc.isDestroyed() && npc.getCurrentHp() > 0
                && !npc.isDeathProcessing()) {
            npc.allTargetClear();
            npc.setAiRunning(false);
            CNPCServer.getInstance().unregister(npc);
            if (npc.hasPendingHate() && !npc.isDead() && !npc.isDestroyed()) {
                npc.onNpcAI();
            }
            return;
        }
        // HP may reach zero before onDeath claims settlement. Leave the
        // contribution lists intact: setDead and the explicit settlement
        // completion own their retirement, even if no AI tick runs again.
        npc.setAiRunning(false);
        CNPCServer.getInstance().unregister(npc);
    }

    private static boolean ChangeNPCState(final CNPC npc, final int event) {
        if (!(npc instanceof CMonster)
                || npc.getMaxHp() / 3 <= npc.getCurrentHp()) {
            return false;
        }
        final int state;
        final int animation;
        final int status;
        switch (event) {
        case CNPC.HATE_EVENT_HIDE_SINK:
            state = CNPC.HIDDEN_STATUS_SINK;
            animation = ActionCodes.ACTION_Hide;
            status = 13;
            break;
        case CNPC.HATE_EVENT_HIDE_ANTHARAS:
            state = CNPC.HIDDEN_STATUS_SINK;
            animation = ActionCodes.ACTION_AntharasHide;
            status = 20;
            break;
        case CNPC.HATE_EVENT_HIDE_FLY:
            state = CNPC.HIDDEN_STATUS_FLY;
            animation = ActionCodes.ACTION_Moveup;
            status = 4;
            break;
        case CNPC.HATE_EVENT_HIDE_DRAGON_FLY:
            state = CNPC.HIDDEN_STATUS_FLY;
            animation = ActionCodes.ACTION_Moveup;
            status = 11;
            break;
        default:
            return false;
        }
        if (!npc.tryChangeHiddenStatus(CNPC.HIDDEN_STATUS_NONE, state)) {
            return false;
        }

        // Retire the previous action and disarm its wheel deadline before
        // allTargetClear resets its action ID.
        CIOThreadCallback.getInstance().cancelNpcAction(npc);
        npc.allTargetClear();
        npc.npcChaseRetargetConsume();
        SC_DoActionGFX.broadcast(npc, animation);
        npc.setStatus(status);
        SC_WorldPutObject.broadcastNpc(npc);
        return true;
    }

    static void broadcastAirLanding(final CNPC npc) {
        SC_DoActionGFX.broadcast(npc, ActionCodes.ACTION_Movedown);
        npc.setStatus(0);
        SC_WorldPutObject.broadcastNpc(npc);
        npc.startChat(CNPC.CHAT_TIMING_HIDE);
    }

    /** Only accepted damage/hate, not new desires, survives the death boundary.
     * Run on the NPC owner before any XP or drop snapshot is taken.
     */
    public static void DrainDeathContribution(final CNPC npc) {
        CNPCEvent pending = npc.TakeDeathEvents();
        while (pending != null) {
            final CNPCEvent event = pending;
            pending = event.next;
            try {
                if (event.epoch == npc.npcEventEpoch() && event.cha != null) {
                    ApplyDeathContribution(npc, event.cha, event.value);
                }
            } catch (Throwable failure) {
                LOG.log(Level.WARNING, "[NPC-DEATH] contribution failed", failure);
            } finally {
                CNPCEvent.Release(event);
            }
        }
    }

    private static void ApplyDeathContribution(CNPC npc, CCreature cha, int value) {
        if (value <= CNPC.HATE_EVENT_HIDE_DRAGON_FLY
                || (npc instanceof CPet
                    && (value == CPet.PET_ATTACK || value == CPet.PET_PULL_BACK))
                || CNPC.isClanHateEvent(value)) return;
        final boolean attack = CNPC.isAttackHateEvent(value);
        AddContribution(npc, cha, attack ? CNPC.eventDamage(value) : value, attack);
    }

    private static void AddContribution(CNPC npc, CCreature cha, int hate, boolean attack) {
        final int damage = attack ? Math.max(0, hate) : 0;
        if (!npc.isFirstAttack() && hate != 0) {
            hate += npc.getMaxHp() / 10;
            npc.setFirstAttack(true);
        }
        final var contributions = npc.GetHateInfoList();
        if (npc instanceof CMonster || npc instanceof CGuardian) {
            contributions.AddCombatContribution(cha, hate, damage);
        } else {
            contributions.AddHateInfo(cha, hate);
        }
    }

    private static boolean HandleEvent(
            final CNPC npc,
            final long nowMs) {

        boolean changed = false;
        boolean realHateChanged = false;
        boolean attackDesireChanged = false;
        boolean sightDesireChanged = false;
        boolean interruptMoveAround = false;
        boolean invisibilityRetarget =
                npc instanceof CMonster monster && CDesirePQ.refreshCloakFocus(monster);
        boolean airFoodScanned = false;

        /*
         * Native CNewAction owns its target for the lifetime of the action.
         * New desire/hate events may change the PQ while an action is running,
         * but they do not silently replace that action's target mid-tick.
         */
        final boolean guardStanding = CStandAction.isGuard(npc)
                && CNpcController.currentAction(npc) == CNpcController.ACTION_STAND;
        final boolean actionOwnsTarget =
                npc.npcActionOwnsCadence()
                && CNpcController.isCombatAction(
                        CNpcController.currentAction(npc));

        // The retail seven-second lifetime gate belongs to CLAN_ATTACKED,
        // not to SEE_CREATURE. Never retain a one-shot sight event for 7s.
        CNPCEvent pending = null;
        while (pending != null || (pending = npc.TakeNpcEvents()) != null) {
            final CNPCEvent event = pending;
            pending = event.next;
            try {
                if (event.epoch != npc.npcEventEpoch() || npc.isDestroyed()
                        || dMoveTo.isReturningHome(npc)) continue;
                final CCreature cha = event.cha;

                if (cha == null) {
                    continue;
                }

                final int eventValue = event.value;
                // A batch detached just before death still owns its damage
                // records, but must not start a new action or change targets.
                if (npc.isDead()) {
                    if (npc.isDeathProcessing()) ApplyDeathContribution(npc, cha, eventValue);
                    continue;
                }

                // Keep attack and recall in the same FIFO, including a batch detached
                // before recall. A later order can select a new target in this batch.
                if ((eventValue == CPet.PET_ATTACK || eventValue == CPet.PET_PULL_BACK)
                        && npc instanceof CPet companion) {
                    if (companion.OnPetCommand(eventValue, cha)) {
                        changed = true;
                        realHateChanged = false;
                    }
                    continue;
                }

                if (eventValue >= CNPC.HATE_EVENT_HIDE_SINK
                        && eventValue <= CNPC.HATE_EVENT_HIDE_DRAGON_FLY) {
                    if (ChangeNPCState(npc, eventValue)) {
                        changed = false;
                        realHateChanged = false;
                        attackDesireChanged = false;
                        sightDesireChanged = false;
                        interruptMoveAround = false;
                        invisibilityRetarget = false;
                    }
                    continue;
                }

                if (eventValue == CNPC.HATE_EVENT_AIR_FOOD) {
                    // Coalesce repeated approaches within the existing owner drain.
                    if (!airFoodScanned) {
                        airFoodScanned = true;
                        CNpcGetItemAction.searchItemFromAir(npc);
                    }
                    continue;
                }

                if (eventValue == CNPC.HATE_EVENT_AIR_LAND) {
                    final int hidden = npc.getHiddenStatus();
                    if (cha instanceof User pc && !pc.isDead()
                            && pc.getCurrentHp() > 0 && pc.getMapId() == npc.getMapId()
                            && !pc.hasSkillEffect(60) && !pc.hasSkillEffect(97)
                            && npc.getCurrentHp() == npc.getMaxHp()
                            && (hidden == CNPC.HIDDEN_STATUS_SINK
                                    || hidden == CNPC.HIDDEN_STATUS_FLY)
                            && npc.getTileLineDistance(pc.getX(), pc.getY())
                                    <= (hidden == CNPC.HIDDEN_STATUS_SINK ? 2 : 1)
                            && npc.tryChangeHiddenStatus(hidden, CNPC.HIDDEN_STATUS_NONE)) {
                        if (hidden == CNPC.HIDDEN_STATUS_SINK) {
                            SC_DoActionGFX.broadcast(npc, ActionCodes.ACTION_Appear);
                            npc.setStatus(0);
                            SC_WorldPutObject.broadcastNpc(npc);
                        }
                        if (!pc.isGm()) {
                            npc.GetHateInfoList().AddHateInfo(pc, 0);
                            npc._target = pc;
                            if (npc instanceof CMonster) {
                                CDesirePQ.ensureAttackCandidate((CMonster) npc, pc, nowMs);
                                attackDesireChanged = true;
                            }
                            changed = true;
                        }
                        if (hidden == CNPC.HIDDEN_STATUS_FLY) {
                            broadcastAirLanding(npc);
                        }
                    }
                    continue;
                }

                // Discard combat/sight events queued before a hide transition.
                if (npc.getHiddenStatus() != CNPC.HIDDEN_STATUS_NONE) continue;

                if (eventValue
                        == CNPC.HATE_EVENT_SIGHT) {

                    if (!NpcEventFactory.isSightTargetCandidate(
                            npc,
                            cha,
                            nowMs)) {
                        continue;
                    }

                    npc.GetHateInfoList().EnsureHateInfo(cha);

                    if (npc instanceof CMonster) {
                        final CMonster monster =
                                (CMonster) npc;

                        CDesirePQ.addSightAttack(
                                monster,
                                cha,
                                nowMs);
                        sightDesireChanged = true;

                        final CCreature desireTarget =
                                CDesirePQ.topAttackTarget(
                                        monster,
                                        nowMs);

                        if (!actionOwnsTarget
                                && desireTarget != null) {
                            npc._target = desireTarget;
                        }

                    } else if (!actionOwnsTarget
                            && npc._target == null) {
                        npc._target = cha;
                    }

                    changed = true;
                    continue;
                }

                if (eventValue == CNPC.HATE_EVENT_GROUP_LINK) {
                    // Awareness is owner-only and never accumulates damage hate.
                    if (!npc.GetHateInfoListOrEmpty().IsEmpty() || cha == npc || cha.isDead()
                            || cha.getCurrentHp() <= 0 || cha.getMapId() != npc.getMapId()
                            || (cha instanceof CNPC helper && helper.isDestroyed())
                            || (cha.isInvisble() && !npc.getNpcTemplate().is_agrocoi())) {
                        continue;
                    }
                    if (npc instanceof CMonster
                            && CDesirePQ.ensureAttackCandidate(
                                    (CMonster) npc, cha, nowMs)) {
                        npc.GetHateInfoList().AddCombatContribution(cha, 0, 0);
                        changed = true;
                        attackDesireChanged = true;
                        sightDesireChanged = true;
                    } else if (npc instanceof CGuardian) {
                        // Former Guardian.setLink wrote hate/checkTarget off-owner.
                        // Preserve its idle-only, non-drop-hate behavior.
                        npc.GetHateInfoList().AddHateInfo(cha, 0);
                        changed = true;
                    }
                    continue;
                }

                if (eventValue == CNPC.HATE_EVENT_CLOAK_FOCUS) {
                    if (npc instanceof CMonster monster && cha instanceof User wearer
                            && CDesirePQ.beginCloakFocus(monster, wearer, nowMs)) {
                        invisibilityRetarget = true;
                    }
                    continue;
                }

                if (eventValue == CNPC.HATE_EVENT_INVISIBILITY) {
                    if (!(npc instanceof CMonster)
                            || cha != npc._target
                            || !cha.isInvisble()) {
                        continue;
                    }

                    final CMonster monster =
                            (CMonster) npc;

                    if (cha instanceof User wearer && CDesirePQ.hasCloakFocus(monster, wearer)) {
                        invisibilityRetarget |= CDesirePQ.refreshCloakFocus(monster);
                        continue;
                    }
                    if (monster.getNpcTemplate().is_agrocoi()) {
                        continue;
                    }

                    // Do not manufacture +200 hate for the nearest visible
                    // player or override the recorded desire priorities.
                    CDesirePQ.removeAttack(monster, cha);
                    npc.GetHateInfoListOrEmpty().RemoveByCreature(cha);

                    final CCreature alternate =
                            CDesirePQ.GetTopDesire(monster, cha.getId());

                    if (alternate != null) npc.GetHateInfoList().EnsureHateInfo(alternate);
                    npc._target = alternate;

                    changed = true;
                    invisibilityRetarget = true;
                    continue;
                }

                if (CNPC.isAttackHateEvent(
                        eventValue)) {

                    final int damage =
                            CNPC.eventDamage(
                                    eventValue);

                    if (npc instanceof CMonster) {

                        /*
                         * warrior::ATTACKED
                         * damage/max_hp/0.05*100 (including damage=0)
                         */
                        CDesirePQ.addAttacked(
                                (CMonster) npc,
                                cha,
                                damage,
                                nowMs);

                        attackDesireChanged = true;

                        if (interruptMoveAroundOnHit(npc, cha, nowMs)) {
                            interruptMoveAround = true;
                        }
                    }

                    AddContribution(npc, cha, damage, true);

                    changed = true;
                    realHateChanged = true;
                    continue;
                }

                if (CNPC.isClanHateEvent(
                        eventValue)) {

                    final int damage =
                            CNPC.eventDamage(
                                    eventValue);

                    if (npc instanceof CMonster) {

                        if (CDesirePQ.addClanAttacked(
                                (CMonster) npc,
                                cha,
                                damage,
                                nowMs)) {

                            npc.GetHateInfoList().EnsureHateInfo(cha);

                            changed = true;
                            attackDesireChanged = true;
                            sightDesireChanged = true;
                        }
                    }

                    continue;
                }

                int hate = eventValue;

                if (hate > 0
                        && interruptMoveAroundOnHit(npc, cha, nowMs)) {
                    interruptMoveAround = true;
                }

                AddContribution(npc, cha, hate, false);

                changed = true;
                realHateChanged = true;

            } catch (Throwable t) {
                LOG.log(
                        Level.WARNING,
                        "[NpcAI] HandleEvent 연산 중 에러 발생 (NPC ID: "
                                + npc.getNpcId() + ")",
                        t);

            } finally {
                CNPCEvent.Release(event);
            }
        }

        if (npc.isDead() || npc.isDestroyed()) return changed;

        // A successful SEE is a new desire. If MOVE_AROUND owns the CIO
        // deadline (including its six-second rest), ask that owner to arbitrate
        // immediately. acceptFromAi() retains the wander action when its
        // desire is still top, so lower-priority sight never resets a rest.
        if (interruptMoveAround || invisibilityRetarget
                || (sightDesireChanged
                        && CNpcController.currentAction(npc)
                                == CNpcController.ACTION_MOVE_AROUND_NATIVE)) {
            CNpcController.submit(
                    npc,
                    CNpcController.ACTION_THINK);
        }

        if (attackDesireChanged && actionOwnsTarget
                && npc instanceof CMonster) {
            final byte action = CNpcController.currentAction(npc);
            if (acceptsCombatRetarget(action)) {
                final CCreature winner =
                        CDesirePQ.topAttackTarget(
                                (CMonster) npc,
                                nowMs);
                npc.npcChaseRetargetRequest(
                        winner != npc._target ? winner : null);
            }
        }

        if (changed && !actionOwnsTarget) {
            if (npc instanceof CMonster
                    && CDesirePQ.isActive(
                            (CMonster) npc)) {

                final CCreature desireTarget =
                        CDesirePQ.topAttackTarget(
                                (CMonster) npc,
                                nowMs);

                if (desireTarget != null) {
                    npc._target = desireTarget;
                } else if (realHateChanged
                        && npc._target == null) {
                    npc._target =
                            npc.GetHateInfoListOrEmpty()
                                    .GetMaxElement();
                }

            } else if (realHateChanged) {
                npc._target =
                        npc.GetHateInfoListOrEmpty()
                                .GetMaxElement();
            }

            npc.checkTarget();
        }

        // Interrupt only an actual patrol pause. Do not shorten a walking
        // deadline and do not disturb casts, return-home, or a replacement action.
        if (changed && npc.getTarget() != null
                && CNpcController.currentAction(npc) == CNpcController.ACTION_MOVE_SUPER_POINT
                && dMoveSuperPoint.waiting(npc)) {
            CNpcController.rethinkNow(npc);
        }

        // A new admitted enemy must not wait for the guard's 40-second idle
        // timer. Reuse the owner generation/wake path, leaving active combat
        // and movement cadence unchanged.
        if (changed && guardStanding
                && (CNpcController.currentAction(npc) != CNpcController.ACTION_STAND
                    || CStandAction.canInterruptGuardStand(npc))) {
            CNpcController.rethinkNow(npc);
        }
        return changed;
    }

    /** A running ATTACK needs the same desire-winner handoff as a chase.
     * Queue on the AI owner; consume at the next due CIO preflight so a hit
     * never grants an extra attack or replaces a captured target mid-action.
     * Casting and escape actions keep their existing targeting contract.
     */
    private static boolean acceptsCombatRetarget(final byte action) {
        return action == CNpcController.ACTION_ATTACK
                || action == CNpcController.ACTION_MOVE_TO_TARGET
                || action == CNpcController.ACTION_MOVE_TO_TARGET_RELATIVE
                || action == CNpcController.ACTION_MOVE_TO_TARGET_WAIT;
    }


    private static boolean interruptMoveAroundOnHit(
            final CNPC npc,
            final CCreature attacker,
            final long nowMs) {

        if (!(npc instanceof CMonster)
                || CNpcController.currentAction(npc)
                        != CNpcController.ACTION_MOVE_AROUND_NATIVE) {
            return false;
        }

        final CMonster monster = (CMonster) npc;
        if (!CDesirePQ.prioritizeMoveAroundAttacker(monster, attacker, nowMs)) {
            return false;
        }

        CDesirePQ.releaseBlockedAttack(monster);
        return true;
    }

    private static boolean notContinued(
            final CNPC npc) {

        return npc.isDestroyed()
                || npc.isDead()
                || npc.getCurrentHp() <= 0
                || npc.getHiddenStatus()
                        != CNPC.HIDDEN_STATUS_NONE;
    }
}
