package l1j.server.server.model.character.action;

import java.lang.invoke.MethodHandles;
import java.lang.invoke.VarHandle;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.locks.LockSupport;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.character.combat.attack.CWeaponProcHit;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CNpcDeathExplosion;
import l1j.server.server.model.character.skill.CItemTriggerRecovery;
import l1j.server.server.model.character.skill.CSkillEffect_i_heal;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ChangeHeading;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.npc.CDoppelganger;
import l1j.server.Config;
import l1j.server.server.model.network.thread.CIOThreadCallback;

/**
 * - PC당 controller 1개.
 * - current / pending action 1개씩.
 * - action timer는 CIOThread owner의 단일 timing wheel에 등록.
 * - TimerExpired -> AsyncTimerExpired -> current.OnTick() 흐름.
 * - packet/action마다 객체를 만들지 않고 controller와 action 객체를 재사용.
 */
public final class CCreatureController {

    public static final byte ACTION_NONE                = 0;
    public static final byte ACTION_MOVE                = 1;
    public static final byte ACTION_ATTACK              = 2;
    public static final byte ACTION_ATTACK_WAIT         = 3;
    public static final byte ACTION_MOVE_TO_TARGET      = 4;
    public static final byte ACTION_MOVE_TO_TARGET_WAIT = 5;
    public static final byte ACTION_SKILL               = 6;
    public static final byte ACTION_GET_ITEM            = 7;
    public static final byte ACTION_GENERAL             = 8;

    public static final int FLAG_AUTO_ATTACK = 1;
    public static final int FLAG_FORCE_ATTACK = 1 << 1;

    private static final int TIMER_ACTION = 1;
    private static final int ACTION_TICK_MS = 20;
    private static final long MIN_ACTION_TIMER_MS = 80L;
    private static final int MAX_PENDING_RECURSION = 8;

    // Controller is the sole executor for PC actions and PC timer mutations.
    // The CIO wheel only schedules expirations. No new queue or worker.
    private static final Logger EXECUTION_LOG = Logger.getLogger(CCreatureController.class.getName());
    private static final int EXECUTION_SLOTS = 32;
    private static final int EXECUTION_MASK = EXECUTION_SLOTS - 1;
    private static final int EXECUTION_LIMIT = 24;
    private static final int EXECUTION_WORDS = 8;
    private static final int EXEC_ACTION = 1;
    private static final int EXEC_TIMER = 2;
    private static final int EXEC_RESET = 3;
    private static final int EXEC_HEADING = 4;
    private static final int EXEC_SKILL_EFFECT = 5;
    private static final int SKILL_EFFECT_BEST_EFFORT = 1;
    private static final int EXEC_SKILL_HEARTBEAT = 6;
    private static final int EXEC_TELEPORT = 7;
    private static final int EXEC_SIGHT = 9;
    private static final int SIGHT_REFRESH_DOPPELGANGER = 1;
    private static final int EXEC_WHEEL_PC = 10;
    private static final int WHEEL_DEFERRED = 1;
    private static final int EXEC_REGEN_RESET = 11;
    private static final int EXEC_STOP_PSS_AUTO = 12;
    private static final int EXEC_DAMAGE = 13;
    private static final int EXEC_COUNTER_DAMAGE = 14;
    private static final int EXEC_MAGIC_DAMAGE = 15;
    private static final int EXEC_UNARMED_DAMAGE = 16;
    private static final int EXEC_CAST_BUFF = 17;
    private static final int EXEC_PRIVATE_STORE = 18;
    private static final int EXEC_BUILDER_PARAMETER = 19;
    private static final int EXEC_GUILTY = 20;
    private static final int EXEC_VIOLET_TIMER = 21;
    private static final int EXEC_OBSERVER_TIMER = 22;
    private static final int EXEC_WEAPON_PROC_HIT = 23;
    private static final int EXEC_NPC_DEATH_EXPLOSION = 24;
    private static final int EXEC_TELEPORT_RESET = 25;
    private static final int EXEC_CANCELLED = 0;
    private static final int DAMAGE_DIRECT = 1;
    private static final int DAMAGE_PERIODIC = 2;
    private static final int DAMAGE_BLEED_MOTION = 4;
    private static final int DAMAGE_MOTION = 8;
    private static final int DAMAGE_COUNTERED_SPELL = 16;
    private static final int DAMAGE_WEAPON_HP_RECOVERY = 32;
    private static final int DAMAGE_SPELL_HP_DRAIN = 64;
    private static final int DAMAGE_SPELL_HP_RECOVERY = 128;

    private static final VarHandle EXEC_TAIL;
    private static final VarHandle EXEC_WORK;
    private static final VarHandle EXEC_SIGHT_REFRESH;
    private static final VarHandle EXEC_READY = MethodHandles.arrayElementVarHandle(long[].class);

    static {
        try {
            final MethodHandles.Lookup lookup = MethodHandles.lookup();
            EXEC_TAIL = lookup.findVarHandle(CCreatureController.class, "executionTail", long.class);
            EXEC_WORK = lookup.findVarHandle(CCreatureController.class, "executionWork", int.class);
            EXEC_SIGHT_REFRESH = lookup.findVarHandle(CCreatureController.class, "sightRefreshIdentity", long.class);
        } catch (ReflectiveOperationException e) {
            throw new ExceptionInInitializerError(e);
        }
    }

    // Eight primitive words and two reusable references per slot.
    // No command objects, boxing, Runnable, or per-execution allocation.
    private final long[] executionWords = new long[EXECUTION_SLOTS * EXECUTION_WORDS];
    private final Object[] executionRefs = new Object[EXECUTION_SLOTS << 1];
    private final long[] executionReady = new long[EXECUTION_SLOTS];
    private volatile long executionTail;
    private volatile long executionHead;
    private volatile int executionWork;
    // A full controller ring does not block the NPC/world publisher. Instead,
    // one synthetic controller-owned refresh reconciles the current sight set.
    // High/low 32 bits hold the actor epoch/session; zero means not scheduled.
    private volatile long sightRefreshIdentity;
    private volatile Thread executionThread;
    private volatile Thread executionWaiter;

    private abstract static class OverflowEvent {
        final int session, epoch;
        final long afterTicket;

        OverflowEvent(int session, int epoch, long afterTicket) {
            this.session = session;
            this.epoch = epoch;
            this.afterTicket = afterTicket;
        }

        abstract void apply(CCreatureController owner, L1PcInstance pc);
    }

    private static final class TeleportResetOverflow extends OverflowEvent {
        TeleportResetOverflow(int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            owner.resetDirect(false);
        }
    }

    private static final class DamageOverflow extends OverflowEvent {
        final L1Character attacker;
        final int damage, kind;
        final long damagePayload;
        final int flags;

        DamageOverflow(L1Character attacker, int damage, int kind, long damagePayload,
                       int flags, int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
            this.attacker = attacker;
            this.damage = damage;
            this.kind = kind;
            this.damagePayload = damagePayload;
            this.flags = flags;
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            owner.OnDamagedMessage(pc, kind, attacker, damage, flags, damagePayload);
        }
    }

    private static final class DeathExplosionOverflow extends OverflowEvent {
        private final CNpcDeathExplosion explosion;
        private final long victimLife;

        DeathExplosionOverflow(CNpcDeathExplosion explosion, long victimLife,
                int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
            this.explosion = explosion;
            this.victimLife = victimLife;
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            explosion.applyTo(pc, victimLife);
        }
    }

    private static final class DoppelgangerAppearanceOverflow extends OverflowEvent {
        private final CDoppelganger monster;

        DoppelgangerAppearanceOverflow(CDoppelganger monster, int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
            this.monster = monster;
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            monster.refreshAppearanceFor(pc);
        }
    }

    private static final class WeaponProcOverflow extends OverflowEvent {
        private final L1PcInstance attacker;
        private final Definition definition;
        private final int damage, enchant, attackerSession, weaponObjectId, events;
        private final long sounds, victimLife, attackerLife;

        WeaponProcOverflow(L1PcInstance attacker, Definition definition, int damage, int enchant,
                int attackerSession, long attackerLife, long sounds, long victimLife, int weaponObjectId, int events,
                int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
            this.attacker = attacker;
            this.definition = definition;
            this.damage = damage;
            this.enchant = enchant;
            this.attackerSession = attackerSession;
            this.attackerLife = attackerLife;
            this.weaponObjectId = weaponObjectId;
            this.events = events;
            this.sounds = sounds;
            this.victimLife = victimLife;
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            CWeaponProcHit.settlePc(attacker, pc, definition, enchant, damage,
                    sounds, attackerSession, attackerLife, victimLife, weaponObjectId, events);
        }
    }

    /** A cast on another busy PC must not block its own controller. */
    private static final class DispelOverflow extends OverflowEvent {
        final int flags;

        DispelOverflow(int flags, int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
            this.flags = flags;
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            CIOThreadCallback.getInstance().applyCharacterSkillFromController(
                    pc, CIOThreadCallback.SKILL_OP_DISPEL, flags, 0);
        }
    }

    private static final class BuffOverflow extends OverflowEvent {
        final int skillId, duration, option, gfx;
        final CParty party;

        BuffOverflow(int skillId, int duration, int option, int gfx, CParty party,
                     int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
            this.skillId = skillId;
            this.duration = duration;
            this.option = option;
            this.gfx = gfx;
            this.party = party;
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            applyCastBuff(pc, skillId, duration, option, gfx, party);
        }
    }

    private static final class GuiltyOverflow extends OverflowEvent {
        final boolean refresh;
        final boolean visible;

        GuiltyOverflow(boolean refresh, boolean visible, int session, int epoch, long afterTicket) {
            super(session, epoch, afterTicket);
            this.refresh = refresh;
            this.visible = visible;
        }

        @Override void apply(CCreatureController owner, L1PcInstance pc) {
            pc.ChangeGuiltyFromController(session, refresh, visible);
        }
    }

    private final ConcurrentLinkedQueue<OverflowEvent> executionOverflow =
            new ConcurrentLinkedQueue<>();

    public boolean AddExecutable(byte type, int a0, int a1, int a2, int a3,
            long l0, double d0, Object o0, String s0, int flags) {
        if (type <= ACTION_NONE || type > ACTION_GENERAL) {
            throw new IllegalArgumentException("invalid action type " + type);
        }
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        // The 32-slot controller owns action serialization. Admission must
        // not depend on the thread currently driving the timer wheel.
        // All controller actions, including foreign-thread requests, enter this
        // same 32-slot sequence; unrelated world events retain their owner path.
        return executeOrPublish(EXEC_ACTION, type, a0, a1, a2, a3,
                l0, Double.doubleToRawLongBits(d0), flags, o0, s0,
                pc.getSessionStamp(), epoch);
    }

    public boolean OnDamaged(L1Character attacker, int damage, boolean counter) {
        return OnDamaged(attacker, damage, counter, false);
    }

    public boolean OnDamaged(L1Character attacker, int damage, boolean counter,
                             boolean applyMagicStack) {
        return OnDamaged(attacker, damage, counter, applyMagicStack, false);
    }

    public boolean OnDamaged(L1Character attacker, int damage, boolean counter,
                             boolean applyMagicStack, boolean unarmedPhysical) {
        return publishDamage(attacker, damage, counter, applyMagicStack, unarmedPhysical, 0, 0L);
    }

    public boolean OnItemTriggerHit(L1Character attacker, int damage, boolean applyMagicStack,
                                    long itemTriggerSounds) {
        return publishDamage(attacker, damage, false, applyMagicStack, false, DAMAGE_DIRECT, itemTriggerSounds);
    }

    public boolean OnDamageWithMotion(L1Character attacker, int damage, boolean counter,
            boolean applyMagicStack, boolean unarmedPhysical, boolean directHit, long itemTriggerSounds) {
        return publishDamage(attacker, damage, counter, applyMagicStack, unarmedPhysical,
                DAMAGE_MOTION | (directHit ? DAMAGE_DIRECT : 0), itemTriggerSounds);
    }

    public boolean OnWeaponProcHit(L1PcInstance attacker, Definition definition, int enchant,
                                   int damage, long sounds, long victimLife, int weaponObjectId, int events) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_WEAPON_PROC_HIT, events, damage, enchant, attacker.getSessionStamp(),
                L1PcInstance.focusWaveLifeOf(attacker), sounds, victimLife, weaponObjectId, attacker, definition,
                pc.getSessionStamp(), epoch);
    }

    /** A committed weapon drain returns to the recovering player's existing damage FIFO. */
    public boolean OnWeaponHpRecovery(L1PcInstance recipient, L1Character source, int amount) {
        if (recipient == null || source == null || amount <= 0) return false;
        final int epoch = actorEpoch;
        final int session = recipient.getSessionStamp();
        final long life = L1PcInstance.focusWaveLifeOf(recipient);
        if (actor != recipient || (epoch & 1) != 0 || actorEpoch != epoch
                || recipient.getSessionStamp() != session || recipient.isDead()
                || recipient.getCurrentHp() <= 0 || recipient.isLogoutStarted()) return false;
        // Reuse EXEC_DAMAGE and DamageOverflow, including full-ring handoff.
        return executeOrPublish(EXEC_DAMAGE, 0, amount, 0, 0, 0,
                life, 0L, DAMAGE_WEAPON_HP_RECOVERY, source, null, session, epoch);
    }

    /** Reuse the caster's existing HP/damage FIFO, with the original life token. */
    public boolean OnSpellHpRecovery(L1PcInstance recipient, L1Character source, int amount, long sourceLife) {
        if (recipient == null || source == null || amount <= 0) return false;
        final int epoch = actorEpoch;
        final int session = recipient.getSessionStamp();
        if (actor != recipient || (epoch & 1) != 0 || actorEpoch != epoch
                || CSkillEffect_i_heal.drainLifeOf(recipient) != sourceLife
                || recipient.isDead() || recipient.getCurrentHp() <= 0 || recipient.isLogoutStarted()) return false;
        return executeOrPublish(EXEC_DAMAGE, 0, amount, 0, 0, 0,
                sourceLife, 0L, DAMAGE_SPELL_HP_RECOVERY, source, null, session, epoch);
    }

    public boolean OnSpellHpDrain(L1Character attacker, int damage, boolean magicStack,
            boolean directHit, boolean showDamageMotion) {
        if (attacker == null || damage <= 0) return false;
        final int flags = DAMAGE_SPELL_HP_DRAIN | (directHit ? DAMAGE_DIRECT : 0)
                | (showDamageMotion ? DAMAGE_MOTION : 0);
        // The existing damage event (including overflow) carries the source life
        // in its payload. There are no weapon sounds on this fallback spell path.
        return publishDamage(attacker, damage, false, magicStack, false, flags,
                CSkillEffect_i_heal.drainLifeOf(attacker));
    }

    public boolean OnPeriodicDamage(L1Character attacker, int damage, boolean showBleedMotion) {
        final int flags = DAMAGE_PERIODIC | (showBleedMotion ? DAMAGE_BLEED_MOTION : 0);
        return publishDamage(attacker, damage, false, false, false, flags, 0L);
    }

    public boolean OnNpcDeathExplosion(CNpcDeathExplosion explosion) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_NPC_DEATH_EXPLOSION, 0, 0, 0, 0, 0,
                L1PcInstance.focusWaveLifeOf(pc), 0L, 0, explosion, null, pc.getSessionStamp(), epoch);
    }

    public boolean OnCounteredSpell(L1Character attacker, long victimLife, int victimSession) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || pc.getSessionStamp() != victimSession || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        // An absorbed spell shares the damage FIFO, including its full-ring overflow.
        return executeOrPublish(EXEC_MAGIC_DAMAGE, 0, 0, 0, 0, 0,
                victimLife, 0L, DAMAGE_COUNTERED_SPELL, attacker, null, victimSession, epoch);
    }

    private boolean publishDamage(L1Character attacker, int damage, boolean counter,
            boolean applyMagicStack, boolean unarmedPhysical, int flags, long itemTriggerSounds) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(counter ? EXEC_COUNTER_DAMAGE
                : applyMagicStack ? EXEC_MAGIC_DAMAGE
                : unarmedPhysical ? EXEC_UNARMED_DAMAGE : EXEC_DAMAGE,
                0, damage, 0, 0, 0, itemTriggerSounds, 0L, flags, attacker, null,
                pc.getSessionStamp(), epoch);
    }

    /** Wheel callback follows the same controller serial execution order. */
    public boolean AddExecutableTimer(int id, int generation) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        // Timer callbacks enter the same controller sequencer as actions.
        // Stale actor/session identity is checked again at drain time.
        return executeOrPublish(EXEC_TIMER, 0, id, generation, 0, 0,
                0L, 0L, 0, null, null,
                pc.getSessionStamp(), epoch);
    }

    /** Skill state mutations use the same per-PC FIFO as movement and attack. */
    public boolean AddExecutableSkillEffect(byte op, int skillId, int timeMillis) {
        return publishSkillEffect(op, skillId, timeMillis, 0);
    }

    public boolean TryFinishWardClaim(byte op, int skillId, int generation) {
        return publishSkillEffect(op, skillId, generation, SKILL_EFFECT_BEST_EFFORT);
    }

    private boolean publishSkillEffect(byte op, int skillId, int timeMillis, int action) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_SKILL_EFFECT, action, op, skillId, timeMillis, 0,
                0L, 0L, 0, null, null, pc.getSessionStamp(), epoch);
    }

    public boolean addExecutableCastBuff(L1PcInstance recipient, int skillId, int duration, int option, int gfx, CParty party) {
        final int epoch = actorEpoch;
        if (actor != recipient || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_CAST_BUFF, 0, skillId, duration, option, gfx,
                0L, 0L, 0, party, null, recipient.getSessionStamp(), epoch);
    }

    private static void applyCastBuff(L1PcInstance pc, int id, int duration, int option, int gfx, CParty party) {
        if (party != null && pc.getParty() != party) return;
        CSkillInfo.contextStartFromOwner(pc, id, duration, option, gfx, party != null);
    }

    /** A wheel expiration may only mutate a PC on its controller FIFO. */
    public boolean AddExecutableSkillHeartbeat(L1PcInstance pc, int session, int generation) {
        final int epoch = actorEpoch;
        if (actor != pc || (epoch & 1) != 0 || actorEpoch != epoch
                || pc.getSessionStamp() != session) return false;
        return executeOrPublish(EXEC_SKILL_HEARTBEAT, 0, generation, 0, 0, 0,
                0L, 0L, 0, null, null, session, epoch);
    }

    /** CIO wheel only provides the due-time signal; PC state runs on this FIFO. */
    public boolean AddExecutableWheelTask(CIOThreadCallback.WheelTask task) {
        return addExecutableWheelTask(task, false);
    }

    /** A strike started by a cast must wait for that cast's consumption and packets. */
    boolean AddDeferredExecutableWheelTask(CIOThreadCallback.WheelTask task) {
        return addExecutableWheelTask(task, true);
    }

    private boolean addExecutableWheelTask(CIOThreadCallback.WheelTask task, boolean defer) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (task == null || pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_WHEEL_PC, defer ? WHEEL_DEFERRED : 0, 0, 0, 0, 0,
                0L, 0L, 0, task, null, pc.getSessionStamp(), epoch);
    }

    private CActiveMultiHit executingMultiHit;

    void executeMultiHitStrike(CActiveMultiHit chain, L1PcInstance pc, L1Character target) {
        final CActiveMultiHit previous = executingMultiHit;
        executingMultiHit = chain;
        try {
            target.onAction(pc);
        } finally {
            executingMultiHit = previous;
        }
    }

    public int ConsumeFouStrikeBonus(L1PcInstance pc, L1Character target) {
        final CActiveMultiHit strike = executingMultiHit;
        if (strike == null || !IsExecutingActor(pc)) return CActiveMultiHit.NO_FOU_BONUS;
        return strike.consumeFouBonus(pc, target);
    }

    boolean isCurrentMultiHitStrike(L1PcInstance pc, L1Character target) {
        final CActiveMultiHit strike = executingMultiHit;
        return strike == null || !IsExecutingActor(pc) || !strike.isTarget(target) || strike.matches(pc, target);
    }

    public boolean SetBuilderParameter(L1PcInstance recipient, L1PcInstance gm, int parameter, int value) {
        final int epoch = actorEpoch;
        if (recipient == null || gm == null || actor != recipient || (epoch & 1) != 0
                || actorEpoch != epoch || !hasParameterAccess(gm)) return false;
        final CUserSocket gmSession = gm.getNetConnection();
        final int gmStamp = gm.getSessionStamp();
        if (gmSession == null || !gmSession.ownsReadyGameSession()
                || gmSession.getActiveChar() != gm || gm.isLogoutStarted()) return false;
        return executeOrPublish(EXEC_BUILDER_PARAMETER, 0, parameter, value, gmStamp, 0,
                0L, 0L, 0, gm, gmSession, recipient.getSessionStamp(), epoch);
    }

    private static boolean hasParameterAccess(L1PcInstance gm) {
        return gm.getAccessLevel() > 0 && gm.getAccessLevel() == Config.GMCODE
                && gm.getAccessLevel() != Config.SUB_GMCODE;
    }

    public boolean StartPrivateStore(CUserSocket session, int stamp, Runnable transition) {
        return submitPrivateStore(session, stamp, true, transition);
    }

    public boolean ClosePrivateStore(CUserSocket session, int stamp, Runnable transition) {
        return submitPrivateStore(session, stamp, false, transition);
    }

    private boolean submitPrivateStore(CUserSocket session, int stamp, boolean opening, Runnable transition) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (session == null || transition == null || pc == null || (epoch & 1) != 0 || actorEpoch != epoch
                || !session.ownsReadyGameSession() || !pc.isItemTransferSession(session, stamp)) return false;
        return executeOrPublish(EXEC_PRIVATE_STORE, 0, stamp, opening ? 1 : 0, 0, 0,
                0L, 0L, 0, session, transition, stamp, epoch);
    }

    /** Stop PSS-owned repeating combat without resetting unrelated PC actions. */
    public boolean StopPlaySupportAutoActions() {
        final L1PcInstance pc = actor;
        final int epoch = actorEpoch;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_STOP_PSS_AUTO, 0, 0, 0, 0, 0,
                0L, 0L, 0, null, null, pc.getSessionStamp(), epoch);
    }

    public boolean AddExecutableRegenReset() {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_REGEN_RESET, 0, 0, 0, 0, 0,
                0L, 0L, 0, null, null, pc.getSessionStamp(), epoch);
    }

    /** Teleport completion is ordered with the PC's in-flight game actions. */
    public boolean AddExecutableTeleport(L1PcInstance pc, int session, int teleportEpoch) {
        final int epoch = actorEpoch;
        if (actor != pc || (epoch & 1) != 0 || actorEpoch != epoch
                || pc.getSessionStamp() != session) return false;
        return executeOrPublish(EXEC_TELEPORT, 0, teleportEpoch, session, 0, 0,
                0L, 0L, 0, null, null, session, epoch);
    }

    public boolean ChangeHeading(int heading) {
        if ((heading & ~7) != 0) return false;
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch
                || ownerShardIndex() < 0) return false;
        return executeOrPublish(EXEC_HEADING, 0, heading, 0, 0, 0,
                0L, 0L, 0, null, null, pc.getSessionStamp(), epoch);
    }

    /**
     * LocalWorldMap may dispatch visibility notifications from a CIO wheel
     * thread while the PC is executing RECV on a NIO.2 completion thread.
     * Route the viewer's known-object mutation through the same 32-slot
     * controller serializer as movement, skills, and action timers.
     * No extra worker, Runnable, or command queue is allocated.
     */
    public boolean ReconcileSight(CWorldObject observed, boolean leaving) {
        if (observed == null) return false;
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || pc == observed || (epoch & 1) != 0
                || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_SIGHT, 0, leaving ? 1 : 0,
                0, 0, 0, 0L, 0L, 0, observed, null,
                pc.getSessionStamp(), epoch);
    }

    public boolean RefreshDoppelganger(CDoppelganger monster) {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_SIGHT, SIGHT_REFRESH_DOPPELGANGER,
                0, 0, 0, 0, 0L, 0L, 0, monster, null, pc.getSessionStamp(), epoch);
    }

    /** The next ReconcileSight would run inline for this same serialized actor. */
    public boolean IsExecutingActor(L1PcInstance pc) {
        if (Thread.currentThread() != executionThread) return false;
        final int epoch = actorEpoch;
        return (epoch & 1) == 0 && actor == pc && actorEpoch == epoch;
    }

    /** Existing generic sight refresh; no item-specific controller ticket. */
    public boolean RefreshSight() {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        return pc != null && (epoch & 1) == 0 && actorEpoch == epoch
                && requestSightRefresh(pc.getSessionStamp(), epoch);
    }

    public int ExecutableBacklog() {
        final long count = executionTail - executionHead;
        return (int) Math.max(0L, Math.min(EXECUTION_LIMIT, count));
    }

    public boolean AddExecutableGuilty(L1PcInstance pc, boolean refresh, boolean visible) {
        final int epoch = actorEpoch;
        final int session = pc.getSessionStamp();
        if ((epoch & 1) != 0 || actor != pc || actorEpoch != epoch) return false;
        return executeOrPublish(EXEC_GUILTY, refresh ? 1 : 0, visible ? 1 : 0,
                session, 0, 0, 0L, 0L, 0, null, null, session, epoch);
    }

    public boolean AddExecutableVioletBoy(L1PcInstance pc, int session, int shard, long phaseDeadlineMs) {
        final int epoch = actorEpoch;
        if ((epoch & 1) != 0 || actor != pc || actorEpoch != epoch || pc.getSessionStamp() != session)
            return false;
        return executeOrPublish(EXEC_VIOLET_TIMER, 0, session, shard, 0, 0,
                phaseDeadlineMs, 0L, 0, null, null, session, epoch);
    }

    public boolean AddExecutableObserver(L1PcInstance pc, int session, int generation, long smartId) {
        final int epoch = actorEpoch;
        if ((epoch & 1) != 0 || actor != pc || actorEpoch != epoch || pc.getSessionStamp() != session)
            return false;
        return executeOrPublish(EXEC_OBSERVER_TIMER, 0, session, generation, 0, 0,
                smartId, 0L, 0, null, null, session, epoch);
    }

    /**
     * A saturated sight FIFO must never park an NPC shard or world publisher.
     * Coalesce the overflow into one controller-owned full reconciliation.
     * The synthetic work participates in executionWork just like a published
     * slot, but consumes no ring entry, reference, or newly allocated object.
     */
    private boolean requestSightRefresh(int session, int epoch) {
        final L1PcInstance pc = actor;
        if (pc == null || actorEpoch != epoch || pc.getSessionStamp() != session) return false;
        final long identity = ((long) epoch << 32) | (session & 0xFFFF_FFFFL);
        for (;;) {
            final long pending = (long) EXEC_SIGHT_REFRESH.getVolatile(this);
            if (pending == identity) return true;
            if (EXEC_SIGHT_REFRESH.compareAndSet(this, pending, identity)) {
                if (pending == 0L) signalAndDrain();
                return true;
            }
        }
    }

    private boolean executeOrPublish(int kind, int action,
            int a0, int a1, int a2, long a3,
            long l0, long d0Bits, int flags, Object o0, Object o1,
            int expectedSession, int expectedEpoch) {
        // Reentry is immediate, but never execute a stale actor or session.
        if (Thread.currentThread() == executionThread && (kind != EXEC_WHEEL_PC || action != WHEEL_DEFERRED)) {
            final L1PcInstance pc = actor;
            if (actorEpoch != expectedEpoch || (pc == null
                    ? kind != EXEC_RESET || expectedSession != 0
                    : pc.getSessionStamp() != expectedSession)) return false;
            executeDirect(kind, action, a0, a1, a2, a3, l0, d0Bits, flags, o0, o1);
            return true;
        }

        final long ticket;
        for (;;) {
            final long tail = executionTail;
            // Timer-wheel producers retry with their existing node if the ring is full.
            final boolean mustComplete = kind == EXEC_RESET || (kind == EXEC_SKILL_EFFECT && action != SKILL_EFFECT_BEST_EFFORT)
                    || kind == EXEC_SIGHT
                    || kind == EXEC_REGEN_RESET || kind == EXEC_STOP_PSS_AUTO;
            if (tail - executionHead >= EXECUTION_LIMIT) {
                if (kind == EXEC_SIGHT) {
                    if (action == SIGHT_REFRESH_DOPPELGANGER) {
                        final L1PcInstance current = actor;
                        if (current == null || actorEpoch != expectedEpoch
                                || current.getSessionStamp() != expectedSession) return false;
                        executionOverflow.offer(new DoppelgangerAppearanceOverflow((CDoppelganger) o0,
                                expectedSession, expectedEpoch, tail));
                        signalAndDrain();
                        return true;
                    }
                    return requestSightRefresh(expectedSession, expectedEpoch);
                }
                if (kind == EXEC_GUILTY) {
                    // A combat producer may own another PC's controller.
                    // Preserve every refresh without waiting for a full ring.
                    final L1PcInstance current = actor;
                    if (actorEpoch != expectedEpoch || current == null
                            || current.getSessionStamp() != expectedSession) return false;
                    executionOverflow.offer(new GuiltyOverflow(action != 0, a0 != 0,
                            expectedSession, expectedEpoch, tail));
                    signalAndDrain();
                    return true;
                }
                if (kind == EXEC_DAMAGE || kind == EXEC_COUNTER_DAMAGE
                        || kind == EXEC_MAGIC_DAMAGE || kind == EXEC_UNARMED_DAMAGE || kind == EXEC_CAST_BUFF
                        || (kind == EXEC_SKILL_EFFECT && a0 == CIOThreadCallback.SKILL_OP_DISPEL)
                        || kind == EXEC_WEAPON_PROC_HIT || kind == EXEC_NPC_DEATH_EXPLOSION
                        || kind == EXEC_TELEPORT_RESET) {
                    // Cross-controller producers must not wait for a full ring. Drain
                    // their work after the tickets already reserved on this controller.
                    final L1PcInstance current = actor;
                    if (actorEpoch != expectedEpoch || current == null
                            || current.getSessionStamp() != expectedSession) return false;
                    final OverflowEvent overflow = switch (kind) {
                        case EXEC_TELEPORT_RESET -> new TeleportResetOverflow(expectedSession, expectedEpoch, tail);
                        case EXEC_SKILL_EFFECT -> new DispelOverflow(a1, expectedSession, expectedEpoch, tail);
                        case EXEC_CAST_BUFF -> new BuffOverflow(a0, a1, a2, (int) a3, (CParty) o0,
                                expectedSession, expectedEpoch, tail);
                        case EXEC_WEAPON_PROC_HIT -> new WeaponProcOverflow((L1PcInstance) o0,
                                (Definition) o1, a0, a1, a2, a3, l0, d0Bits, flags, action, expectedSession, expectedEpoch, tail);
                        case EXEC_NPC_DEATH_EXPLOSION -> new DeathExplosionOverflow((CNpcDeathExplosion) o0, l0,
                                expectedSession, expectedEpoch, tail);
                        default -> new DamageOverflow((L1Character) o0, a0, kind, l0, flags,
                                expectedSession, expectedEpoch, tail);
                    };
                    executionOverflow.offer(overflow);
                    signalAndDrain();
                    return true;
                }
                if (!mustComplete) {
                    return false;
                }
                // Do not trap a producer waiting for a controller that was
                // rebound or logged out while its ring remained saturated.
                final L1PcInstance current = actor;
                if (actorEpoch != expectedEpoch || (current == null
                        ? kind != EXEC_RESET || expectedSession != 0
                        : current.getSessionStamp() != expectedSession)) return false;
                LockSupport.parkNanos(this, 100_000L);
                continue;
            }
            if (EXEC_TAIL.compareAndSet(this, tail, tail + 1L)) {
                ticket = tail;
                break;
            }
        }

        final int slot = (int) ticket & EXECUTION_MASK;
        final int offset = slot * EXECUTION_WORDS;
        try {
            // One long already reserved per slot: kind in low 32 bits,
            // producer session generation in high 32 bits. No extra slot data.
            executionWords[offset] = ((long) expectedSession << 32) | (kind & 0xFFFF_FFFFL);
            executionWords[offset + 1] = action;
            // a0 uses only the low half. Retain the actor epoch in its
            // previously unused upper half without enlarging a 32-slot entry.
            executionWords[offset + 2] = ((long) expectedEpoch << 32) | (a0 & 0xFFFF_FFFFL);
            executionWords[offset + 3] = a1;
            executionWords[offset + 4] = a2;
            executionWords[offset + 5] = a3;
            executionWords[offset + 6] = l0;
            executionWords[offset + 7] = d0Bits;
            // Encode flags in the otherwise unused upper 32 bits of action word.
            executionWords[offset + 1] |= (long) flags << 32;
            executionRefs[slot << 1] = o0;
            executionRefs[(slot << 1) + 1] = o1;
            if (kind == EXEC_WHEEL_PC && o0 instanceof CIOThreadCallback.RetainedWheelTask retained)
                retained.retainWheelReference();
        } catch (Throwable failure) {
            // A reserved ticket must always become consumable.
            executionWords[offset] = EXEC_CANCELLED;
            EXEC_READY.setRelease(executionReady, slot, ticket + 1L);
            signalAndDrain();
            throw failure;
        }
        EXEC_READY.setRelease(executionReady, slot, ticket + 1L);
        signalAndDrain();
        return true;
    }

    private void signalAndDrain() {
        final Thread waiter = executionWaiter;
        if (waiter != null) {
            LockSupport.unpark(waiter);
        }
        if ((int) EXEC_WORK.getAndAdd(this, 1) == 0) {
            drainExecutables();
        }
    }

    private void drainExecutables() {
        final Thread runner = Thread.currentThread();
        executionThread = runner;
        for (;;) {
            final long ticket = executionHead;
            final OverflowEvent overflow = executionOverflow.peek();
            if (overflow != null && overflow.afterTicket <= ticket) {
                // Events overflow only after older ring tickets are reserved.
                // Honor the overflow boundary before consuming a newer ticket.
                final OverflowEvent event = executionOverflow.poll();
                if (event != null) {
                    try {
                        final L1PcInstance victim = actor;
                        if (victim != null && actorEpoch == event.epoch
                                && victim.getSessionStamp() == event.session) {
                            event.apply(this, victim);
                        }
                    } catch (Throwable failure) {
                        EXECUTION_LOG.log(Level.SEVERE,
                                "CCreatureController overflow execution failed", failure);
                    }
                }
            } else if (ticket == executionTail) {
                // A full sight ring is represented by one virtual work item.
                // Its data is not stored in the ring and must be processed only
                // after all earlier real FIFO tickets have been consumed.
                final long identity = (long) EXEC_SIGHT_REFRESH.getAndSet(this, 0L);
                if (identity != 0L) {
                    try {
                        final L1PcInstance pc = actor;
                        if (pc != null && pc.getClusterMapId() >= 0 && !pc.isLogoutStarted()
                                && actorEpoch == (int) (identity >>> 32)
                                && pc.getSessionStamp() == (int) identity) {
                            pc.refreshSight();
                        }
                    } catch (Throwable failure) {
                        EXECUTION_LOG.log(Level.SEVERE, "CCreatureController sight refresh failed", failure);
                    }
                }
            } else {
                final int slot = (int) ticket & EXECUTION_MASK;
                final int offset = slot * EXECUTION_WORDS;
                int spins = 0;
                while ((long) EXEC_READY.getAcquire(executionReady, slot) != ticket + 1L) {
                    if (++spins <= 1000) {
                        Thread.onSpinWait();
                    } else {
                        executionWaiter = runner;
                        if ((long) EXEC_READY.getAcquire(executionReady, slot) != ticket + 1L) {
                            LockSupport.parkNanos(this, 10_000_000L);
                        }
                        executionWaiter = null;
                        spins = 0;
                    }
                }

                try {
                    final long kindAndSession = executionWords[offset];
                    final int kind = (int) kindAndSession;
                    final L1PcInstance pc = actor;
                    if (kind != EXEC_CANCELLED
                            && actorEpoch == (int) (executionWords[offset + 2] >>> 32)
                            && (pc == null
                                    ? kind == EXEC_RESET && (int) (kindAndSession >>> 32) == 0
                                    : pc.getSessionStamp() == (int) (kindAndSession >>> 32))) {
                        final long packed = executionWords[offset + 1];
                        executeDirect(kind, (int) packed,
                                (int) executionWords[offset + 2],
                                (int) executionWords[offset + 3],
                                (int) executionWords[offset + 4],
                                executionWords[offset + 5],
                                executionWords[offset + 6],
                                executionWords[offset + 7], (int) (packed >>> 32),
                                executionRefs[slot << 1],
                                executionRefs[(slot << 1) + 1]);
                    }
                } catch (Throwable failure) {
                    EXECUTION_LOG.log(Level.SEVERE, "CCreatureController executable failed", failure);
                } finally {
                    // Also retire stale-session wheel deliveries that never execute.
                    final Object wheelTask = (int) executionWords[offset] == EXEC_WHEEL_PC
                            ? executionRefs[slot << 1] : null;
                    executionRefs[slot << 1] = null;
                    executionRefs[(slot << 1) + 1] = null;
                    EXEC_READY.setRelease(executionReady, slot, 0L);
                    executionHead = ticket + 1L;
                    if (wheelTask instanceof CIOThreadCallback.RetainedWheelTask retained)
                        retained.releaseWheelReference();
                }
            }

            // Clear identity before allowing a new first drainer to start.
            executionThread = null;
            if ((int) EXEC_WORK.getAndAdd(this, -1) == 1) {
                return;
            }
            executionThread = runner;
        }
    }

    private void OnDamagedMessage(L1PcInstance victim, int kind, L1Character attacker, int damage,
                                  int flags, long damagePayload) {
        final boolean showDamageMotion = (flags & DAMAGE_MOTION) != 0;
        if ((flags & DAMAGE_WEAPON_HP_RECOVERY) != 0) {
            if (damage > 0 && damagePayload == L1PcInstance.focusWaveLifeOf(victim)
                    && CWorld.getInstance().findObject(victim.getId()) == victim) {
                CItemTriggerRecovery.ApplyHp(victim, attacker, damage, false);
            }
        } else if ((flags & DAMAGE_SPELL_HP_RECOVERY) != 0) {
            CSkillEffect_i_heal.applySpellHpRecovery(victim, damage, damagePayload);
        } else if ((flags & DAMAGE_SPELL_HP_DRAIN) != 0) {
            victim.GotSpellHpDrain(attacker, damage, kind == EXEC_MAGIC_DAMAGE,
                    (flags & DAMAGE_DIRECT) != 0, showDamageMotion, damagePayload);
        } else if ((flags & DAMAGE_COUNTERED_SPELL) != 0) {
            victim.GotCounteredSpell(attacker, damagePayload);
        } else if (kind == EXEC_COUNTER_DAMAGE) {
            victim.GotCounterBarrierDamage(attacker, damage, showDamageMotion);
        } else if (kind == EXEC_UNARMED_DAMAGE) {
            victim.GotUnarmedPhysicalDamage(attacker, damage, showDamageMotion);
        } else if ((flags & DAMAGE_PERIODIC) != 0) {
            victim.GotPeriodicDamage(attacker, damage, (flags & DAMAGE_BLEED_MOTION) != 0);
        } else if ((flags & DAMAGE_DIRECT) != 0) {
            victim.GotItemTriggerHit(attacker, damage, kind == EXEC_MAGIC_DAMAGE, damagePayload, showDamageMotion);
        } else {
            victim.GotDamage(attacker, damage, kind == EXEC_MAGIC_DAMAGE, showDamageMotion);
        }
    }

    private void executeDirect(int kind, int action,
            int a0, int a1, int a2, long a3Payload,
            long l0, long d0Bits, int flags, Object o0, Object o1) {
        final int a3 = (int) a3Payload;
        switch (kind) {
        case EXEC_ACTION:
            Submit((byte) action, a0, a1, a2, a3, l0,
                    Double.longBitsToDouble(d0Bits), o0, (String) o1, flags);
            break;
        case EXEC_DAMAGE:
        case EXEC_MAGIC_DAMAGE:
        case EXEC_UNARMED_DAMAGE:
        case EXEC_COUNTER_DAMAGE: {
            final L1PcInstance victim = actor;
            if (victim != null) {
                OnDamagedMessage(victim, kind, (L1Character) o0, a0, flags, l0);
            }
            break;
        }
        case EXEC_WEAPON_PROC_HIT: {
            final L1PcInstance victim = actor;
            if (victim != null) {
                CWeaponProcHit.settlePc((L1PcInstance) o0, victim, (Definition) o1, a1, a0,
                        l0, a2, a3Payload, d0Bits, flags, action);
            }
            break;
        }
        case EXEC_NPC_DEATH_EXPLOSION: {
            final L1PcInstance victim = actor;
            if (victim != null) ((CNpcDeathExplosion) o0).applyTo(victim, l0);
            break;
        }
        case EXEC_BUILDER_PARAMETER: {
            final L1PcInstance pc = actor;
            final L1PcInstance gm = (L1PcInstance) o0;
            final CUserSocket gmSession = (CUserSocket) o1;
            if (pc == null || gm.getSessionStamp() != a2 || gm.getNetConnection() != gmSession
                    || gmSession.getActiveChar() != gm || !gmSession.ownsReadyGameSession()
                    || gm.isLogoutStarted() || !hasParameterAccess(gm)) break;
            final boolean applied = pc.ApplyBuilderParameter(a0, a1);
            SC_SystemMessage.send(gm, applied
                    ? pc.getName() + "의 능력치가 변경되었습니다."
                    : pc.getName() + " 능력치 변경 불가: 범위 또는 진행 중인 거래/저장을 확인하세요.");
            break;
        }
        case EXEC_PRIVATE_STORE: {
            final L1PcInstance pc = actor;
            if (pc != null) {
                if (privateStoreAction == null) privateStoreAction = new CPrivateStoreAction(this);
                privateStoreAction.execute(pc, (CUserSocket) o0, a0, a1 != 0, (Runnable) o1);
            }
            break;
        }
        case EXEC_TIMER:
            TimerExpired(a0, a1);
            break;
        case EXEC_RESET:
        case EXEC_TELEPORT_RESET:
            resetDirect(kind == EXEC_RESET);
            break;
        case EXEC_STOP_PSS_AUTO:
            stopPssAutoDirect();
            break;
        case EXEC_SKILL_EFFECT: {
            final L1PcInstance pc = actor;
            if (pc != null) {
                CIOThreadCallback.getInstance().applyCharacterSkillFromController(
                        pc, (byte) a0, a1, a2);
            }
            break;
        }
        case EXEC_CAST_BUFF: {
            final L1PcInstance pc = actor;
            if (pc != null) applyCastBuff(pc, a0, a1, a2, a3, (CParty) o0);
            break;
        }
        case EXEC_SKILL_HEARTBEAT: {
            final L1PcInstance pc = actor;
            if (pc != null) {
                CIOThreadCallback.getInstance().runSkillHeartbeatFromController(pc, a0);
            }
            break;
        }
        case EXEC_TELEPORT: {
            final L1PcInstance pc = actor;
            if (pc != null) pc.OnTeleport(a1, a0);
            break;
        }
        case EXEC_REGEN_RESET: {
            final L1PcInstance pc = actor;
            if (pc != null) pc.getRegenController().Reset();
            break;
        }
        case EXEC_WHEEL_PC: {
            final L1PcInstance pc = actor;
            if (pc != null && o0 instanceof CIOThreadCallback.WheelTask) {
                ((CIOThreadCallback.WheelTask) o0).runOnController(pc);
            }
            break;
        }
        case EXEC_SIGHT: {
            final L1PcInstance pc = actor;
            final CWorldObject observed = (CWorldObject) o0;
            if (pc != null && observed != null && pc != observed) {
                try {
                    if (action == SIGHT_REFRESH_DOPPELGANGER)
                        ((CDoppelganger) observed).refreshAppearanceFor(pc);
                    else if (observed.getClusterMapId() < 0 || pc.getClusterMapId() < 0 || pc.isLogoutStarted())
                        pc.outOfSight(observed);
                    else pc.reconcileSight(observed);
                } catch (RuntimeException failure) {
                    EXECUTION_LOG.log(Level.WARNING,
                            "Sight update failed for viewer " + pc.getId() + " and object " + observed.getId(),
                            failure);
                }
            }
            break;
        }
        case EXEC_GUILTY: {
            final L1PcInstance pc = actor;
            if (pc != null) pc.ChangeGuiltyFromController(a1, action != 0, a0 != 0);
            break;
        }
        case EXEC_VIOLET_TIMER: {
            final L1PcInstance pc = actor;
            if (pc != null) pc.ProcessVioletBoy(a0, a1, l0);
            break;
        }
        case EXEC_OBSERVER_TIMER: {
            final L1PcInstance pc = actor;
            if (pc != null) pc.OnObserverDeadline(a0, a1, l0);
            break;
        }
        case EXEC_HEADING: {
            final L1PcInstance pc = actor;
            if (pc != null && (a0 & ~7) == 0 && pc.getHeading() != a0) {
                pc.setHeading(a0);
                if (!pc.isGmInvis() && !pc.isGhost() && !pc.isInvisble()) {
                    SC_ChangeHeading.broadcast(pc, pc.getId(), a0);
                }
            }
            break;
        }
        default:
            break;
        }
    }

    // SetActor/session changes may be observed by another completion thread.
    private volatile L1PcInstance actor;
    // Even values denote stable actors; odd values mean SetActor is changing
    // the identity. A ticket captures this epoch, not just the session stamp,
    // so an old action cannot execute on a different actor with the same stamp.
    private volatile int actorEpoch = 2;
    // Keep the last stable CIO owner across the disconnect/cleanup boundary.
    private volatile int lastOwnerShard = -1;

    private byte currentType;
    private byte pendingType;

    private int c0, c1, c2, c3;
    private long cl0;
    private double cd0;
    private Object co0;
    private String cs0;
    private int cflags;

    private int p0, p1, p2, p3;
    private long pl0;
    private double pd0;
    private Object po0;
    private String ps0;
    private int pflags;

    private int timerGeneration;
    private boolean timerArmed;

    private int resumeAutoTargetId;
    private int resumeAutoX;
    private int resumeAutoY;

    private final CMoveAction moveAction;
    private final CAttackAction attackAction;
    private final CAttackWaitAction attackWaitAction;
    private final CMoveToTargetAction moveToTargetAction;
    private final CMoveToTargetWaitAction moveToTargetWaitAction;
    
    private final CSkillAction skillAction;
    private final CGetItemAction getItemAction;
    
    private final CGeneralAction generalAction;
    // Only the serializer creates and uses this action. Slots retain the request data.
    private CPrivateStoreAction privateStoreAction;

    public CCreatureController(L1PcInstance actor) {
        this.actor = actor;
        moveAction = new CMoveAction(this);
        skillAction = new CSkillAction(this);
        attackAction = new CAttackAction(this);
        getItemAction = new CGetItemAction(this);
        generalAction = new CGeneralAction(this);
        attackWaitAction = new CAttackWaitAction(this);
        moveToTargetAction = new CMoveToTargetAction(this);
        moveToTargetWaitAction = new CMoveToTargetWaitAction(this);
    }

    public synchronized void SetActor(L1PcInstance actor) {
        if (this.actor == actor) return;
        actorEpoch++;
        try {
            ClearAutoResume();
            lastOwnerShard = -1;
            this.actor = actor;
        } finally {
            actorEpoch++;
        }
    }

    public L1PcInstance actor() {
        return actor;
    }

    // Existing per-PC controller is the lifetime owner of combat scratch.
    CAttackAction attackAction() {
        return attackAction;
    }

    public int ownerShardIndex() {
        final L1PcInstance pc = actor;
        if (pc != null) {
            final int owner = CIOThreadCallback.getInstance().ownerShardIndex(pc);
            if (owner >= 0) {
                lastOwnerShard = owner;
                return owner;
            }
        }
        return lastOwnerShard;
    }

    public byte currentActionType() {
        return currentType;
    }

    public byte pendingActionType() {
        return pendingType;
    }

    public boolean HasPendingAction() {
        return pendingType != ACTION_NONE;
    }

    // ---------------------------------------------------------------------
    // Packet / AI entry points
    // ---------------------------------------------------------------------

    /** All actions enter this controller's existing 32-slot sequencer. */
    private void SubmitEntry(byte type, int a0, int a1, int a2, int a3,
            long l0, double d0, Object o0, String s0, int flags) {
        final L1PcInstance pc = actor;
        if (pc == null || ownerShardIndex() < 0 || actor != pc) return;
        AddExecutable(type, a0, a1, a2, a3,
                l0, d0, o0, s0, flags);
    }

    public void Move(int x, int y, int heading) {
        final long receivedNanos = System.nanoTime();
        final L1PcInstance pc = actor;
        final int epoch = actorEpoch;
        if (pc == null || pc.get_teleport() || (epoch & 1) != 0 || ownerShardIndex() < 0) return;
        final int stamp = pc.getSessionStamp();
        final int teleportEpoch = pc.teleportTimerEpoch();
        final int mapId = pc.getMapId();
        if (actor != pc || actorEpoch != epoch || pc.getSessionStamp() != stamp
                || pc.get_teleport() || pc.teleportTimerEpoch() != teleportEpoch) return;
        // MOVE's unused flags word carries the map; l0 carries the complete
        // monotonic receive timestamp. No boxing or extra ring storage.
        if (!executeOrPublish(EXEC_ACTION, ACTION_MOVE, x, y, heading & 7,
                teleportEpoch, receivedNanos, 0L, mapId, null, null, stamp, epoch)
                && actor == pc && actorEpoch == epoch && pc.getSessionStamp() == stamp
                && pc.getMapId() == mapId && pc.teleportTimerEpoch() == teleportEpoch
                && !pc.get_teleport() && !pc.isLogoutStarted())
            SC_PacketBox.send(pc, SC_PacketBox.유저빽스탭, pc);
    }

    public void Attack(int targetId, int x, int y) {
        Attack(targetId, x, y, false);
    }

    public void Attack(int targetId, int x, int y, boolean auto) {
        SubmitEntry(ACTION_ATTACK, targetId, x, y, 0, 0L, 0D, null, null,
                auto ? FLAG_AUTO_ATTACK : 0);
    }

    /**
     * Combat execution now crosses the world-level attack boundary first.
     * The underlying target onAction semantics are still preserved by CWorld.attack().
     */
    void DoAttack(L1PcInstance attacker, L1Character target) {
        CWorld.getInstance().attack(attacker, target);
    }

    public void MoveToTarget(int targetId, boolean forceAttack) {
        SubmitEntry(ACTION_MOVE_TO_TARGET, targetId, 0, 0, 0, 0L, 0D, null, null,
                forceAttack ? FLAG_FORCE_ATTACK : 0);
    }

    public void Skill(int skillId, int targetId, int targetX, int targetY, String message) {
        final L1PcInstance pc = actor;
        if (pc == null || pc.get_teleport()) return;
        final int teleportEpoch = pc.teleportTimerEpoch();
        final var map = pc.getMap();
        if (map == null || pc.get_teleport() || pc.teleportTimerEpoch() != teleportEpoch) return;
        SubmitEntry(ACTION_SKILL, skillId, targetId, targetX, targetY,
                teleportEpoch, 0D, map, message, 0);
    }

    public void GetItem(int x, int y, int objectId, long amount) {
        SubmitEntry(ACTION_GET_ITEM, x, y, objectId, 0, amount, 0D, null, null, 0);
    }

    public void GeneralWand(
            L1ItemInstance item,
            int spriteId,
            double damageRevision,
            int targetId,
            int targetX,
            int targetY) {
    	
        if (actor == null || item == null) {
            return;
        }

        SubmitEntry(ACTION_GENERAL,
                targetId, targetX, targetY, spriteId,
                0L, damageRevision, item, null,
                CGeneralAction.TYPE_WAND);
    }

    /**
     * 현재 action이 없으면 즉시 first action으로 올리고,
     * 있으면 pending 최신 1개 슬롯에 넣는다.
     *
     * auto attack / attack wait는 수동 입력이 들어오면 즉시 양보한다.
     */
    private void Submit(
            byte type,
            int a0,
            int a1,
            int a2,
            int a3,
            long l0,
            double d0,
            Object o0,
            String s0,
            int flags) {

        final L1PcInstance pc = actor;
        if (pc == null) return;
        if (type == ACTION_MOVE && (pc.get_teleport() || pc.teleportTimerEpoch() != a3
                || pc.getMapId() != flags)) return;
        // An open store occupies the actor, including ground-item pickup.
        if (pc.isPrivateShop() && switch (type) {
            case ACTION_MOVE, ACTION_MOVE_TO_TARGET, ACTION_MOVE_TO_TARGET_WAIT,
                    ACTION_ATTACK, ACTION_ATTACK_WAIT, ACTION_SKILL, ACTION_GET_ITEM -> true;
            case ACTION_GENERAL -> flags == CGeneralAction.TYPE_WAND;
            default -> false;
        }) {
            if (type == ACTION_MOVE && !pc.get_teleport())
                SC_PacketBox.send(pc, SC_PacketBox.유저빽스탭, pc);
            return;
        }

        // Validate wand usage only inside the serialized action executor.
        if (type == ACTION_GENERAL && flags == CGeneralAction.TYPE_WAND
                && (currentType == ACTION_ATTACK
                        || currentType == ACTION_ATTACK_WAIT
                        || pendingType == ACTION_ATTACK
                        || pendingType == ACTION_ATTACK_WAIT)) {
            return;
        }

        if (currentType == ACTION_NONE) {
            if (type != ACTION_SKILL && resumeAutoTargetId != 0) {
                ClearAutoResume();
            }
            SetCurrent(type, a0, a1, a2, a3, l0, d0, o0, s0, flags);
            DoFirstAction();
            return;
        }

        if (isInterruptibleAutoCurrent(type, flags)) {
            if (type == ACTION_SKILL
                    && (pendingType == ACTION_NONE
                            || (pendingType == ACTION_ATTACK
                                    && (pflags & FLAG_AUTO_ATTACK) != 0))) {
                if (pendingType == ACTION_ATTACK) {
                    resumeAutoTargetId = p0;
                    resumeAutoX = p1;
                    resumeAutoY = p2;
                } else {
                    resumeAutoTargetId = c0;
                    resumeAutoX = c1;
                    resumeAutoY = c2;
                }
            } else {
                ClearAutoResume();
            }

            EndCurrent(false, false);
            ClearPending();
            SetCurrent(type, a0, a1, a2, a3, l0, d0, o0, s0, flags);
            DoFirstAction();
            return;
        }

        if (type == ACTION_ATTACK
                && (flags & FLAG_AUTO_ATTACK) != 0
                && resumeAutoTargetId > 0
                && currentType == ACTION_SKILL) {
            resumeAutoTargetId = a0;
            resumeAutoX = a1;
            resumeAutoY = a2;
            return;
        }

        if (type != ACTION_SKILL && resumeAutoTargetId != 0) {
            ClearAutoResume();
        }
        SetPending(type, a0, a1, a2, a3, l0, d0, o0, s0, flags);
    }

    /** Runs only after a store start published on this character's serializer. */
    void OnPrivateStoreOpened() {
        stopActions();
    }

    private void stopActions() {
        ClearAutoResume();
        ClearPending();
        if (currentType != ACTION_NONE) EndCurrent(false, false);
    }

    /** The teleport may hold the actor monitor while an in-flight walk needs it. */
    public void ResetAfterTeleport() {
        final int epoch = actorEpoch;
        final L1PcInstance pc = actor;
        if (pc == null || (epoch & 1) != 0 || actorEpoch != epoch) return;
        executeOrPublish(EXEC_TELEPORT_RESET, 0, 0, 0, 0, 0,
                0L, 0L, 0, null, null, pc.getSessionStamp(), epoch);
    }

    private void ClearAutoResume() {
        resumeAutoTargetId = 0;
        resumeAutoX = 0;
        resumeAutoY = 0;
    }

    private boolean isInterruptibleAutoCurrent(byte incomingType, int incomingFlags) {
        // A manual tile input takes over an automatic server chase/wait.
        // Keeping it in the replaceable pending slot would lose its origin.
        if (incomingType == ACTION_MOVE && (currentType == ACTION_MOVE_TO_TARGET
                || currentType == ACTION_MOVE_TO_TARGET_WAIT)) return true;
        if (currentType != ACTION_ATTACK && currentType != ACTION_ATTACK_WAIT) {
            return false;
        }

        if ((cflags & FLAG_AUTO_ATTACK) == 0) {
            return false;
        }

        // 새 auto attack target은 pending으로 순서 보존.
        return incomingType != ACTION_ATTACK
                || (incomingFlags & FLAG_AUTO_ATTACK) == 0;
    }

    // ---------------------------------------------------------------------
    //  controller flow
    // ---------------------------------------------------------------------

    public void DoFirstAction() {
        if (currentType == ACTION_NONE) {
            DoPendingAction(0);
            return;
        }

        final byte type = currentType;
        final CNewAction action = actionOf(type);
        if (action == null) {
            EndCurrent(false, true);
            return;
        }

        timerArmed = false;

        final boolean started;
        try {
            started = action.OnStart();
        } catch (Throwable t) {
            t.printStackTrace();
            EndCurrent(false, true);
            return;
        }

        if (currentType != type) {
            return;
        }

        if (!started) {
            EndCurrent(false, true);
            return;
        }

        if (!timerArmed) {
            EndCurrent(true, true);
        }
    }

    public void DoPendingAction(int nRecursiveCount) {
        if (currentType != ACTION_NONE) {
            return;
        }

        if (pendingType == ACTION_NONE) {
            final int targetId = resumeAutoTargetId;
            if (targetId > 0) {
                final int x = resumeAutoX;
                final int y = resumeAutoY;
                ClearAutoResume();

                final L1PcInstance pc = actor;
                if (pc != null
                        && !pc.isDead()
                        && !pc.isGhost()
                        && pc.getNetConnection() != null
                        && pc.getNetConnection().isConnected()) {
                    SetCurrent(ACTION_ATTACK, targetId, x, y, 0,
                            0L, 0D, null, null, FLAG_AUTO_ATTACK);
                    DoFirstAction();
                }
            }
            return;
        }

        if (nRecursiveCount >= MAX_PENDING_RECURSION) {
            ClearPending();
            return;
        }

        PromotePending();

        final byte type = currentType;
        final CNewAction action = actionOf(type);
        if (action == null) {
            ClearCurrent();
            DoPendingAction(nRecursiveCount + 1);
            return;
        }

        timerArmed = false;

        boolean started = false;
        try {
            started = action.OnStart();
        } catch (Throwable t) {
            t.printStackTrace();
        }

        if (currentType != type) {
            return;
        }

        if (!started) {
            EndCurrent(false, false);
            DoPendingAction(nRecursiveCount + 1);
            return;
        }

        if (!timerArmed) {
            EndCurrent(true, false);
            DoPendingAction(nRecursiveCount + 1);
        }
    }

    public void TimerExpired(int id, int generation) {
        if (id != TIMER_ACTION || generation != timerGeneration) {
            return;
        }
        AsyncTimerExpired(id, generation);
    }

    public void AsyncTimerExpired(int id, int generation) {
        if (id != TIMER_ACTION || generation != timerGeneration) {
            return;
        }

        if (currentType == ACTION_NONE) {
            timerArmed = false;
            return;
        }

        timerArmed = false;

        final byte type = currentType;
        final CNewAction action = actionOf(type);
        if (action == null) {
            EndCurrent(false, true);
            return;
        }

        final boolean finished;
        try {
            finished = action.OnTick(System.currentTimeMillis());
        } catch (Throwable t) {
            t.printStackTrace();
            EndCurrent(false, true);
            return;
        }

        if (currentType != type) {
            return;
        }

        if (finished) {
            EndCurrent(true, true);
            return;
        }

        if (!timerArmed && currentType != ACTION_NONE) {
            AddTimer(1);
        }
    }

    public void AddTimer(int nTickCount) {
        if (currentType == ACTION_NONE || actor == null) {
            return;
        }

        final int ticks = Math.max(1, nTickCount);
        final long delayMs = Math.max(MIN_ACTION_TIMER_MS,
                (long) ticks * ACTION_TICK_MS);
        final int generation = ++timerGeneration;

        timerArmed = CIOThreadCallback.getInstance().scheduleActionTimer(
                this, TIMER_ACTION, generation, delayMs);
        if (!timerArmed && currentType != ACTION_NONE) {
            // A failed admission cannot leave the action indefinitely armed.
            EndCurrent(false, true);
        }
    }

    public int millisToTicks(long delayMs) {
        if (delayMs <= 0L) {
            return 1;
        }
        return (int) Math.max(1L,
                (delayMs + ACTION_TICK_MS - 1L) / ACTION_TICK_MS);
    }

    public void Reset() {
        final L1PcInstance pc = actor;
        if (pc != null) {
            // Controller reset belongs to the controller serializer, not
            // the unrelated CIO timer owner's game-command queue.
            final int epoch = actorEpoch;
            if ((epoch & 1) == 0 && actorEpoch == epoch) {
                executeOrPublish(EXEC_RESET, 0, 0, 0, 0, 0,
                        0L, 0L, 0, null, null, pc.getSessionStamp(), epoch);
            }
            return;
        }
        // Null-actor cleanup must also enter the controller sequencer.
        // A direct reset here would race an in-flight action or timer.
        // The epoch prevents this reset from clearing a subsequently bound actor.
        final int epoch = actorEpoch;
        if ((epoch & 1) == 0 && actorEpoch == epoch) {
            executeOrPublish(EXEC_RESET, 0, 0, 0, 0, 0,
                    0L, 0L, 0, null, null, 0, epoch);
        }
    }

    /** Runs only on the controller serializer; stale action timers are invalidated by EndCurrent. */
    private void stopPssAutoDirect() {
        // A skill can park an auto-attack in the resume slot. Clear it first.
        ClearAutoResume();
        if ((pendingType == ACTION_ATTACK && (pflags & FLAG_AUTO_ATTACK) != 0)
                || ((pendingType == ACTION_MOVE_TO_TARGET
                        || pendingType == ACTION_MOVE_TO_TARGET_WAIT)
                        && (pflags & FLAG_FORCE_ATTACK) != 0)) {
            ClearPending();
        }
        if (((currentType == ACTION_ATTACK || currentType == ACTION_ATTACK_WAIT)
                    && (cflags & FLAG_AUTO_ATTACK) != 0)
                || ((currentType == ACTION_MOVE_TO_TARGET
                        || currentType == ACTION_MOVE_TO_TARGET_WAIT)
                        && (cflags & FLAG_FORCE_ATTACK) != 0)) {
            EndCurrent(false, true);
        }
    }

    private void resetDirect(boolean clearItemReuse) {
        ++timerGeneration;
        timerArmed = false;
        final L1PcInstance pc = actor;
        // A landing ends pending actions, but the item group deadline survives
        // normal, forced and overflow teleports. Full controller resets keep their old policy.
        if (clearItemReuse && pc != null) pc.getSharedReuseDelaysOfItems().RemoveReuseDelayAll();
        ClearAutoResume();

        final CNewAction current = actionOf(currentType);
        if (current != null) {
            try {
                current.OnEnd(false);
            } catch (Throwable ignored) {
            }
        }

        ClearCurrent();
        ClearPending();
    }

    // ---------------------------------------------------------------------
    // Action transitions used by C*Action
    // ---------------------------------------------------------------------

    void EnterAttackWait(int delayTicks) {
        if (currentType != ACTION_ATTACK) {
            return;
        }

        ++timerGeneration;
        timerArmed = false;
        currentType = ACTION_ATTACK_WAIT;
        c3 = Math.max(1, delayTicks);
        DoFirstAction();
    }

    void ResumeAttackFromWait() {
        if (currentType != ACTION_ATTACK_WAIT) {
            return;
        }

        ++timerGeneration;
        timerArmed = false;
        currentType = ACTION_ATTACK;
        c3 = 0;
        DoFirstAction();
    }

    void EnterMoveToTargetWait(int delayTicks) {
        if (currentType != ACTION_MOVE_TO_TARGET) {
            return;
        }
        ++timerGeneration;
        timerArmed = false;
        currentType = ACTION_MOVE_TO_TARGET_WAIT;
        c3 = Math.max(1, delayTicks);
        DoFirstAction();
    }

    void ResumeMoveToTargetFromWait() {
        if (currentType != ACTION_MOVE_TO_TARGET_WAIT) {
            return;
        }
        ++timerGeneration;
        timerArmed = false;
        currentType = ACTION_MOVE_TO_TARGET;
        c3 = 0;
        DoFirstAction();
    }

    private void EndCurrent(boolean finishedWell, boolean runPending) {
        final byte oldType = currentType;
        final CNewAction action = actionOf(oldType);

        ++timerGeneration;
        timerArmed = false;

        if (action != null) {
            try {
                action.OnEnd(finishedWell);
            } catch (Throwable t) {
                t.printStackTrace();
            }
        }

        // OnEnd가 다른 current를 직접 세팅했다면 덮지 않는다.
        if (currentType == oldType) {
            ClearCurrent();
        }

        if (runPending && currentType == ACTION_NONE) {
            DoPendingAction(0);
        }
    }

    private CNewAction actionOf(byte type) {
        switch (type) {
        case ACTION_MOVE:
            return moveAction;
        case ACTION_ATTACK:
            return attackAction;
        case ACTION_ATTACK_WAIT:
            return attackWaitAction;
        case ACTION_MOVE_TO_TARGET:
            return moveToTargetAction;
        case ACTION_MOVE_TO_TARGET_WAIT:
            return moveToTargetWaitAction;
        case ACTION_SKILL:
            return skillAction;
        case ACTION_GET_ITEM:
            return getItemAction;
        case ACTION_GENERAL:
            return generalAction;
        default:
            return null;
        }
    }

    private void SetCurrent(
            byte type,
            int a0, int a1, int a2, int a3,
            long l0, double d0, Object o0, String s0, int flags) {

        ++timerGeneration;
        timerArmed = false;

        currentType = type;
        c0 = a0;
        c1 = a1;
        c2 = a2;
        c3 = a3;
        cl0 = l0;
        cd0 = d0;
        co0 = o0;
        cs0 = s0;
        cflags = flags;
    }

    private void SetPending(
            byte type,
            int a0, int a1, int a2, int a3,
            long l0, double d0, Object o0, String s0, int flags) {

        pendingType = type;
        p0 = a0;
        p1 = a1;
        p2 = a2;
        p3 = a3;
        pl0 = l0;
        pd0 = d0;
        po0 = o0;
        ps0 = s0;
        pflags = flags;
    }

    private void PromotePending() {
        currentType = pendingType;
        c0 = p0;
        c1 = p1;
        c2 = p2;
        c3 = p3;
        cl0 = pl0;
        cd0 = pd0;
        co0 = po0;
        cs0 = ps0;
        cflags = pflags;
        ClearPending();
    }

    private void ClearCurrent() {
        currentType = ACTION_NONE;
        c0 = c1 = c2 = c3 = 0;
        cl0 = 0L;
        cd0 = 0D;
        co0 = null;
        cs0 = null;
        cflags = 0;
    }

    private void ClearPending() {
        pendingType = ACTION_NONE;
        p0 = p1 = p2 = p3 = 0;
        pl0 = 0L;
        pd0 = 0D;
        po0 = null;
        ps0 = null;
        pflags = 0;
    }

    // ---------------------------------------------------------------------
    // Current payload accessors. Action package only.
    // ---------------------------------------------------------------------

    int i0() { return c0; }
    int i1() { return c1; }
    int i2() { return c2; }
    int i3() { return c3; }
    long l0() { return cl0; }
    double d0() { return cd0; }
    Object o0() { return co0; }
    String s0() { return cs0; }
    int flags() { return cflags; }

    boolean isAutoAttack() {
        return (cflags & FLAG_AUTO_ATTACK) != 0;
    }

    boolean isForceAttack() {
        return (cflags & FLAG_FORCE_ATTACK) != 0;
    }

    long MoveStepDirect(int sx, int sy, int heading, long nowMs) {
        return moveAction.moveStep(actor, sx, sy, heading, nowMs, System.nanoTime(), false);
    }
}

