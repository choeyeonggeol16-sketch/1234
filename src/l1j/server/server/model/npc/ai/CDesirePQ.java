package l1j.server.server.model.npc.ai;

import l1j.server.server.shared.GameRandom;


import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.npc.CIceMan;
import l1j.server.server.model.npc.ai.action.CNpcController;

/**
 * Verified retail behavior used here:
 * - default DesirePqSize = 50
 * - warrior NO_DESIRE -> AddMoveAroundDesire(5, 5)
 * - warrior Attack_DecayRatio = 6.6
 * - warrior Attack_BoostValue = 300
 * - warrior UseSkill_DecayRatio = 66000
 * - warrior UseSkill_BoostValue = 100000
 * - desire decay cadence = 5000ms
 * - AddValue accumulates value for the same key
 * - RemoveKey removes the exact desire key
 * - BoostUp/BoostDown adds/subtracts the state's boost value
 * - RandomizeAttackDesire permutes existing ATTACK desire values only
 *
 * No per-tick allocation.
 * Storage is lazy and grows only when a monster actually acquires desires.
 */
public final class CDesirePQ {

    private static final WorldCollisionHash COLLISION =
            WorldCollisionHash.getInstance();

    public static final byte PS_IDLE              = 0;
    public static final byte PS_MOVE_AROUND       = 1;
    public static final byte PS_DO_NOTHING        = 2;
    public static final byte PS_ATTACK            = 3;
    public static final byte PS_CHASE             = 4;
    public static final byte PS_FLEE              = 5;
    public static final byte PS_GET_ITEM          = 6;
    public static final byte PS_FOLLOW            = 7;
    public static final byte PS_DECAYING          = 8;
    public static final byte PS_MOVE_TO_WAYPOINT  = 9;
    public static final byte PS_USE_SKILL         = 10;
    public static final byte PS_MOVE_TO           = 11;
    public static final byte PS_EFFECT_ACTION     = 12;
    public static final byte PS_EFFECT_ACTION2    = 13;
    public static final byte PS_PET_DEFAULT       = 14;
    public static final byte PS_MOVE_TO_TARGET    = 15;
    public static final byte PS_MOVE_SUPER_PT     = 16;
    public static final byte PS_MOVE_FREEWAY      = 17;
    public static final byte PS_MOVE_FORMATION    = 18;

    public static final int DF_ONE_TIME_METHOD = 0x20000000;
    public static final int DF_NOT_INTERRUPTABLE = 0x40000000;

    public static final byte BLOCKED_ATTACK_NONE = 0;
    public static final byte BLOCKED_ATTACK_LANE = 1;
    public static final byte BLOCKED_ATTACK_RING = 2;

    static final float MAX_DESIRE_VALUE = 3.3e30f;
    private static final float IMMEDIATE_VALUE = -1.0f;
    private static final int IMMEDIATE_INDEX = -2;
    private static final int INITIAL_SIZE = 4;
    // First growth tier above the usual 50-entry queue. Never cap live desires.
    private static final int RELEASE_IDLE_CAPACITY = 64;

    static final float MOVE_AROUND_VALUE = 5.0f;
    private static final long DECAY_INTERVAL_MS = 5_000L;

    // Pair BoostUp and BoostDown with the same numbers across a GM reload.
    private final CAIParameter parameters;

    // A single ordinary desire needs no backing arrays. Keep small heaps
    // for reuse and return large ones to inline storage after combat.
    private byte inlineState = PS_MOVE_AROUND;
    private int inlineTargetId;
    private float inlineValue = MOVE_AROUND_VALUE;
    private boolean inlineBoosted;

    // Only the fixed PS_* states enter the heap. Both flags travel with the
    // slot through swaps and growth. Immediate states keep all eight bits.
    private static final int BOOSTED = 0x80;
    private static final int FORCE_ATTACK = 0x40;
    private static final int STATE_MASK = 0x3f;
    private byte[] slotTags;
    private int[] targetIds;
    private float[] values;

    // A slot has exactly one action. ATTACK uses [move type, level difference,
    // boost bits], USE_SKILL uses [skill ID, flags, boost bits]. Ordinary attacks
    // need no payload until the first custom attack or skill joins the heap.
    private static final int PAYLOAD_WORDS = 3;
    private int[] payload;
    private int immediateAttackMoveType;
    private boolean immediateAttackFlag;
    private boolean releasedThisPeriod;
    private int immediateAttackEffectPointBits;
    private int immediateAttackOffset;

    private int size = 1;

    // CDesire::value (+0xA0).  Heap rebuilding is deferred until the next
    // selection so that several changes in the same AI tick cost one pass.
    private boolean heapDirty;

    // Native CDesirePQ::AddValue(-1.0f) copies a desire to the dedicated
    // member at +0x50 and sets +0x48. _GetTopDesire returns that member
    // before consulting the ordinary max heap. Only its key is represented
    // here until the remaining native desire payloads are integrated.
    private boolean immediatePresent;
    private byte immediateState;
    private int immediateTargetId;
    private int immediateSkillId;
    private boolean activeImmediate;

    /** Current desire identity includes skill id for PS_USE_SKILL. */
    private byte activeState = -1;
    private int activeTargetId;
    private int activeSkillId;

    // L1 admits one nearest ground-item desire at a time. Identity is kept
    // separately from its primitive heap key so reused IDs never alias.
    private CItem getItemDesire;
    private CItem getItemAction;

    // Temporary target override uses the already allocated desire queue.
    // Neither actor is inserted into the ordinary hate or attack ledgers here.
    private volatile User cloakFocus;
    private CCreature cloakOriginal;

    private long lastDecayAt;

    private CDesirePQ(final long nowMs, CAIParameter parameters) {
        this.parameters = parameters;
        lastDecayAt = nowMs;
    }

    /** A patrol can specialize an idle walk only after the normal PQ has picked
     * it. Never insert a second movement key that could outlive the route. */
    public static boolean canMoveSuperPoint(CNPC npc) {
        return npc != null && npc.getTarget() == null && npc.getMaster() == null
                && npc.isMovable() && !npc.isRest() && !npc.HasSpecialAction()
                && npc.getMobGroupInfo() == null && !npc.isDestroyed() && !npc.isDead()
                && npc.getCurrentHp() > 0 && npc.getHiddenStatus() == CNPC.HIDDEN_STATUS_NONE
                && (npc instanceof CMonster monster && !hasBlockedAttack(monster)
                    || npc instanceof l1j.server.server.model.Instance.CGuard
                    || npc instanceof l1j.server.server.model.Instance.CCastleGuard);
    }

    public static boolean isActive(final CMonster npc) {
        return npc != null && npc._desirePQ != null;
    }

    /**
     * warrior::NO_DESIRE -> AddMoveAroundDesire(5, 5).
     *
     * The old adapter only created CDesirePQ after SEE/ATTACKED, so a monster
     * with no prior hate event never entered PS_MOVE_AROUND at all.  The AI
     * dispatcher calls this when it is about to choose a desire.
     */
    public static void onNoDesire(
            final CMonster npc,
            final long nowMs) {

        if (npc == null) {
            return;
        }

        final CDesirePQ pq =
                ensure(npc, nowMs);

        if (pq.size == 0) {
            pq.addMoveAround();
        }
    }

    private static CDesirePQ ensure(
            final CMonster npc,
            final long nowMs) {

        CDesirePQ pq = npc._desirePQ;
        if (pq == null) {
            pq = new CDesirePQ(nowMs, CNPCAIManager.GetAIParameter(npc));
            npc._desirePQ = pq;
        }
        return pq;
    }

    // ------------------------------------------------------------------
    // Retail script event adapters
    // ------------------------------------------------------------------

    public static void addSightAttack(
            final CMonster npc,
            final CCreature target,
            final long nowMs) {

        if (!validActorTarget(npc, target)) {
            return;
        }

        if (npc.isDead() || npc.getCurrentHp() <= 0) return;
        addAttackDesireEx(npc, target, ensure(npc, nowMs).parameters.sightAttack(), nowMs);
    }

    public static void addAttacked(
            final CMonster npc,
            final CCreature attacker,
            final int damage,
            final long nowMs) {

        // warrior::ATTACKED calls AddAttackDesire even for 0 damage.
        // A zero-valued PS_ATTACK is a real desire key (and may receive
        // Attack_BoostValue on activation); skipping it loses a hit event.
        if (!validActorTarget(npc, attacker) || damage < 0) {
            return;
        }

        final int maxHp = npc.getMaxHp();
        if (maxHp <= 0) {
            return;
        }

        if (npc.isDead() || npc.getCurrentHp() <= 0) return;
        final float value = ((float) damage / (float) maxHp)
                * ensure(npc, nowMs).parameters.attackedScale();

        addAttackDesireEx(npc, attacker, value, nowMs);
    }

    public static boolean addClanAttacked(
            final CMonster npc,
            final CCreature attacker,
            final int damage,
            final long nowMs) {

        if (!validActorTarget(npc, attacker)
                || damage <= 0) {
            return false;
        }

        // warrior::CLAN_ATTACKED checks GetLifeTime() > 7.
        if (nowMs - npc._desireCreatedAtMs <= 7_000L) {
            return false;
        }

        final int maxHp = npc.getMaxHp();
        if (maxHp <= 0) {
            return false;
        }

        if (npc.isDead() || npc.getCurrentHp() <= 0) return false;
        final float value = ((float) damage / (float) maxHp)
                * ensure(npc, nowMs).parameters.clanAttackedScale();

        if (value <= 0.0f) {
            return false;
        }

        return addAttackDesireEx(npc, attacker, value, nowMs);
    }

    // ------------------------------------------------------------------
    // L1 body-block -> MOVE_AROUND bridge
    // ------------------------------------------------------------------

    /**
     * Keep the ATTACK desire/value intact, but temporarily make this exact
     * target non-runnable. Another ATTACK desire may take over first; when
     * none exists, ordinary PS_MOVE_AROUND becomes the runnable fallback.
     */
    public static void blockAttackForMoveAround(
            final CMonster npc,
            final CCreature target,
            final int blockedX,
            final int blockedY) {

        if (!validActorTarget(npc, target)) {
            return;
        }

        npc._desireBlockedAttackTargetId =
                target.getId();
        npc._desireBlockedAttackMode =
                BLOCKED_ATTACK_LANE;

        npc._desireBlockedLanePos =
                ((blockedX & 0xffff) << 16)
                        | (blockedY & 0xffff);

        clearResumeReservation(npc);
    }

    public static void blockAttackForMoveAroundRing(
            final CMonster npc,
            final CCreature target) {

        if (!validActorTarget(npc, target)) {
            return;
        }

        npc._desireBlockedAttackTargetId =
                target.getId();
        npc._desireBlockedAttackMode =
                BLOCKED_ATTACK_RING;
        npc._desireBlockedLanePos = 0;
        clearResumeReservation(npc);
    }

    public static byte blockedAttackMode(
            final CMonster npc) {

        return npc != null
                ? npc._desireBlockedAttackMode
                : BLOCKED_ATTACK_NONE;
    }

    public static boolean hasBlockedAttack(
            final CMonster npc) {

        return npc != null
                && npc._desireBlockedAttackTargetId != 0;
    }

    public static CCreature blockedAttackTarget(
            final CMonster npc) {

        if (npc == null
                || npc._desireBlockedAttackTargetId == 0) {
            return null;
        }

        return resolveTarget(
                npc,
                npc._desireBlockedAttackTargetId);
    }

    /**
     * _desireResumeAttackPos is not just bookkeeping: it owns an actual
     * TileOccupancyNpc reservation. Never zero the fields without cancelling
     * that reservation first, otherwise a dead/retargeted NPC leaves a ghost
     * melee slot until the reservation TTL expires.
     */
    private static void clearResumeReservation(
            final CMonster npc) {

        if (npc == null) {
            return;
        }

        final int packed =
                npc._desireResumeAttackPos;

        if (packed != 0) {
            COLLISION.cancelNpcMove(
                    npc._desireResumeAttackTerrain,
                    (packed >>> 16) & 0xffff,
                    packed & 0xffff,
                    npc.getId());
        }

        npc._desireResumeAttackTargetId = 0;
        npc._desireResumeAttackTargetPos = 0;
        npc._desireResumeAttackPos = 0;
        npc._desireResumeAttackTerrain = null;
        npc._desireResumeAttackBlockedRetries = 0;
    }

    /**
     * Release only the temporary runnable gate. The ATTACK desire itself was
     * never removed, so the next topState() immediately re-evaluates it.
     */
    public static void releaseBlockedAttack(
            final CMonster npc) {

        if (npc != null) {
            // The blocked ATTACK gate and a newly selected melee claim may
            // belong to different target IDs. Clearing gate A must not
            // release a live reservation already acquired for target B.
            final int blockedId = npc._desireBlockedAttackTargetId;
            if (blockedId != 0
                    && npc._desireResumeAttackTargetId == blockedId) {
                clearResumeReservation(npc);
            }
            npc._desireBlockedAttackTargetId = 0;
            npc._desireBlockedLanePos = 0;
            npc._desireBlockedAttackMode = BLOCKED_ATTACK_NONE;
        }
    }

    public static void releaseBlockedAttack(
            final CMonster npc,
            final CCreature target) {

        if (npc == null || target == null) {
            return;
        }

        if (npc._desireBlockedAttackTargetId
                == target.getId()) {
            if (npc._desireResumeAttackTargetId == target.getId()) {
                clearResumeReservation(npc);
            }
            npc._desireBlockedAttackTargetId = 0;
            npc._desireBlockedLanePos = 0;
            npc._desireBlockedAttackMode = BLOCKED_ATTACK_NONE;
        }
    }

    /**
     * Release the temporarily blocked ATTACK gate after a melee slot has
     * already been reserved. Unlike releaseBlockedAttack(), this must not
     * cancel the caller's newly refreshed TileOccupancyNpc claim.
     */
    public static void releaseBlockedAttackGateOnly(
            final CMonster npc,
            final CCreature target) {

        if (npc == null || target == null
                || npc._desireBlockedAttackTargetId != target.getId()) {
            return;
        }
        npc._desireBlockedAttackTargetId = 0;
        npc._desireBlockedLanePos = 0;
        npc._desireBlockedAttackMode = BLOCKED_ATTACK_NONE;
    }

    // ------------------------------------------------------------------
    // CDesirePQ-like operations
    // ------------------------------------------------------------------

    /** Special CDesirePQ::AddValue(-1.0f) branch, independent of heap size. */
    public static void addImmediateDesire(
            final CMonster npc,
            final byte state,
            final int targetId,
            final long nowMs) {

        if (npc != null) {
            ensure(npc, nowMs).addValue(
                    state, targetId, IMMEDIATE_VALUE, nowMs);
        }
    }

    /**
     * CDesireFactory::MakeAttack (0x0041B520) stores its incoming desire
     * value without taking an absolute value. The -1.0f case must reach
     * CDesirePQ::AddValue's dedicated immediate slot unchanged.
     */
    public static boolean addAttackDesire(
            final CMonster npc,
            final CCreature target,
            final float desireValue,
            final long nowMs) {
        if (!canAddAttack(npc, target, desireValue)) return false;
        final var pq = ensure(npc, nowMs);
        return pq.addAttack(target.getId(), 0, false, desireValue, pq.parameters.attackBoost(), 0, nowMs);
    }

    private static boolean canAddAttack(CMonster npc, CCreature target, float value) {
        return npc != null && !npc.isDead() && npc.getCurrentHp() > 0
                && validActorTarget(npc, target) && Float.isFinite(value);
    }

    public static boolean addAttackDesire(
            final CMonster npc,
            final CCreature target,
            final int moveType,
            final boolean flag,
            final float desireValue,
            final float boost,
            final int levelDifference,
            final long nowMs) {

        if (!canAddAttack(npc, target, desireValue) || !Float.isFinite(boost)) return false;
        return ensure(npc, nowMs).addAttack(target.getId(), moveType, flag, desireValue, boost,
                levelDifference, nowMs);
    }

    private boolean addAttack(int id, int moveType, boolean flag, float desireValue,
            float boost, int levelDifference, long nowMs) {
        if (desireValue == IMMEDIATE_VALUE) {
            addValue(PS_ATTACK, id, desireValue, nowMs);
            immediateAttackMoveType = moveType;
            immediateAttackFlag = flag;
            immediateAttackEffectPointBits = Float.floatToRawIntBits(boost);
            immediateAttackOffset = levelDifference;
            return true;
        }

        decay(nowMs);
        int index = findKey(PS_ATTACK, id);
        if (index < 0) {
            index = size;
            addKey(PS_ATTACK, id, desireValue);
            if (moveType != 0 || levelDifference != 0 || boost != parameters.attackBoost()) {
                putPayload(index, moveType, levelDifference, boost);
            }
        } else {
            // Duplicate targets keep their original move type, offset and boost.
            accumulate(index, desireValue);
        }
        if (flag) {
            if (slotTags == null) ensureCapacity(INITIAL_SIZE);
            slotTags[index] |= FORCE_ATTACK;
        } else if (slotTags != null) {
            slotTags[index] &= ~FORCE_ATTACK;
        }
        return true;
    }

    public static boolean addAttackDesireEx(
            final CMonster npc,
            final CCreature target,
            final float desireValue,
            final long nowMs) {
        if (!canAddAttack(npc, target, desireValue)) return false;
        // Native AddAttackDesireEx adds a secondary master desire *before*
        // adding the original target desire (0x00485D9D / 0x00485DCC).
        if (target instanceof CNPC) {
            final CCreature master;
            if (target instanceof CPet) {
                master = ((CPet) target).get_master();
            } else {
                master = ((CNPC) target).getMaster();
            }
            if (master != null && validActorTarget(npc, master)) {
                CDesireFactory.MakeAttack(npc, master,
                        desireValue >= 0.0f ? 5.0f : -5.0f, nowMs);
            }
        }
        return CDesireFactory.MakeAttack(npc, target, desireValue, nowMs);
    }

    private void putPayload(final int index, final int first, final int second, final float boost) {
        if (payload == null) {
            if (slotTags == null) ensureCapacity(INITIAL_SIZE);
            payload = new int[slotTags.length * PAYLOAD_WORDS];
            // Preserve the implicit boost of ordinary attacks already in the heap.
            for (int i = 0; i < size; i++) {
                if (stateAt(i) == PS_ATTACK) {
                    payload[i * PAYLOAD_WORDS + 2] = Float.floatToRawIntBits(parameters.attackBoost());
                }
            }
        }
        final int pos = index * PAYLOAD_WORDS;
        payload[pos] = first;
        payload[pos + 1] = second;
        payload[pos + 2] = Float.floatToRawIntBits(boost);
    }

    /** Read fields from the active CDesireFactory::MakeAttack payload. */
    public static int activeAttackMoveType(final CMonster npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return 0;
        if (pq.activeImmediate) return pq.immediateAttackMoveType;
        final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
        return i >= 0 && pq.payload != null ? pq.payload[i * PAYLOAD_WORDS] : 0;
    }

    public static boolean activeAttackFlag(final CMonster npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return false;
        if (pq.activeImmediate) return pq.immediateAttackFlag;
        final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
        return i >= 0 && pq.slotTags != null && (pq.slotTags[i] & FORCE_ATTACK) != 0;
    }

    public static float activeAttackAuxFloat(final CMonster npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return 0;
        if (pq.activeImmediate) return Float.intBitsToFloat(pq.immediateAttackEffectPointBits);
        final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
        return i >= 0 ? pq.boostFor(i) : 0.0f;
    }

    public static int activeAttackAuxInt(final CMonster npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return 0;
        if (pq.activeImmediate) return pq.immediateAttackOffset;
        final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
        return i >= 0 && pq.payload != null ? pq.payload[i * PAYLOAD_WORDS + 1] : 0;
    }

    public static boolean addUseSkillDesire(
            final CMonster npc,
            final int targetId,
            final int skillId,
            final int moveType,
            final int flags,
            final float value,
            final float boost,
            final int extra,
            final long nowMs) {

        if (npc == null || skillId <= 0 || targetId < 0
                || !Float.isFinite(value) || !Float.isFinite(boost)) {
            return false;
        }
        // The dispatcher uses the skill key, flags and boost. Keep moveType
        // and extra in the factory API without storing them in every heap slot.
        ensure(npc, nowMs).addSkillValue(targetId, skillId, flags, value, boost, nowMs);
        return true;
    }

    /** Snapshot of the currently selected skill desire; never scans the heap. */
    public static int activeSkillId(final CMonster npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        return pq != null && pq.activeState == PS_USE_SKILL
                ? pq.activeSkillId : 0;
    }

    public static int activeSkillTargetId(final CMonster npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        return pq != null && pq.activeState == PS_USE_SKILL
                ? pq.activeTargetId : 0;
    }

    public static CCreature activeSkillTarget(final CMonster npc) {
        final int targetId = activeSkillTargetId(npc);
        if (targetId == 0) {
            return npc; // self-cast desire
        }
        final CCreature target = resolveTarget(npc, targetId);
        return validActorTarget(npc, target) ? target : null;
    }

    /** Consumes only the executed skill key, leaving ATTACK and other skills. */
    public static boolean removeUseSkillDesire(
            final CMonster npc,
            final int targetId,
            final int skillId) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null) {
            return false;
        }
        if (pq.immediatePresent && pq.immediateState == PS_USE_SKILL
                && pq.immediateTargetId == targetId
                && pq.immediateSkillId == skillId) {
            pq.removeImmediate();
            return true;
        }
        final int index = pq.findSkillKey(targetId, skillId);
        if (index < 0) {
            return false;
        }
        pq.removeAt(index);
        if (pq.size == 0) {
            pq.addMoveAround();
        }
        return true;
    }

    public static boolean UseSkillFinished(
            final CMonster npc,
            final int targetId,
            final int skillId,
            final boolean well) {

        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || skillId <= 0) return false;

        if (well) {
            return removeUseSkillDesire(npc, targetId, skillId);
        }

        final int index = pq.findSkillKey(targetId, skillId);
        if (index < 0) return false;

        if ((pq.payload[index * PAYLOAD_WORDS + 1] & DF_ONE_TIME_METHOD) != 0) {
            pq.removeAt(index);
            if (pq.size == 0) pq.addMoveAround();
            return true;
        }

        if (pq.isBoosted(index)) {
            pq.values[index] -= pq.boostFor(index);
            pq.slotTags[index] &= ~BOOSTED;
            pq.heapDirty = true;
        }
        return true;
    }

    public static boolean addGetItem(final CMonster npc,
            final CItem item, final float value, final long nowMs) {
        if (npc == null || item == null || npc.isDead() || npc.isDestroyed()
                || npc.getCurrentHp() <= 0 || item.getId() <= 0
                || item.getMapId() != npc.getMapId()
                || !Float.isFinite(value) || value <= 0.0f) return false;
        final CDesirePQ pq = ensure(npc, nowMs);
        if (pq.getItemDesire == item && pq.findKey(PS_GET_ITEM, item.getId()) >= 0) {
            npc._targetItem = item;
            return true;
        }
        if (pq.getItemDesire != null) {
            pq.removeKey(PS_GET_ITEM, pq.getItemDesire.getId());
        }
        pq.getItemDesire = item;
        npc._targetItem = item;
        pq.addValue(PS_GET_ITEM, item.getId(), value, nowMs);
        return true;
    }

    public static CItem getItemDesire(final CMonster npc) {
        return npc._desirePQ == null ? null : npc._desirePQ.getItemDesire;
    }

    public static void SetAsGetItem(final CMonster npc,
            final CItem item) {
        if (npc._desirePQ != null) npc._desirePQ.getItemAction = item;
    }

    public static CItem getItemAction(final CMonster npc) {
        return npc._desirePQ == null ? null : npc._desirePQ.getItemAction;
    }

    public static void RemoveGetItem(final CMonster npc,
            final CItem item) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq != null && item != null && pq.getItemDesire == item) {
            pq.getItemDesire = null;
            pq.removeKey(PS_GET_ITEM, item.getId());
        }
    }

    public static boolean beginCloakFocus(CMonster npc, User wearer, long nowMs) {
        final CDesirePQ pq = npc._desirePQ;
        final CCreature original = npc.getTarget();
        if (pq == null || pq.cloakOriginal != null || original == wearer
                || npc.isCastingSkill()
                || (npc instanceof CIceMan iceMan && iceMan.isCastAnimationActive())
                || !canResumeCloakOriginal(npc, original)
                || !NpcEventFactory.isCloakFocusCandidate(npc, wearer)) return false;
        if (!CNpcController.isCombatAction(CNpcController.currentAction(npc))
                && pq.activateTop(npc, nowMs) != PS_ATTACK) return false;
        pq.cloakOriginal = original;
        pq.cloakFocus = wearer;
        npc._target = wearer;
        return true;
    }

    public static boolean hasCloakFocus(CMonster npc, User wearer) {
        final CDesirePQ pq = npc._desirePQ;
        return pq != null && pq.cloakFocus == wearer;
    }

    public static boolean isCloakFocus(CMonster npc, CCreature target) {
        return target instanceof User wearer && hasCloakFocus(npc, wearer)
                && npc.getTarget() == wearer && NpcEventFactory.isCloakFocusCandidate(npc, wearer);
    }

    /** The next attack consumes the resume after the original target is chosen. */
    public static boolean refreshCloakFocus(CMonster npc) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq == null || pq.cloakFocus == null) return false;
        if (npc.getTarget() == pq.cloakFocus && canResumeCloakOriginal(npc, pq.cloakOriginal)
                && NpcEventFactory.isCloakFocusCandidate(npc, pq.cloakFocus)) return false;
        return releaseCloakFocus(npc);
    }

    public static boolean releaseCloakFocus(CMonster npc) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq == null || pq.cloakFocus == null) return false;
        final User former = pq.cloakFocus;
        pq.cloakFocus = null;
        if (npc.getTarget() != former) {
            pq.cloakOriginal = null;
            return false;
        }
        if (!canResumeCloakOriginal(npc, pq.cloakOriginal)) pq.cloakOriginal = null;
        npc._target = pq.cloakOriginal;
        return true;
    }

    public static void completeCloakResume(CMonster npc, CCreature target) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq != null && pq.cloakFocus == null && pq.cloakOriginal == target) pq.cloakOriginal = null;
    }

    private static boolean canResumeCloakOriginal(CMonster npc, CCreature original) {
        if (!validActorTarget(npc, original) || original.getMap() != npc.getMap()
                || CWorld.getInstance().findObject(original.getId()) != original) return false;
        if (original instanceof CNPC actor && actor.isDestroyed()) return false;
        return !(original instanceof User pc)
                || (!pc.get_teleport() && !pc.isGhost() && !pc.isPrivateShop() && !pc.isLogoutStarted());
    }

    private CCreature cloakAttackTarget(CMonster npc) {
        if (cloakOriginal == null) return null;
        if (cloakFocus != null) return isCloakFocus(npc, cloakFocus) ? cloakFocus : null;
        if (canResumeCloakOriginal(npc, cloakOriginal)) return cloakOriginal;
        cloakOriginal = null;
        return null;
    }

    public static byte topState(
            final CMonster npc,
            final long nowMs) {

        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null) {
            return -1;
        }

        if (pq.cloakAttackTarget(npc) != null) return PS_ATTACK;
        return pq.activateTop(npc, nowMs);
    }

    public static boolean isMoveAroundTop(
            final CMonster npc,
            final long nowMs) {

        return topState(npc, nowMs) == PS_MOVE_AROUND;
    }

    /**
     * Resolve an ATTACK immediately after topState in the same AI decision.
     * Only the current target of an unchanged, ordinary heap root qualifies.
     * Recheck after the actor reads as well: they can invalidate the selection.
     */
    public CCreature GetTopDesire(CMonster npc, CCreature current, long nowMs) {
        if (current != null && isCurrentAttack(npc, current)
                && isAttackRunnable(npc, current) && isCurrentAttack(npc, current)) {
            return current;
        }
        return topAttackTarget(npc, nowMs);
    }

    private boolean isCurrentAttack(CMonster npc, CCreature current) {
        return npc != null && npc._desirePQ == this && npc.getTarget() == current
                && !heapDirty && !immediatePresent && !activeImmediate
                && cloakOriginal == null && getItemDesire == null
                && !hasBlockedAttack(npc) && !npc.hasPendingHate()
                && size > 0 && activeState == PS_ATTACK && activeTargetId == current.getId()
                && stateAt(0) == PS_ATTACK && targetIdAt(0) == activeTargetId;
    }

    public static CCreature topAttackTarget(
            final CMonster npc,
            final long nowMs) {

        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null) {
            return null;
        }

        final CCreature cloakTarget = pq.cloakAttackTarget(npc);
        if (cloakTarget != null) return cloakTarget;
        for (int guard = pq.size; guard >= 0; guard--) {
            if (pq.activateTop(npc, nowMs) != PS_ATTACK) {
                return null;
            }

            final int index = pq.activeImmediate
                    ? IMMEDIATE_INDEX
                    : pq.findKey(
                            pq.activeState,
                            pq.activeTargetId);

            if (index < 0 && index != IMMEDIATE_INDEX) {
                return null;
            }
            if (index >= 0 && pq.stateAt(index) != PS_ATTACK) {
                return null;
            }

            final int targetId = index == IMMEDIATE_INDEX
                    ? pq.immediateTargetId
                    : pq.targetIdAt(index);
            final CCreature target =
                    resolveTarget(npc, targetId);

            if (target == null) {
                pq.removeKey(PS_ATTACK, targetId);
                continue;
            }

            if (!isAttackRunnable(npc, target)) {
                return null;
            }

            return target;
        }

        return null;
    }

    /**
     * Add one ATTACK candidate only when that exact key does not already exist.
     * BLOCKED retarget applies the sight score as a floor, once.
     */
    public static boolean ensureAttackCandidate(
            final CMonster npc,
            final CCreature target,
            final long nowMs) {

        if (!validActorTarget(npc, target)) {
            return false;
        }

        final CDesirePQ pq =
                ensure(npc, nowMs);

        pq.decay(nowMs);

        final int index =
                pq.findKey(
                        PS_ATTACK,
                        target.getId());

        if (index >= 0) {
            /*
             * BLOCKED retarget priority:
             * an ATTACKED event may already have created this key with a very
             * small value. While the current target is physically blocked,
             * a recognized alternate target must beat MOVE_AROUND(5) instead
             * of being ignored behind random-walk.
             *
             * Floor only; never add the sight score again on each retry.
             */
            if (pq.valueAt(index) < pq.parameters.sightAttack()) {
                pq.setValueAt(index, pq.parameters.sightAttack());
            }

            return true;
        }

        pq.addValue(
                PS_ATTACK,
                target.getId(),
                pq.parameters.sightAttack(),
                nowMs);

        return true;
    }

    public static boolean prioritizeMoveAroundAttacker(
            final CMonster npc,
            final CCreature attacker,
            final long nowMs) {

        if (!ensureAttackCandidate(npc, attacker, nowMs)) {
            return false;
        }

        final CDesirePQ pq = npc._desirePQ;
        final int index = pq.findKey(PS_ATTACK, attacker.getId());
        if (index < 0) {
            return false;
        }
        if (pq.slotTags == null) return true;

        float priority = pq.values[index];
        for (int i = 0; i < pq.size; i++) {
            if (i == index || pq.stateAt(i) != PS_ATTACK) {
                continue;
            }
            final CCreature other = resolveTarget(npc, pq.targetIds[i]);
            if (validActorTarget(npc, other) && pq.values[i] >= priority) {
                priority = pq.values[i] + 1.0f;
            }
        }
        pq.values[index] = priority;
        pq.heapDirty = true;
        return true;
    }

    /**
     * A creature physically blocking the current lane is an explicit exception:
     * make that exact ATTACK desire win the next PQ arbitration.
     *
     * This is only used for a real occupancy blocker (PC/Pet/Summon/Companion),
     * never for ordinary alternate-player retargeting.
     */
    public static boolean promotePhysicalBlocker(
            final CMonster npc,
            final CCreature target,
            final long nowMs) {

        if (!ensureAttackCandidate(
                npc,
                target,
                nowMs)) {

            return false;
        }

        final CDesirePQ pq =
                npc._desirePQ;

        if (pq == null) {
            return false;
        }

        pq.decay(nowMs);

        final int index =
                pq.findKey(
                        PS_ATTACK,
                        target.getId());

        if (index < 0) {
            return false;
        }
        if (pq.slotTags == null) return true;

        float top =
                -Float.MAX_VALUE;

        for (int i = 0; i < pq.size; i++) {
            if (i == index
                    || pq.stateAt(i) != PS_ATTACK) {
                continue;
            }

            final CCreature other =
                    resolveTarget(
                            npc,
                            pq.targetIds[i]);

            if (!validActorTarget(
                    npc,
                    other)) {
                continue;
            }

            if (pq.values[i] > top) {
                top = pq.values[i];
            }
        }

        if (top == -Float.MAX_VALUE) {
            top = 0.0f;
        }

        if (pq.values[index] <= top) {
            pq.values[index] = top + 1.0f;
            pq.heapDirty = true;
        }

        return true;
    }

    public static CCreature GetTopDesire(
            final CMonster npc,
            final int excludedTargetId) {

        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null) {
            return null;
        }

        if (pq.immediatePresent
                && pq.immediateState == PS_ATTACK
                && pq.immediateTargetId != excludedTargetId) {
            final CCreature immediate =
                    resolveTarget(npc, pq.immediateTargetId);
            if (isAttackRunnable(npc, immediate)) {
                return immediate;
            }
        }

        if (pq.slotTags == null) {
            if (pq.size == 0 || pq.inlineState != PS_ATTACK || pq.inlineTargetId == excludedTargetId) return null;
            final CCreature target = resolveTarget(npc, pq.inlineTargetId);
            return isAttackRunnable(npc, target) ? target : null;
        }

        CCreature best = null;
        float bestValue = -Float.MAX_VALUE;
        for (int i = 0; i < pq.size; i++) {
            if (pq.stateAt(i) != PS_ATTACK
                    || pq.targetIds[i] == excludedTargetId
                    || pq.values[i] < bestValue) {
                continue;
            }

            final CCreature candidate =
                    resolveTarget(npc, pq.targetIds[i]);
            if (isAttackRunnable(npc, candidate)) {
                best = candidate;
                bestValue = pq.values[i];
            }
        }
        return best;
    }

    public static boolean hasOtherAttack(
            final CMonster npc,
            final int excludedTargetId) {
        return GetTopDesire(npc, excludedTargetId) != null;
    }

    private static void retireAttackHandoff(
            final CMonster npc,
            final int targetId) {
        if (npc == null || targetId == 0) return;
        if (npc._desireResumeAttackTargetId == targetId) {
            clearResumeReservation(npc);
        }
        if (npc._desireBlockedAttackTargetId == targetId) {
            npc._desireBlockedAttackTargetId = 0;
            npc._desireBlockedLanePos = 0;
            npc._desireBlockedAttackMode = BLOCKED_ATTACK_NONE;
        }
    }

    public static boolean removeAttack(
            final CMonster npc,
            final CCreature target) {
        return target != null && removeAttack(npc, target.getId());
    }

    public static boolean removeAttack(
            final CMonster npc,
            final int targetId) {
        if (npc == null || npc._desirePQ == null || targetId == 0) {
            return false;
        }

        final boolean removed =
                npc._desirePQ.removeKey(PS_ATTACK, targetId);
        retireAttackHandoff(npc, targetId);
        return removed;
    }

    public static void removeAllAttack(
            final CMonster npc) {

        if (npc == null || npc._desirePQ == null) {
            return;
        }

        npc._desirePQ.removeAll(PS_ATTACK);
        clearResumeReservation(npc);
        npc._desireBlockedAttackTargetId = 0;
        npc._desireBlockedLanePos = 0;
        npc._desireBlockedAttackMode = BLOCKED_ATTACK_NONE;
    }

    public static void randomizeAttack(
            final CMonster npc) {

        if (npc == null || npc._desirePQ == null) {
            return;
        }

        npc._desirePQ.randomize(PS_ATTACK);
    }

    public static void clear(final CMonster npc) {
        if (npc == null) {
            return;
        }

        npc._desirePQ = null;
        npc._desireMoveAroundCounter = -1;
        npc._desireMoveAroundDecisionAtMs = 0L;
        npc._randomMoveDistance = 0;
        npc._randomMoveDirection = 0;
        npc._desireMoveAroundTargetX = 0;
        npc._desireMoveAroundTargetY = 0;
        clearResumeReservation(npc);
        npc._desireBlockedAttackTargetId = 0;
        npc._desireBlockedLanePos = 0;
        npc._desireBlockedAttackMode = BLOCKED_ATTACK_NONE;
        npc._desireMoveAroundWaitKind = 0;
    }

    public static void leaveMoveAround(final CMonster npc) {
        if (npc == null) {
            return;
        }

        /*
         * Do not reset the native dMoveAround counter merely because another
         * desire became active. The counter belongs to CNPC state and is reset
         * by dMoveAround itself on accepted movement; only L1 adapter runtime
         * is discarded here.
         */
        npc._desireMoveAroundDecisionAtMs = 0L;
        npc._desireMoveAroundWaitKind = 0;
        npc._randomMoveDistance = 0;
        npc._randomMoveDirection = 0;
        npc._desireMoveAroundTargetX = 0;
        npc._desireMoveAroundTargetY = 0;
    }

    private void addValue(
            final byte state,
            final int targetId,
            final float value,
            final long nowMs) {

        decay(nowMs);

        if (value == IMMEDIATE_VALUE) {
            // A raw state has no skill identity. Retire the previous payload
            // even when both immediate actions happen to be PS_USE_SKILL.
            removeImmediate();
            immediateState = state;
            immediateTargetId = targetId;
            immediatePresent = true;
            return;
        }

        final int existing = findKey(state, targetId);

        if (existing >= 0) {
            accumulate(existing, value);
            return;
        }

        // DesirePqSize (50). It inserts the new key and may issue a warning
        // when the configured threshold is exceeded. Keep every distinct key.
        addKey(state, targetId, value);
    }

    private void accumulate(final int index, final float value) {
        final float sum = valueAt(index) + value;
        setValueAt(index, sum > MAX_DESIRE_VALUE ? MAX_DESIRE_VALUE : sum);
    }

    private void addKey(final byte state, final int targetId, final float value) {
        if (slotTags == null && size == 0) {
            inlineState = state;
            inlineTargetId = targetId;
            inlineValue = value;
            size = 1;
            return;
        }
        ensureCapacity(size + 1);

        slotTags[size] = state;
        targetIds[size] = targetId;
        values[size] = value;
        if (payload != null && state == PS_ATTACK) {
            // Vacated and newly grown slots are zeroed. Only the boost is nonzero.
            payload[size * PAYLOAD_WORDS + 2] = Float.floatToRawIntBits(parameters.attackBoost());
        }
        size++;
        heapDirty = true;
    }

    private void addSkillValue(
            final int targetId,
            final int skillId,
            final int flags,
            final float value,
            final float boost,
            final long nowMs) {

        decay(nowMs);
        if (value == IMMEDIATE_VALUE) {
            // Replacing the immediate slot leaves an ordinary active key intact.
            removeImmediate();
            immediatePresent = true;
            immediateState = PS_USE_SKILL;
            immediateTargetId = targetId;
            immediateSkillId = skillId;
            return;
        }
        int index = findSkillKey(targetId, skillId);
        if (index >= 0) {
            accumulate(index, value);
            return;
        }
        ensureCapacity(size + 1);
        putPayload(size, skillId, flags, boost);
        slotTags[size] = PS_USE_SKILL;
        targetIds[size] = targetId;
        values[size] = value;
        size++;
        heapDirty = true;
    }

    private int findSkillKey(final int targetId, final int skillId) {
        if (payload == null) {
            return -1;
        }
        for (int i = 0; i < size; i++) {
            if (stateAt(i) == PS_USE_SKILL
                    && targetIds[i] == targetId
                    && payload[i * PAYLOAD_WORDS] == skillId) {
                return i;
            }
        }
        return -1;
    }

    private byte activateTop(
            final CMonster npc,
            final long nowMs) {

        decay(nowMs);
        pruneHardInvalidAttackTargets(npc);
        if (getItemDesire != null && (npc._targetItem != getItemDesire
                || getItemDesire.getMapId() != npc.getMapId())) {
            final CItem retired = getItemDesire;
            getItemDesire = null;
            removeKey(PS_GET_ITEM, retired.getId());
            if (npc._targetItem == retired) npc._targetItem = null;
        }

        int top = findTopRunnableIndex(npc);

        if (top == -1) {
            addMoveAround();
            top = findTopRunnableIndex(npc);

            if (top == -1) {
                return PS_IDLE;
            }
        }

        final byte topState = top == IMMEDIATE_INDEX
                ? immediateState : stateAt(top);
        final int topTargetId = top == IMMEDIATE_INDEX
                ? immediateTargetId : targetIdAt(top);
        final int topSkill = topState != PS_USE_SKILL ? 0
                : top == IMMEDIATE_INDEX ? immediateSkillId
                : payload[top * PAYLOAD_WORDS];

        if (isActiveKey(topState, topTargetId)
                && activeSkillId == topSkill
                && activeImmediate == (top == IMMEDIATE_INDEX)) {
            return topState;
        }


        activeState = -1;
        activeTargetId = 0;
        activeSkillId = 0;
        activeImmediate = false;

        top = findTopRunnableIndex(npc);
        if (top == IMMEDIATE_INDEX) {
            activeState = immediateState;
            activeTargetId = immediateTargetId;
            activeSkillId = immediateState == PS_USE_SKILL
                    ? immediateSkillId : 0;
            activeImmediate = true;
            return activeState;
        }

        if (top < 0) {
            addMoveAround();
            top = findTopRunnableIndex(npc);
        }

        if (top < 0) {
            return PS_IDLE;
        }

        activeState = stateAt(top);
        activeTargetId = targetIdAt(top);
        activeSkillId = activeState == PS_USE_SKILL
                ? payload[top * PAYLOAD_WORDS] : 0;
        return activeState;
    }

    private int findTopRunnableIndex(
            final CMonster npc) {

        // The L1 body-occupancy adapter must still suppress an ATTACK whose
        // target is temporarily blocked, or immediate A would endlessly
        // override the fallback heap without a runnable action.
        if (immediatePresent
                && (immediateState != PS_ATTACK
                        || isAttackRunnable(npc, resolveTarget(
                                npc, immediateTargetId)))) {
            return IMMEDIATE_INDEX;
        }
        if (size == 0) {
            return -1;
        }
        if (slotTags == null) return isRunnable(npc, inlineState, inlineTargetId) ? 0 : -1;
        makeHeapIfDirty();

        if (isRunnable(npc, stateAt(0), targetIds[0])) return 0;

        // L1-specific body-block adapter: a temporarily unrunnable ATTACK
        // remains in the reference design heap. Search the rest only in this case;
        // do not remove, change, or demote its stored desire value.
        int top = -1;
        float topValue = -Float.MAX_VALUE;
        for (int i = 1; i < size; i++) {
            if (!isRunnable(npc, stateAt(i), targetIds[i])) continue;
            if (top < 0 || values[i] > topValue) {
                top = i;
                topValue = values[i];
            }
        }
        return top;
    }

    private boolean isRunnable(final CMonster npc, final byte state, final int targetId) {
        if (state == PS_ATTACK) {
            return isAttackRunnable(npc, resolveTarget(npc, targetId));
        }
        if (state == PS_GET_ITEM) {
            return getItemDesire != null && npc._targetItem == getItemDesire
                    && targetId == getItemDesire.getId()
                    && npc.getTarget() == null && npc._desireBlockedAttackTargetId == 0;
        }
        return true;
    }

    private void makeHeapIfDirty() {
        if (!heapDirty) {
            return;
        }
        for (int i = (size >>> 1) - 1; i >= 0; i--) {
            siftDown(i);
        }
        heapDirty = false;
    }

    private void siftDown(int parent) {
        final int half = size >>> 1;
        while (parent < half) {
            int child = (parent << 1) + 1;
            final int right = child + 1;
            if (right < size && values[right] > values[child]) {
                child = right;
            }
            if (!(values[child] > values[parent])) {
                return;
            }
            final byte tag = slotTags[parent];
            slotTags[parent] = slotTags[child];
            slotTags[child] = tag;
            final int target = targetIds[parent];
            targetIds[parent] = targetIds[child];
            targetIds[child] = target;
            final float value = values[parent];
            values[parent] = values[child];
            values[child] = value;
            if (payload != null) {
                final int a = parent * PAYLOAD_WORDS, b = child * PAYLOAD_WORDS;
                for (int j = 0; j < PAYLOAD_WORDS; j++) {
                    final int word = payload[a + j];
                    payload[a + j] = payload[b + j];
                    payload[b + j] = word;
                }
            }
            parent = child;
        }
    }

    private void pruneHardInvalidAttackTargets(
            final CMonster npc) {

        if (immediatePresent && immediateState == PS_ATTACK) {
            final CCreature target = resolveTarget(npc, immediateTargetId);
            if (!validActorTarget(npc, target)) {
                final int invalidId = immediateTargetId;
                removeImmediate();
                retireAttackHandoff(npc, invalidId);
            }
        }

        // Invalid ATTACK desires may be pruned before a targetRemove event.
        // Retire the exact target's reservation and blocked gate as well.
        if (slotTags == null) {
            if (size != 0 && inlineState == PS_ATTACK
                    && !validActorTarget(npc, resolveTarget(npc, inlineTargetId))) {
                final int invalidId = inlineTargetId;
                removeAt(0);
                retireAttackHandoff(npc, invalidId);
            }
        } else {
            for (int i = size - 1; i >= 0; i--) {
                if (stateAt(i) != PS_ATTACK) continue;
                final int targetId = targetIds[i];
                if (!validActorTarget(npc, resolveTarget(npc, targetId))) {
                    removeAt(i);
                    retireAttackHandoff(npc, targetId);
                }
            }
        }

        if (npc != null && immediatePresent
                && immediateState == PS_USE_SKILL
                && immediateTargetId != 0
                && !validActorTarget(npc,
                        resolveTarget(npc, immediateTargetId))) {
            removeImmediate();
        }
        if (slotTags != null && npc != null) {
            for (int i = size - 1; i >= 0; i--) {
                if (stateAt(i) == PS_USE_SKILL && targetIds[i] != 0
                        && !validActorTarget(npc, resolveTarget(npc, targetIds[i]))) {
                    removeAt(i);
                }
            }
        }
        if (size == 0) {
            addMoveAround();
        }
    }

    private static CCreature resolveTarget(
            final CMonster npc,
            final int targetId) {

        if (npc == null || targetId == 0) {
            return null;
        }

        final CCreature current =
                npc.getTarget();

        if (current != null
                && current.getId() == targetId) {
            return current;
        }

        final CWorldObject obj =
                CWorld.getInstance()
                        .findObject(targetId);

        return obj instanceof CCreature
                ? (CCreature) obj
                : null;
    }

    private static boolean isAttackRunnable(
            final CMonster npc,
            final CCreature target) {

        /*
         * Native ATTACK desire runnable filtering is hard target validity.
         * Off-screen zero-hate suppression was an L1 adapter and could hide
         * the active ATTACK desire while the native action still owned it.
         */
        return validActorTarget(npc, target)
                && npc._desireBlockedAttackTargetId
                        != target.getId();
    }


    private void decay(final long nowMs) {
        if (nowMs - lastDecayAt < DECAY_INTERVAL_MS) {
            return;
        }

        // Retail checks the 5000ms gate and performs one Decay pass.
        lastDecayAt = nowMs;
        // If the queue filled and drained repeatedly, give its arrays back
        // at this gate only when it is still idle. Never arm another timer.
        releasedThisPeriod = false;
        if (slotTags != null && size == 1) releaseIdleStorage();

        if (slotTags == null) {
            if (size != 0) {
                final float decay = decayFor(inlineState);
                if (decay != 0.0f) {
                    inlineValue -= decay;
                    if (inlineValue <= 0.0f) removeAt(0);
                }
            }
        } else {
            for (int i = size - 1; i >= 0; i--) {
                final float decay = decayFor(stateAt(i));

                if (decay == 0.0f) continue;

                values[i] -= decay;
                heapDirty = true;

                if (values[i] <= 0.0f) removeAt(i);
            }
        }

        if (size == 0) {
            addMoveAround();
        }
    }

    private void addMoveAround() {
        if (findKey(PS_MOVE_AROUND, 0) < 0) addKey(PS_MOVE_AROUND, 0, MOVE_AROUND_VALUE);
    }

    private boolean removeKey(
            final byte state,
            final int targetId) {

        if (immediatePresent
                && immediateState == state
                && immediateTargetId == targetId) {
            removeImmediate();
            return true;
        }

        final int index = findKey(state, targetId);
        if (index < 0) {
            return false;
        }

        removeAt(index);

        if (size == 0) {
            addMoveAround();
        }

        return true;
    }

    private void removeAll(final byte state) {
        if (immediatePresent && immediateState == state) {
            removeImmediate();
        }
        if (slotTags == null) {
            if (size != 0 && inlineState == state) removeAt(0);
        } else {
            for (int i = size - 1; i >= 0; i--) {
                if (stateAt(i) == state) removeAt(i);
            }
        }

        if (size == 0) {
            addMoveAround();
        }
    }

    /**
     * Retail RandomizeDesire behavior: existing values are integer-truncated
     * and permuted among desires of the same state. No target scan/addition.
     */
    private void randomize(final byte state) {
        if (size <= 1) return;
        int count = 0;

        for (int i = 0; i < size; i++) {
            if (stateAt(i) == state) {
                count++;
            }
        }

        if (count <= 1) {
            return;
        }


        // Allocation-free Fisher-Yates over same-state slots.
        for (int logical = count - 1; logical > 0; logical--) {
            final int pick = GameRandom.nextInt(logical + 1);

            final int a = nthIndex(state, logical);
            final int b = nthIndex(state, pick);

            final float av = (float) ((int) values[a]);
            final float bv = (float) ((int) values[b]);

            values[a] = bv;
            values[b] = av;
        }
        heapDirty = true;
    }

    private int nthIndex(final byte state, final int nth) {
        int n = 0;

        for (int i = 0; i < size; i++) {
            if (stateAt(i) != state) {
                continue;
            }

            if (n++ == nth) {
                return i;
            }
        }

        return -1;
    }

    private void removeImmediate() {
        immediatePresent = false;
        immediateState = 0;
        immediateTargetId = 0;
        immediateSkillId = 0;
        immediateAttackFlag = false;
        immediateAttackMoveType = immediateAttackEffectPointBits = immediateAttackOffset = 0;
        if (activeImmediate) {
            activeImmediate = false;
            activeState = -1;
            activeTargetId = 0;
            activeSkillId = 0;
        }
    }

    private void removeAt(final int index) {
        if (index < 0 || index >= size) {
            return;
        }

        final byte state = stateAt(index);
        if (!activeImmediate && isActiveKey(state, targetIdAt(index))
                && (state != PS_USE_SKILL
                        || activeSkillId == payload[index * PAYLOAD_WORDS])) {
            activeState = -1;
            activeTargetId = 0;
            activeSkillId = 0;
        }

        final int last = --size;
        if (slotTags == null) {
            inlineState = 0;
            inlineTargetId = 0;
            inlineValue = 0.0f;
            inlineBoosted = false;
            return;
        }
        heapDirty = true;

        if (index != last) {
            slotTags[index] = slotTags[last];
            targetIds[index] = targetIds[last];
            values[index] = values[last];
            if (payload != null) {
                System.arraycopy(payload, last * PAYLOAD_WORDS, payload, index * PAYLOAD_WORDS, PAYLOAD_WORDS);
            }
        }
        if (payload != null) {
            final int pos = last * PAYLOAD_WORDS;
            payload[pos] = payload[pos + 1] = payload[pos + 2] = 0;
        }

        slotTags[last] = 0;
        targetIds[last] = 0;
        values[last] = 0.0f;

        if (size == 1 && !releasedThisPeriod) releaseIdleStorage();
    }

    // Limit release to one per decay period. A second burst in the same
    // period keeps its allocation until the next idle check.
    private void releaseIdleStorage() {
        if (slotTags.length >= RELEASE_IDLE_CAPACITY && stateAt(0) == PS_MOVE_AROUND) {
            // Only the patrol remains. The immediate slot, active key, parameters
            // and decay clock belong to this queue and must survive the drain.
            inlineState = PS_MOVE_AROUND;
            inlineTargetId = targetIds[0];
            inlineValue = values[0];
            inlineBoosted = false;
            heapDirty = false;
            releasedThisPeriod = true;
            slotTags = null;
            targetIds = null;
            values = null;
            payload = null;
        }
    }

    private int findKey(
            final byte state,
            final int targetId) {

        if (slotTags == null) {
            return size != 0 && inlineState == state && inlineTargetId == targetId ? 0 : -1;
        }
        for (int i = 0; i < size; i++) {
            if (stateAt(i) == state
                    && targetIds[i] == targetId) {
                return i;
            }
        }

        return -1;
    }

    private boolean isBoosted(final int index) {
        return (slotTags[index] & BOOSTED) != 0;
    }

    private byte stateAt(final int index) {
        return slotTags == null ? inlineState : (byte) (slotTags[index] & STATE_MASK);
    }

    private int targetIdAt(final int index) {
        return slotTags == null ? inlineTargetId : targetIds[index];
    }

    private float valueAt(final int index) {
        return slotTags == null ? inlineValue : values[index];
    }

    private void setValueAt(final int index, final float value) {
        if (slotTags == null) {
            inlineValue = value;
        } else {
            values[index] = value;
            heapDirty = true;
        }
    }

    private boolean isActiveKey(
            final byte state,
            final int targetId) {

        return state == activeState
                && targetId == activeTargetId;
    }

    private void ensureCapacity(final int wanted) {
        if (slotTags == null) {
            final int capacity = Math.max(INITIAL_SIZE, wanted);
            slotTags = new byte[capacity];
            targetIds = new int[capacity];
            values = new float[capacity];
            if (size != 0) {
                slotTags[0] = inlineState;
                targetIds[0] = inlineTargetId;
                values[0] = inlineValue;
                if (inlineBoosted) slotTags[0] |= BOOSTED;
            }
            return;
        }
        if (wanted <= slotTags.length) {
            return;
        }

        int next = slotTags.length << 1;
        if (next < wanted) {
            next = wanted;
        }
        // Retaining >50 entries is essential: DesirePqSize is not a cap.

        final byte[] newTags = new byte[next];
        final int[] newTargets = new int[next];
        final float[] newValues = new float[next];

        System.arraycopy(slotTags, 0, newTags, 0, size);
        System.arraycopy(targetIds, 0, newTargets, 0, size);
        System.arraycopy(values, 0, newValues, 0, size);

        slotTags = newTags;
        targetIds = newTargets;
        values = newValues;
        if (payload != null) {
            payload = java.util.Arrays.copyOf(payload, next * PAYLOAD_WORDS);
        }
    }

    public static void boostExecutedAttack(
            final CMonster npc,
            final CCreature capturedTarget) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || capturedTarget == null || pq.activeImmediate
                || pq.activeState != PS_ATTACK
                || pq.activeTargetId != capturedTarget.getId()) {
            return;
        }
        final int index = pq.findKey(PS_ATTACK, capturedTarget.getId());
        if (index < 0) return;
        if (pq.slotTags == null) {
            if (!pq.inlineBoosted) {
                pq.inlineBoosted = true;
                pq.inlineValue += pq.parameters.attackBoost();
            }
            return;
        }
        if (pq.isBoosted(index)) return;
        pq.slotTags[index] |= BOOSTED;
        pq.values[index] += pq.boostFor(index);
        pq.heapDirty = true;
    }

    private float decayFor(final byte state) {
        if (state == PS_ATTACK) return parameters.attackDecay();
        if (state == PS_USE_SKILL) return parameters.skillDecay();
        return 0.0f;
    }

    private float boostFor(final int index) {
        final byte state = stateAt(index);
        if (state != PS_ATTACK && state != PS_USE_SKILL) return 0.0f;
        if (payload == null) return state == PS_ATTACK ? parameters.attackBoost() : 0.0f;
        return Float.intBitsToFloat(payload[index * PAYLOAD_WORDS + 2]);
    }

    private static boolean validActorTarget(
            final CMonster npc,
            final CCreature target) {

        if (npc == null
                || target == null
                || target.getId() == npc.getId()
                || target.isDead()
                || target.getCurrentHp() <= 0
                || target.getMapId() != npc.getMapId()
                || (target.isInvisble() && !npc.getNpcTemplate().is_agrocoi())) {

            return false;
        }

//        if (target instanceof User) {
//            final User pc =
//                    (User) target;
//
//            if (pc.isGm()
//                    || pc.isGmInvis()
//                    || pc.isGhost()) {
//
//                return false;
//            }
//        }

        return true;
    }
}
