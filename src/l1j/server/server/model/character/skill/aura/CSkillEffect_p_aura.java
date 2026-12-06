package l1j.server.server.model.character.skill.aura;

import java.util.List;

import l1j.server.server.model.CParty;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CIOThreadCallback.WheelTask;

/** A caster's current aura generation. Its identity is also the existing CIO wheel task. */
public final class CSkillEffect_p_aura implements WheelTask {
    private static final int RANGE = 18;
    private static final long PULSE_MS = 2000;
    private static final long OWNER_RETRY_MS = 50;

    private final L1PcInstance caster;
    private final CUserSocket session;
    private final int sessionStamp;
    private final CParty party;
    private final Object membership;
    private volatile boolean armed;

    private CSkillEffect_p_aura(L1PcInstance caster, CUserSocket session, CParty party, Object membership) {
        this.caster = caster;
        this.session = session;
        this.sessionStamp = caster.getSessionStamp();
        this.party = party;
        this.membership = membership;
    }

    /** Existing user heartbeat discovers eligibility and reconciles effects on this player only. */
    public static void AuraSkillBySkill(L1PcInstance pc) {
        final CParty party = pc.getParty();
        CSkillEffect_p_aura active = pc.getActiveAura();
        final CSkillEffect_p_aura received = pc.getReceivedAura();
        if (active == null && received == null && (party == null || !canCast(pc))) return;
        final CUserSocket socket = pc.getNetConnection();
        if (socket == null) return;
        if (!isOnOwner(socket)) {
            postToOwner(pc, socket, new Recheck(pc, socket, pc.getSessionStamp()));
            return;
        }
        if (active != null && !active.isCurrentCaster()) {
            active.PumpEnd();
            active = null;
        }
        if (active != null) {
            if (!active.armed) active.arm(PULSE_MS);
        } else if (party != null && canCast(pc)) {
            final Object membership = party.GetAuraMembership(pc);
            if (membership != null && isReady(pc, socket)) PumpStart(pc, socket, party, membership);
        }

        final CSkillEffect_p_aura current = pc.getReceivedAura();
        if (current != null && (!pc.hasSkillEffect(L1SkillId.BRAVE_AVATAR_1ST) || !current.canAffect(pc))) {
            CSkillInfo.ActivateAuraSkill(pc, findSource(pc, pc.getParty()));
        }
    }

    private static boolean canCast(L1PcInstance pc) {
        return !pc.isDead() && pc.isCrown() && pc.HaveSkill(L1SkillId.BRAVE_AVATAR);
    }

    private static boolean isReady(L1PcInstance pc, CUserSocket session) {
        return session != null && session.getActiveChar() == pc && session.ownsReadyGameSession();
    }

    private static boolean isOnOwner(CUserSocket session) {
        return CIOThreadCallback.currentShardIndex() == session.affinityShard();
    }

    private static void postToOwner(L1PcInstance pc, CUserSocket session, WheelTask task) {
        final var cio = CIOThreadCallback.getInstance();
        // A controller FIFO may drain on the producer. Enter through the target's
        // existing wheel first for cross-shard delivery.
        if (isOnOwner(session)) cio.postCharacterEffectOnOwner(pc, task);
        else cio.schedulePartyAura(pc, task, 1);
    }

    private boolean isCurrentCaster() {
        return !isCancelled() && canCast(caster) && isReady(caster, session)
                && party.GetAuraMembership(caster) == membership;
    }

    private boolean isInRange(L1PcInstance target) {
        final var map = caster.getMap();
        return target.getParty() == party && !target.isDead() && map != null && target.getMap() == map
                && Math.abs(target.getX() - caster.getX()) <= RANGE
                && Math.abs(target.getY() - caster.getY()) <= RANGE;
    }

    private boolean canAffect(L1PcInstance target) {
        return isInRange(target) && isReady(target, target.getNetConnection()) && isCurrentCaster();
    }

    private static void PumpStart(L1PcInstance pc, CUserSocket socket, CParty party, Object membership) {
        final CSkillEffect_p_aura aura = new CSkillEffect_p_aura(pc, socket, party, membership);
        pc.setActiveAuraFromOwner(aura);
        aura.arm(1);
    }

    /** One roster pass per active caster. Already affected players need no owner message. */
    private void Pump() {
        final List<L1PcInstance> members = party.getList();
        for (int i = 0, count = members.size(); i < count; i++) {
            final L1PcInstance target = members.get(i);
            if (!isInRange(target)) continue;
            final CSkillEffect_p_aura current = target.getReceivedAura();
            if (current == this || (current != null && current.canAffect(target))) continue;
            final Object targetMembership = party.GetAuraMembership(target);
            final CUserSocket targetSession = target.getNetConnection();
            if (targetMembership == null || !isReady(target, targetSession)) continue;
            if (target == caster) publishTo(target);
            else postToOwner(target, targetSession,
                    new Apply(this, target, targetSession, target.getSessionStamp(), targetMembership));
        }
    }

    private void publishTo(L1PcInstance target) {
        final CSkillEffect_p_aura current = target.getReceivedAura();
        if ((current == null || !current.canAffect(target)) && canAffect(target))
            CSkillInfo.ActivateAuraSkill(target, this);
    }

    /** The roster remains the source of truth when the previous caster leaves range or the party. */
    private static CSkillEffect_p_aura findSource(L1PcInstance target, CParty party) {
        if (party == null || target.isDead() || party.GetAuraMembership(target) == null) return null;
        final List<L1PcInstance> members = party.getList();
        for (int i = 0, count = members.size(); i < count; i++) {
            final CSkillEffect_p_aura source = members.get(i).getActiveAura();
            if (source != null && source.canAffect(target)) return source;
        }
        return null;
    }

    private void PumpEnd() {
        if (caster.getActiveAura() == this) caster.setActiveAuraFromOwner(null);
    }

    public static void OnPartyLeft(L1PcInstance target) {
        if (target.getActiveAura() == null && target.getReceivedAura() == null) return;
        final CUserSocket socket = target.getNetConnection();
        if (isReady(target, socket)) postToOwner(target, socket,
                new Recheck(target, socket, target.getSessionStamp()));
    }

    private void arm(long delayMs) {
        armed = CIOThreadCallback.getInstance().schedulePartyAura(caster, this, delayMs);
    }

    @Override public boolean isCancelled() {
        return caster.getSessionStamp() != sessionStamp || caster.getNetConnection() != session
                || caster.getActiveAura() != this;
    }

    @Override public void run() {
        if (!isCancelled() && !CIOThreadCallback.getInstance().postCharacterEffectOnOwner(caster, this))
            arm(OWNER_RETRY_MS);
    }

    @Override public void runOnController(L1PcInstance target) {
        if (target != caster || isCancelled()) return;
        if (!isOnOwner(session)) {
            arm(OWNER_RETRY_MS);
            return;
        }
        if (!isCurrentCaster()) {
            PumpEnd();
            return;
        }
        try {
            Pump();
        } finally {
            if (!isCancelled()) arm(PULSE_MS);
        }
    }

    private record Apply(CSkillEffect_p_aura source, L1PcInstance target, CUserSocket session,
            int stamp, Object membership) implements WheelTask {
        @Override public boolean isCancelled() {
            return source.isCancelled() || target.getSessionStamp() != stamp || target.getNetConnection() != session;
        }

        @Override public void run() {
            if (!isCancelled()) postToOwner(target, session, this);
        }

        @Override public void runOnController(L1PcInstance pc) {
            if (pc != target || isCancelled() || source.party.GetAuraMembership(target) != membership) return;
            if (isOnOwner(session)) source.publishTo(target);
            else postToOwner(target, session, this);
        }
    }

    private record Recheck(L1PcInstance target, CUserSocket session, int stamp) implements WheelTask {
        @Override public boolean isCancelled() {
            return target.getSessionStamp() != stamp || target.getNetConnection() != session;
        }
        @Override public void run() { if (!isCancelled()) postToOwner(target, session, this); }
        @Override public void runOnController(L1PcInstance pc) {
            if (pc == target && !isCancelled()) AuraSkillBySkill(target);
        }
    }
}
