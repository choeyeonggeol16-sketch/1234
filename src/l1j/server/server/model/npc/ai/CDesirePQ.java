package l1j.server.server.model.npc.ai;

import l1j.server.server.shared.GameRandom;


import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.npc.CIceMan;
import l1j.server.server.model.npc.ai.action.CCreatureController;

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

    private static final float MAX_DESIRE_VALUE = 3.3e30f;
    private static final float IMMEDIATE_VALUE = -1.0f;
    private static final int IMMEDIATE_INDEX = -2;
    private static final int INITIAL_SIZE = 4;

    private static final float MOVE_AROUND_VALUE = 5.0f;
    private static final float ATTACK_DECAY = 6.6f;
    private static final float ATTACK_BOOST = 300.0f;
    private static final int DEFAULT_ATTACK_BOOST_BITS = Float.floatToRawIntBits(ATTACK_BOOST);
    private static final float USE_SKILL_DECAY = 66000.0f;

    private static final long DECAY_INTERVAL_MS = 5_000L;

    /** warrior ATTACKED: damage/max_hp/0.05*100 = damage/max_hp*2000 */
    private static final float ATTACKED_SCALE = 2000.0f;

    /** warrior CLAN_ATTACKED: damage/max_hp/0.05*30 = damage/max_hp*600 */
    private static final float CLAN_ATTACKED_SCALE = 600.0f;

    /** warrior_aggressive SEE_CREATURE */
    private static final float SIGHT_ATTACK_VALUE = 200.0f;

    // A single ordinary desire needs no backing arrays. Promotion keeps the
    // existing heap layout and is retained until the queue is cleared.
    private byte inlineState = PS_MOVE_AROUND;
    private int inlineTargetId;
    private float inlineValue = MOVE_AROUND_VALUE;
    private boolean inlineBoosted;
    private byte[] states;
    private int[] targetIds;
    private float[] values;
    private boolean[] boosted;

    // Flat optional payload: ordinary warrior ATTACK desires retain the
    // default 300 boost without allocating this array. Four ints per slot.
    private int[] attackPayload;
    private int immediateAttackMoveType;
    private int immediateAttackFlag;
    private int immediateAttackEffectPointBits;
    private int immediateAttackOffset;

    // Skill payload is allocated only when an NPC actually receives a
    // PS_USE_SKILL desire. Indexes follow the ordinary desire max heap.
    private int[] skillIds;
    private int[] skillMoveTypes;
    private int[] skillFlags;
    private int[] skillExtras;
    private float[] skillBoosts;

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
    private int immediateSkillMoveType;
    private int immediateSkillFlags;
    private int immediateSkillExtra;
    private float immediateSkillBoost;
    private boolean activeImmediate;

    /** Current desire identity includes skill id for PS_USE_SKILL. */
    private byte activeState = -1;
    private int activeTargetId;
    private int activeSkillId;

    // L1 admits one nearest ground-item desire at a time. Identity is kept
    // separately from its primitive heap key so reused IDs never alias.
    private L1ItemInstance getItemDesire;
    private L1ItemInstance getItemAction;

    // Temporary target override uses the already allocated desire queue.
    // Neither actor is inserted into the ordinary hate or attack ledgers here.
    private volatile L1PcInstance cloakFocus;
    private L1Character cloakOriginal;

    private long lastDecayAt;

    private CDesirePQ(final long nowMs) {
        lastDecayAt = nowMs;
    }

    /** A patrol can specialize an idle walk only after the normal PQ has picked
     * it. Never insert a second movement key that could outlive the route. */
    public static boolean canMoveSuperPoint(L1NpcInstance npc) {
        return npc != null && npc.getTarget() == null && npc.getMaster() == null
                && npc.isMovable() && !npc.isRest() && !npc.HasSpecialAction()
                && npc.getMobGroupInfo() == null && !npc.isDestroyed() && !npc.isDead()
                && npc.getCurrentHp() > 0 && npc.getHiddenStatus() == L1NpcInstance.HIDDEN_STATUS_NONE
                && (npc instanceof L1MonsterInstance monster && !hasBlockedAttack(monster)
                    || npc instanceof l1j.server.server.model.Instance.L1GuardInstance
                    || npc instanceof l1j.server.server.model.Instance.L1CastleGuardInstance);
    }

    public static boolean isActive(final L1MonsterInstance npc) {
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
            final L1MonsterInstance npc,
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
            final L1MonsterInstance npc,
            final long nowMs) {

        CDesirePQ pq = npc._desirePQ;
        if (pq == null) {
            pq = new CDesirePQ(nowMs);
            npc._desirePQ = pq;
        }
        return pq;
    }

    // ------------------------------------------------------------------
    // Retail script event adapters
    // ------------------------------------------------------------------

    public static void addSightAttack(
            final L1MonsterInstance npc,
            final L1Character target,
            final long nowMs) {

        if (!validActorTarget(npc, target)) {
            return;
        }

        addAttackDesireEx(npc, target, SIGHT_ATTACK_VALUE, nowMs);
    }

    public static void addAttacked(
            final L1MonsterInstance npc,
            final L1Character attacker,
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

        final float value =
                ((float) damage / (float) maxHp)
                        * ATTACKED_SCALE;

        addAttackDesireEx(npc, attacker, value, nowMs);
    }

    public static boolean addClanAttacked(
            final L1MonsterInstance npc,
            final L1Character attacker,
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

        final float value =
                ((float) damage / (float) maxHp)
                        * CLAN_ATTACKED_SCALE;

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
            final L1MonsterInstance npc,
            final L1Character target,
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
            final L1MonsterInstance npc,
            final L1Character target) {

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
            final L1MonsterInstance npc) {

        return npc != null
                ? npc._desireBlockedAttackMode
                : BLOCKED_ATTACK_NONE;
    }

    public static boolean hasBlockedAttack(
            final L1MonsterInstance npc) {

        return npc != null
                && npc._desireBlockedAttackTargetId != 0;
    }

    public static L1Character blockedAttackTarget(
            final L1MonsterInstance npc) {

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
            final L1MonsterInstance npc) {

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
            final L1MonsterInstance npc) {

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
            final L1MonsterInstance npc,
            final L1Character target) {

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
            final L1MonsterInstance npc,
            final L1Character target) {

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
            final L1MonsterInstance npc,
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
            final L1MonsterInstance npc,
            final L1Character target,
            final float desireValue,
            final long nowMs) {
        return addAttackDesire(npc, target, 0, false,
                desireValue, ATTACK_BOOST, 0, nowMs);
    }

    public static boolean addAttackDesire(
            final L1MonsterInstance npc,
            final L1Character target,
            final int moveType,
            final boolean flag,
            final float desireValue,
            final float boost,
            final int levelDifference,
            final long nowMs) {

        if (npc == null || npc.isDead() || npc.getCurrentHp() <= 0
                || !validActorTarget(npc, target)
                || !Float.isFinite(desireValue)
                || !Float.isFinite(boost)) {
            return false;
        }

        final CDesirePQ pq = ensure(npc, nowMs);
        final int id = target.getId();
        pq.decay(nowMs);
        final int previous = pq.findKey(PS_ATTACK, id);
        pq.addValue(PS_ATTACK, id, desireValue, nowMs);
        if (desireValue == IMMEDIATE_VALUE) {
            pq.immediateAttackMoveType = moveType;
            pq.immediateAttackFlag = flag ? 1 : 0;
            pq.immediateAttackEffectPointBits = Float.floatToRawIntBits(boost);
            pq.immediateAttackOffset = levelDifference;
            return true;
        }
        final int index = pq.findKey(PS_ATTACK, id);
        if (index >= 0) {
            if (previous < 0) {
                pq.putAttackPayload(index, moveType, flag, boost, levelDifference);
            } else if (pq.attackPayload != null) {
                pq.attackPayload[(index << 2) + 1] = flag ? 1 : 0;
            } else if (flag) {
                // Duplicate CDesire updates +0x80 even if the initial
                // MakeAttack had no nonzero payload to allocate.
                pq.putAttackPayload(index, 0, true, ATTACK_BOOST, 0);
            }
        }
        return true;
    }

    public static boolean addAttackDesireEx(
            final L1MonsterInstance npc,
            final L1Character target,
            final float desireValue,
            final long nowMs) {
        if (npc == null || npc.isDead() || npc.getCurrentHp() <= 0
                || !validActorTarget(npc, target)
                || !Float.isFinite(desireValue)) {
            return false;
        }
        // Native AddAttackDesireEx adds a secondary master desire *before*
        // adding the original target desire (0x00485D9D / 0x00485DCC).
        if (target instanceof L1NpcInstance) {
            final L1Character master;
            if (target instanceof L1CompanionInstance) {
                master = ((L1CompanionInstance) target).get_master();
            } else {
                master = ((L1NpcInstance) target).getMaster();
            }
            if (master != null && validActorTarget(npc, master)) {
                CDesireFactory.MakeAttack(npc, master,
                        desireValue >= 0.0f ? 5.0f : -5.0f, nowMs);
            }
        }
        return CDesireFactory.MakeAttack(npc, target, desireValue, nowMs);
    }

    private void putAttackPayload(
            final int index, final int moveType, final boolean force,
            final float boost, final int levelDifference) {
        if (attackPayload == null) {
            if (moveType == 0 && !force && boost == ATTACK_BOOST
                    && levelDifference == 0) {
                return;
            }
            if (states == null) ensureCapacity(INITIAL_SIZE);
            attackPayload = new int[states.length << 2];
            // Existing ordinary ATTACK keys were represented without a
            // payload. Materialize their implicit default boost on demand.
            for (int i = 0; i < size; i++) {
                if (states[i] == PS_ATTACK) {
                    attackPayload[(i << 2) + 2] = DEFAULT_ATTACK_BOOST_BITS;
                }
            }
        }
        final int pos = index << 2;
        attackPayload[pos] = moveType;
        attackPayload[pos + 1] = force ? 1 : 0;
        attackPayload[pos + 2] = Float.floatToRawIntBits(boost);
        attackPayload[pos + 3] = levelDifference;
    }

    /** Read fields from the active CDesireFactory::MakeAttack payload. */
    public static int activeAttackMoveType(final L1MonsterInstance npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return 0;
        if (pq.activeImmediate) return pq.immediateAttackMoveType;
        final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
        return i >= 0 && pq.attackPayload != null
                ? pq.attackPayload[i << 2] : 0;
    }

    public static boolean activeAttackFlag(final L1MonsterInstance npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return false;
        if (pq.activeImmediate) return pq.immediateAttackFlag != 0;
        final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
        return i >= 0 && pq.attackPayload != null
                && pq.attackPayload[(i << 2) + 1] != 0;
    }

    public static float activeAttackAuxFloat(final L1MonsterInstance npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return 0;
        final int v;
        if (pq.activeImmediate) v = pq.immediateAttackEffectPointBits;
        else {
            final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
            v = i >= 0
                    ? (pq.attackPayload != null
                            ? pq.attackPayload[(i << 2) + 2]
                            : DEFAULT_ATTACK_BOOST_BITS)
                    : 0;
        }
        return Float.intBitsToFloat(v);
    }

    public static int activeAttackAuxInt(final L1MonsterInstance npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || pq.activeState != PS_ATTACK) return 0;
        if (pq.activeImmediate) return pq.immediateAttackOffset;
        final int i = pq.findKey(PS_ATTACK, pq.activeTargetId);
        return i >= 0 && pq.attackPayload != null
                ? pq.attackPayload[(i << 2) + 3] : 0;
    }

    public static boolean addUseSkillDesire(
            final L1MonsterInstance npc,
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
        ensure(npc, nowMs).addSkillValue(
                targetId, skillId, moveType, flags, value,
                boost, extra, nowMs);
        return true;
    }

    /** Snapshot of the currently selected skill desire; never scans the heap. */
    public static int activeSkillId(final L1MonsterInstance npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        return pq != null && pq.activeState == PS_USE_SKILL
                ? pq.activeSkillId : 0;
    }

    public static int activeSkillTargetId(final L1MonsterInstance npc) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        return pq != null && pq.activeState == PS_USE_SKILL
                ? pq.activeTargetId : 0;
    }

    public static L1Character activeSkillTarget(final L1MonsterInstance npc) {
        final int targetId = activeSkillTargetId(npc);
        if (targetId == 0) {
            return npc; // self-cast desire
        }
        final L1Character target = resolveTarget(npc, targetId);
        return validActorTarget(npc, target) ? target : null;
    }

    /** Consumes only the executed skill key, leaving ATTACK and other skills. */
    public static boolean removeUseSkillDesire(
            final L1MonsterInstance npc,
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
            final L1MonsterInstance npc,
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

        if ((pq.skillFlags[index] & DF_ONE_TIME_METHOD) != 0) {
            pq.removeAt(index);
            if (pq.size == 0) pq.addMoveAround();
            return true;
        }

        if (pq.boosted != null && pq.boosted[index]) {
            pq.values[index] -= pq.boostFor(index);
            pq.boosted[index] = false;
            pq.heapDirty = true;
        }
        return true;
    }

    public static boolean addGetItem(final L1MonsterInstance npc,
            final L1ItemInstance item, final float value, final long nowMs) {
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

    public static L1ItemInstance getItemDesire(final L1MonsterInstance npc) {
        return npc._desirePQ == null ? null : npc._desirePQ.getItemDesire;
    }

    public static void SetAsGetItem(final L1MonsterInstance npc,
            final L1ItemInstance item) {
        if (npc._desirePQ != null) npc._desirePQ.getItemAction = item;
    }

    public static L1ItemInstance getItemAction(final L1MonsterInstance npc) {
        return npc._desirePQ == null ? null : npc._desirePQ.getItemAction;
    }

    public static void RemoveGetItem(final L1MonsterInstance npc,
            final L1ItemInstance item) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq != null && item != null && pq.getItemDesire == item) {
            pq.getItemDesire = null;
            pq.removeKey(PS_GET_ITEM, item.getId());
        }
    }

    public static boolean beginCloakFocus(L1MonsterInstance npc, L1PcInstance wearer, long nowMs) {
        final CDesirePQ pq = npc._desirePQ;
        final L1Character original = npc.getTarget();
        if (pq == null || pq.cloakOriginal != null || original == wearer
                || npc.isCastingSkill()
                || (npc instanceof CIceMan iceMan && iceMan.isCastAnimationActive())
                || !canResumeCloakOriginal(npc, original)
                || !NpcEventFactory.isCloakFocusCandidate(npc, wearer)) return false;
        if (!CCreatureController.isCombatAction(CCreatureController.currentAction(npc))
                && pq.activateTop(npc, nowMs) != PS_ATTACK) return false;
        pq.cloakOriginal = original;
        pq.cloakFocus = wearer;
        npc._target = wearer;
        return true;
    }

    public static boolean hasCloakFocus(L1MonsterInstance npc, L1PcInstance wearer) {
        final CDesirePQ pq = npc._desirePQ;
        return pq != null && pq.cloakFocus == wearer;
    }

    public static boolean isCloakFocus(L1MonsterInstance npc, L1Character target) {
        return target instanceof L1PcInstance wearer && hasCloakFocus(npc, wearer)
                && npc.getTarget() == wearer && NpcEventFactory.isCloakFocusCandidate(npc, wearer);
    }

    /** The next attack consumes the resume after the original target is chosen. */
    public static boolean refreshCloakFocus(L1MonsterInstance npc) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq == null || pq.cloakFocus == null) return false;
        if (npc.getTarget() == pq.cloakFocus && canResumeCloakOriginal(npc, pq.cloakOriginal)
                && NpcEventFactory.isCloakFocusCandidate(npc, pq.cloakFocus)) return false;
        return releaseCloakFocus(npc);
    }

    public static boolean releaseCloakFocus(L1MonsterInstance npc) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq == null || pq.cloakFocus == null) return false;
        final L1PcInstance former = pq.cloakFocus;
        pq.cloakFocus = null;
        if (npc.getTarget() != former) {
            pq.cloakOriginal = null;
            return false;
        }
        if (!canResumeCloakOriginal(npc, pq.cloakOriginal)) pq.cloakOriginal = null;
        npc._target = pq.cloakOriginal;
        return true;
    }

    public static void completeCloakResume(L1MonsterInstance npc, L1Character target) {
        final CDesirePQ pq = npc._desirePQ;
        if (pq != null && pq.cloakFocus == null && pq.cloakOriginal == target) pq.cloakOriginal = null;
    }

    private static boolean canResumeCloakOriginal(L1MonsterInstance npc, L1Character original) {
        if (!validActorTarget(npc, original) || original.getMap() != npc.getMap()
                || CWorld.getInstance().findObject(original.getId()) != original) return false;
        if (original instanceof L1NpcInstance actor && actor.isDestroyed()) return false;
        return !(original instanceof L1PcInstance pc)
                || (!pc.get_teleport() && !pc.isGhost() && !pc.isPrivateShop() && !pc.isLogoutStarted());
    }

    private L1Character cloakAttackTarget(L1MonsterInstance npc) {
        if (cloakOriginal == null) return null;
        if (cloakFocus != null) return isCloakFocus(npc, cloakFocus) ? cloakFocus : null;
        if (canResumeCloakOriginal(npc, cloakOriginal)) return cloakOriginal;
        cloakOriginal = null;
        return null;
    }

    public static byte topState(
            final L1MonsterInstance npc,
            final long nowMs) {

        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null) {
            return -1;
        }

        if (pq.cloakAttackTarget(npc) != null) return PS_ATTACK;
        return pq.activateTop(npc, nowMs);
    }

    public static boolean isMoveAroundTop(
            final L1MonsterInstance npc,
            final long nowMs) {

        return topState(npc, nowMs) == PS_MOVE_AROUND;
    }

    public static L1Character topAttackTarget(
            final L1MonsterInstance npc,
            final long nowMs) {

        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null) {
            return null;
        }

        final L1Character cloakTarget = pq.cloakAttackTarget(npc);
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
            final L1Character target =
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
     * BLOCKED retarget must not keep stacking +200 every retry tick.
     */
    public static boolean ensureAttackCandidate(
            final L1MonsterInstance npc,
            final L1Character target,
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
             * Floor only; never stack +200 every retry tick.
             */
            if (pq.valueAt(index) < SIGHT_ATTACK_VALUE) {
                pq.setValueAt(index, SIGHT_ATTACK_VALUE);
            }

            return true;
        }

        pq.addValue(
                PS_ATTACK,
                target.getId(),
                SIGHT_ATTACK_VALUE,
                nowMs);

        return true;
    }

    public static boolean prioritizeMoveAroundAttacker(
            final L1MonsterInstance npc,
            final L1Character attacker,
            final long nowMs) {

        if (!ensureAttackCandidate(npc, attacker, nowMs)) {
            return false;
        }

        final CDesirePQ pq = npc._desirePQ;
        final int index = pq.findKey(PS_ATTACK, attacker.getId());
        if (index < 0) {
            return false;
        }
        if (pq.states == null) return true;

        float priority = pq.values[index];
        for (int i = 0; i < pq.size; i++) {
            if (i == index || pq.states[i] != PS_ATTACK) {
                continue;
            }
            final L1Character other = resolveTarget(npc, pq.targetIds[i]);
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
            final L1MonsterInstance npc,
            final L1Character target,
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
        if (pq.states == null) return true;

        float top =
                -Float.MAX_VALUE;

        for (int i = 0; i < pq.size; i++) {
            if (i == index
                    || pq.states[i] != PS_ATTACK) {
                continue;
            }

            final L1Character other =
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

    public static L1Character GetTopDesire(
            final L1MonsterInstance npc,
            final int excludedTargetId) {

        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null) {
            return null;
        }

        if (pq.immediatePresent
                && pq.immediateState == PS_ATTACK
                && pq.immediateTargetId != excludedTargetId) {
            final L1Character immediate =
                    resolveTarget(npc, pq.immediateTargetId);
            if (isAttackRunnable(npc, immediate)) {
                return immediate;
            }
        }

        if (pq.states == null) {
            if (pq.size == 0 || pq.inlineState != PS_ATTACK || pq.inlineTargetId == excludedTargetId) return null;
            final L1Character target = resolveTarget(npc, pq.inlineTargetId);
            return isAttackRunnable(npc, target) ? target : null;
        }

        L1Character best = null;
        float bestValue = -Float.MAX_VALUE;
        for (int i = 0; i < pq.size; i++) {
            if (pq.states[i] != PS_ATTACK
                    || pq.targetIds[i] == excludedTargetId
                    || pq.values[i] < bestValue) {
                continue;
            }

            final L1Character candidate =
                    resolveTarget(npc, pq.targetIds[i]);
            if (isAttackRunnable(npc, candidate)) {
                best = candidate;
                bestValue = pq.values[i];
            }
        }
        return best;
    }

    public static boolean hasOtherAttack(
            final L1MonsterInstance npc,
            final int excludedTargetId) {
        return GetTopDesire(npc, excludedTargetId) != null;
    }

    private static void retireAttackHandoff(
            final L1MonsterInstance npc,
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
            final L1MonsterInstance npc,
            final L1Character target) {
        return target != null && removeAttack(npc, target.getId());
    }

    public static boolean removeAttack(
            final L1MonsterInstance npc,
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
            final L1MonsterInstance npc) {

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
            final L1MonsterInstance npc) {

        if (npc == null || npc._desirePQ == null) {
            return;
        }

        npc._desirePQ.randomize(PS_ATTACK);
    }

    public static void clear(final L1MonsterInstance npc) {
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

    public static void leaveMoveAround(final L1MonsterInstance npc) {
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
            immediateAttackMoveType = immediateAttackFlag =
                    immediateAttackEffectPointBits = immediateAttackOffset = 0;
            immediateState = state;
            immediateTargetId = targetId;
            immediatePresent = true;
            if (activeImmediate) {
                activeState = -1;
                activeTargetId = 0;
            }
            activeImmediate = false;
            return;
        }

        final int existing = findKey(state, targetId);

        if (existing >= 0) {
            // CDesirePQ::AddValue (0x0041EF5E..0x0041EF99):
            // accumulate the exact key and saturate to the native float limit.
            final float accumulated = valueAt(existing) + value;
            setValueAt(existing, accumulated > MAX_DESIRE_VALUE ? MAX_DESIRE_VALUE : accumulated);
            return;
        }

        // DesirePqSize (50). It inserts the new key and may issue a warning
        // when the configured threshold is exceeded. Keep every distinct key.
        addKey(state, targetId, value);
    }

    private void addKey(final byte state, final int targetId, final float value) {
        if (states == null && size == 0) {
            inlineState = state;
            inlineTargetId = targetId;
            inlineValue = value;
            size = 1;
            return;
        }
        ensureCapacity(size + 1);

        states[size] = state;
        targetIds[size] = targetId;
        values[size] = value;
        if (boosted != null) boosted[size] = false;
        if (attackPayload != null) {
            final int pos = size << 2;
            attackPayload[pos] = attackPayload[pos + 1] = 0;
            attackPayload[pos + 2] = state == PS_ATTACK
                    ? DEFAULT_ATTACK_BOOST_BITS : 0;
            attackPayload[pos + 3] = 0;
        }
        size++;
        heapDirty = true;
    }

    private void addSkillValue(
            final int targetId,
            final int skillId,
            final int moveType,
            final int flags,
            final float value,
            final float boost,
            final int extra,
            final long nowMs) {

        decay(nowMs);
        if (value == IMMEDIATE_VALUE) {
            immediateAttackMoveType = immediateAttackFlag =
                    immediateAttackEffectPointBits = immediateAttackOffset = 0;
            immediatePresent = true;
            immediateState = PS_USE_SKILL;
            immediateTargetId = targetId;
            immediateSkillId = skillId;
            immediateSkillMoveType = moveType;
            immediateSkillFlags = flags;
            immediateSkillBoost = boost;
            immediateSkillExtra = extra;
            // Keep an active *ordinary* desire's identity until the next
            // selection. activateTop() must BoostDown that exact ATTACK or
            // USE_SKILL key before switching to the immediate skill.
            // Dropping activeState here leaked the previous +300/+100000 boost.
            if (activeImmediate) {
                activeState = -1;
                activeTargetId = 0;
                activeSkillId = 0;
            }
            activeImmediate = false;
            return;
        }
        int index = findSkillKey(targetId, skillId);
        if (index >= 0) {
            final float sum = values[index] + value;
            values[index] = sum > MAX_DESIRE_VALUE ? MAX_DESIRE_VALUE : sum;
        } else {
            ensureCapacity(size + 1);
            ensureSkillPayload();
            index = size++;
            states[index] = PS_USE_SKILL;
            targetIds[index] = targetId;
            values[index] = value;
            if (boosted != null) boosted[index] = false;
            skillIds[index] = skillId;
            skillMoveTypes[index] = moveType;
            skillFlags[index] = flags;
            skillBoosts[index] = boost;
            skillExtras[index] = extra;
            if (attackPayload != null) {
                final int pos = index << 2;
                attackPayload[pos] = attackPayload[pos + 1] =
                        attackPayload[pos + 2] = attackPayload[pos + 3] = 0;
            }
        }
        heapDirty = true;
    }

    private int findSkillKey(final int targetId, final int skillId) {
        if (skillIds == null) {
            return -1;
        }
        for (int i = 0; i < size; i++) {
            if (states[i] == PS_USE_SKILL
                    && targetIds[i] == targetId
                    && skillIds[i] == skillId) {
                return i;
            }
        }
        return -1;
    }

    private void ensureSkillPayload() {
        if (skillIds != null) {
            return;
        }
        final int n = states.length;
        skillIds = new int[n];
        skillMoveTypes = new int[n];
        skillFlags = new int[n];
        skillExtras = new int[n];
        skillBoosts = new float[n];
    }

    private byte activateTop(
            final L1MonsterInstance npc,
            final long nowMs) {

        decay(nowMs);
        pruneHardInvalidAttackTargets(npc);
        if (getItemDesire != null && (npc._targetItem != getItemDesire
                || getItemDesire.getMapId() != npc.getMapId())) {
            final L1ItemInstance retired = getItemDesire;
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
                : skillIds != null ? skillIds[top] : 0;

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
                ? skillIds[top] : 0;
        return activeState;
    }

    private int findTopRunnableIndex(
            final L1MonsterInstance npc) {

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
        if (states == null) return isRunnable(npc, inlineState, inlineTargetId) ? 0 : -1;
        makeHeapIfDirty();

        if (isRunnable(npc, states[0], targetIds[0])) return 0;

        // L1-specific body-block adapter: a temporarily unrunnable ATTACK
        // remains in the reference design heap. Search the rest only in this case;
        // do not remove, change, or demote its stored desire value.
        int top = -1;
        float topValue = -Float.MAX_VALUE;
        for (int i = 1; i < size; i++) {
            if (!isRunnable(npc, states[i], targetIds[i])) continue;
            if (top < 0 || values[i] > topValue) {
                top = i;
                topValue = values[i];
            }
        }
        return top;
    }

    private boolean isRunnable(final L1MonsterInstance npc, final byte state, final int targetId) {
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
            final byte state = states[parent];
            states[parent] = states[child];
            states[child] = state;
            final int target = targetIds[parent];
            targetIds[parent] = targetIds[child];
            targetIds[child] = target;
            final float value = values[parent];
            values[parent] = values[child];
            values[child] = value;
            if (boosted != null) {
                final boolean oldBoosted = boosted[parent];
                boosted[parent] = boosted[child];
                boosted[child] = oldBoosted;
            }
            if (skillIds != null) {
                swapSkillPayload(parent, child);
            }
            if (attackPayload != null) {
                final int a = parent << 2, b = child << 2;
                for (int j = 0; j < 4; j++) {
                    final int p = attackPayload[a + j];
                    attackPayload[a + j] = attackPayload[b + j];
                    attackPayload[b + j] = p;
                }
            }
            parent = child;
        }
    }

    private void swapSkillPayload(final int a, final int b) {
        int v = skillIds[a]; skillIds[a] = skillIds[b]; skillIds[b] = v;
        v = skillMoveTypes[a]; skillMoveTypes[a] = skillMoveTypes[b]; skillMoveTypes[b] = v;
        v = skillFlags[a]; skillFlags[a] = skillFlags[b]; skillFlags[b] = v;
        v = skillExtras[a]; skillExtras[a] = skillExtras[b]; skillExtras[b] = v;
        final float f = skillBoosts[a];
        skillBoosts[a] = skillBoosts[b];
        skillBoosts[b] = f;
    }

    private void pruneHardInvalidAttackTargets(
            final L1MonsterInstance npc) {

        if (immediatePresent && immediateState == PS_ATTACK) {
            final L1Character target = resolveTarget(npc, immediateTargetId);
            if (!validActorTarget(npc, target)) {
                final int invalidId = immediateTargetId;
                removeImmediate();
                retireAttackHandoff(npc, invalidId);
            }
        }

        // Invalid ATTACK desires may be pruned before a targetRemove event.
        // Retire the exact target's reservation and blocked gate as well.
        if (states == null) {
            if (size != 0 && inlineState == PS_ATTACK
                    && !validActorTarget(npc, resolveTarget(npc, inlineTargetId))) {
                final int invalidId = inlineTargetId;
                removeAt(0);
                retireAttackHandoff(npc, invalidId);
            }
        } else {
            for (int i = size - 1; i >= 0; i--) {
                if (states[i] != PS_ATTACK) continue;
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
        if (states != null && npc != null) {
            for (int i = size - 1; i >= 0; i--) {
                if (states[i] == PS_USE_SKILL && targetIds[i] != 0
                        && !validActorTarget(npc, resolveTarget(npc, targetIds[i]))) {
                    removeAt(i);
                }
            }
        }
        if (size == 0) {
            addMoveAround();
        }
    }

    private static L1Character resolveTarget(
            final L1MonsterInstance npc,
            final int targetId) {

        if (npc == null || targetId == 0) {
            return null;
        }

        final L1Character current =
                npc.getTarget();

        if (current != null
                && current.getId() == targetId) {
            return current;
        }

        final CWorldObject obj =
                CWorld.getInstance()
                        .findObject(targetId);

        return obj instanceof L1Character
                ? (L1Character) obj
                : null;
    }

    private static boolean isAttackRunnable(
            final L1MonsterInstance npc,
            final L1Character target) {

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

        if (states == null) {
            if (size != 0) {
                final float decay = decayFor(inlineState);
                if (decay != 0.0f) {
                    inlineValue -= decay;
                    if (inlineValue <= 0.0f) removeAt(0);
                }
            }
        } else {
            for (int i = size - 1; i >= 0; i--) {
                final float decay = decayFor(states[i]);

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
        if (states == null) {
            if (size != 0 && inlineState == state) removeAt(0);
        } else {
            for (int i = size - 1; i >= 0; i--) {
                if (states[i] == state) removeAt(i);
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
            if (states[i] == state) {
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
            if (states[i] != state) {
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
        immediateSkillMoveType = 0;
        immediateSkillFlags = 0;
        immediateSkillExtra = 0;
        immediateSkillBoost = 0;
        immediateAttackMoveType = immediateAttackFlag =
                immediateAttackEffectPointBits = immediateAttackOffset = 0;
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
                        || activeSkillId == skillIds[index])) {
            activeState = -1;
            activeTargetId = 0;
            activeSkillId = 0;
        }

        final int last = --size;
        if (states == null) {
            inlineState = 0;
            inlineTargetId = 0;
            inlineValue = 0.0f;
            inlineBoosted = false;
            return;
        }
        heapDirty = true;

        if (index != last) {
            states[index] = states[last];
            targetIds[index] = targetIds[last];
            values[index] = values[last];
            if (boosted != null) boosted[index] = boosted[last];
            if (skillIds != null) {
                skillIds[index] = skillIds[last];
                skillMoveTypes[index] = skillMoveTypes[last];
                skillFlags[index] = skillFlags[last];
                skillExtras[index] = skillExtras[last];
                skillBoosts[index] = skillBoosts[last];
            }
            if (attackPayload != null) {
                final int a = index << 2, b = last << 2;
                for (int j = 0; j < 4; j++) {
                    attackPayload[a + j] = attackPayload[b + j];
                }
            }
        }
        if (attackPayload != null) {
            final int pos = last << 2;
            attackPayload[pos] = attackPayload[pos + 1] =
                    attackPayload[pos + 2] = attackPayload[pos + 3] = 0;
        }
        if (skillIds != null) {
            skillIds[last] = 0;
            skillMoveTypes[last] = 0;
            skillFlags[last] = 0;
            skillExtras[last] = 0;
            skillBoosts[last] = 0.0f;
        }

        states[last] = 0;
        targetIds[last] = 0;
        values[last] = 0.0f;
        if (boosted != null) boosted[last] = false;
    }

    private int findKey(
            final byte state,
            final int targetId) {

        if (states == null) {
            return size != 0 && inlineState == state && inlineTargetId == targetId ? 0 : -1;
        }
        for (int i = 0; i < size; i++) {
            if (states[i] == state
                    && targetIds[i] == targetId) {
                return i;
            }
        }

        return -1;
    }

    private byte stateAt(final int index) {
        return states == null ? inlineState : states[index];
    }

    private int targetIdAt(final int index) {
        return states == null ? inlineTargetId : targetIds[index];
    }

    private float valueAt(final int index) {
        return states == null ? inlineValue : values[index];
    }

    private void setValueAt(final int index, final float value) {
        if (states == null) {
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
        if (states == null) {
            final int capacity = Math.max(INITIAL_SIZE, wanted);
            states = new byte[capacity];
            targetIds = new int[capacity];
            values = new float[capacity];
            if (size != 0) {
                states[0] = inlineState;
                targetIds[0] = inlineTargetId;
                values[0] = inlineValue;
                if (inlineBoosted) {
                    boosted = new boolean[capacity];
                    boosted[0] = true;
                }
            }
            return;
        }
        if (wanted <= states.length) {
            return;
        }

        int next = states.length << 1;
        if (next < wanted) {
            next = wanted;
        }
        // Retaining >50 entries is essential: DesirePqSize is not a cap.

        final byte[] newStates = new byte[next];
        final int[] newTargets = new int[next];
        final float[] newValues = new float[next];

        System.arraycopy(states, 0, newStates, 0, size);
        System.arraycopy(targetIds, 0, newTargets, 0, size);
        System.arraycopy(values, 0, newValues, 0, size);

        states = newStates;
        targetIds = newTargets;
        values = newValues;
        if (boosted != null) boosted = java.util.Arrays.copyOf(boosted, next);
        if (skillIds != null) {
            skillIds = java.util.Arrays.copyOf(skillIds, next);
            skillMoveTypes = java.util.Arrays.copyOf(skillMoveTypes, next);
            skillFlags = java.util.Arrays.copyOf(skillFlags, next);
            skillExtras = java.util.Arrays.copyOf(skillExtras, next);
            skillBoosts = java.util.Arrays.copyOf(skillBoosts, next);
        }
        if (attackPayload != null) {
            attackPayload = java.util.Arrays.copyOf(attackPayload, next << 2);
        }
    }

    public static void boostExecutedAttack(
            final L1MonsterInstance npc,
            final L1Character capturedTarget) {
        final CDesirePQ pq = npc != null ? npc._desirePQ : null;
        if (pq == null || capturedTarget == null || pq.activeImmediate
                || pq.activeState != PS_ATTACK
                || pq.activeTargetId != capturedTarget.getId()) {
            return;
        }
        final int index = pq.findKey(PS_ATTACK, capturedTarget.getId());
        if (index < 0) return;
        if (pq.states == null) {
            if (!pq.inlineBoosted) {
                pq.inlineBoosted = true;
                pq.inlineValue += ATTACK_BOOST;
            }
            return;
        }
        if (pq.boosted != null && pq.boosted[index]) return;
        if (pq.boosted == null) pq.boosted = new boolean[pq.states.length];
        pq.boosted[index] = true;
        pq.values[index] += pq.boostFor(index);
        pq.heapDirty = true;
    }

    private static float decayFor(final byte state) {
        if (state == PS_ATTACK) return ATTACK_DECAY;
        if (state == PS_USE_SKILL) return USE_SKILL_DECAY;
        return 0.0f;
    }

    private float boostFor(final int index) {
        if (states[index] == PS_ATTACK) {
            return attackPayload == null ? ATTACK_BOOST
                    : Float.intBitsToFloat(attackPayload[(index << 2) + 2]);
        }
        // Native CDesirePQ::_BoostUp/_BoostDown use each CDesire::boost,
        // not the warrior script's global UseSkill_BoostValue default.
        if (states[index] == PS_USE_SKILL) {
            return skillBoosts != null ? skillBoosts[index] : 0.0f;
        }
        return 0.0f;
    }

    private static boolean validActorTarget(
            final L1MonsterInstance npc,
            final L1Character target) {

        if (npc == null
                || target == null
                || target.getId() == npc.getId()
                || target.isDead()
                || target.getCurrentHp() <= 0
                || target.getMapId() != npc.getMapId()
                || (target.isInvisble() && !npc.getNpcTemplate().is_agrocoi())) {

            return false;
        }

//        if (target instanceof L1PcInstance) {
//            final L1PcInstance pc =
//                    (L1PcInstance) target;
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
