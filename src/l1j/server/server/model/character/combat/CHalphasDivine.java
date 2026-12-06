package l1j.server.server.model.character.combat;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Definition;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.storage.CHalphasDivineReuse;

/** Halphas's character-owned reuse deadline and transient PvP defense. */
public final class CHalphasDivine {
    private static final Logger LOG = Logger.getLogger(CHalphasDivine.class.getName());
    private static final long RETRY_INTERVAL_MS = 5_000L;
    private volatile long deadline;
    private long retryAfter;
    private long defenseEndNanos;
    private volatile int defense;

    public CHalphasDivine(long deadline) {
        this.deadline = deadline;
    }

    public boolean isReady(long now) {
        return now >= deadline && now >= retryAfter;
    }

    public int remainingSeconds(long now) {
        final long until = deadline;
        if (until == CHalphasDivineReuse.UNAVAILABLE_DEADLINE || until <= now) return 0;
        final long remaining = until - now;
        return (int) Math.min(Integer.MAX_VALUE, (remaining - 1L) / 1_000L + 1L);
    }

    public boolean isAvailable() {
        return deadline != CHalphasDivineReuse.UNAVAILABLE_DEADLINE;
    }

    public long claim(int ownerId, long now, long reuseMillis) {
        final long saved = CHalphasDivineReuse.claim(ownerId, now, reuseMillis);
        if (saved > 0) {
            deadline = saved;
            return saved;
        }
        if (saved < -1L) deadline = -saved;
        else retryAfter = System.currentTimeMillis() + RETRY_INTERVAL_MS;
        return 0L;
    }

    public void releaseUnused(int ownerId, long saved) {
        if (CHalphasDivineReuse.release(ownerId, saved)) deadline = 0L;
    }

    public int pvpDefense() {
        final int reduction = defense;
        return reduction != 0 && System.nanoTime() - defenseEndNanos < 0L ? reduction : 0;
    }

    public void clearPvpDefense() {
        defense = 0;
    }

    public void startPvpDefense(Definition trigger, int enchant) {
        final var divine = trigger.divine();
        defenseEndNanos = System.nanoTime() + divine.durationMillis() * 1_000_000L;
        defense = divine.pvpReduction(enchant);
    }

    public void publishActivation(L1PcInstance owner, Definition trigger) {
        final int reduction = pvpDefense();
        if (reduction == 0) return;
        final var divine = trigger.divine();
        try {
            owner.setSkillEffect(L1SkillId.할파스의신의PVP, (int) divine.durationMillis());
            owner.refreshHalphasDivineIcon();
            SC_PacketBox.send(owner, SC_PacketBox.GREEN_MESSAGE,
                    "\\f3할파스의 신의: PVP 대미지 감소 +" + reduction
                            + " (" + divine.durationMillis() / 1000L + "초)");
            sendSound(owner, trigger.effectId());
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Halphas Divine notification failed for " + owner.getId(), failure);
        }
    }

    private static void sendSound(L1PcInstance owner, int effectId) {
        if (effectId <= 0) return;
        final var party = owner.getParty();
        if (party == null) {
            SC_SkillSound.send(owner, owner.getId(), effectId);
            return;
        }
        final var shared = new CAsyncSendConstBuffer(SC_SkillSound.nativeWriter(owner.getId(), effectId),
                Integer.MIN_VALUE, Integer.MAX_VALUE);
        try {
            boolean sentToOwner = false;
            for (L1PcInstance member : party.getMembers()) {
                CSharedBroadcast.sendRecipientBestEffort(shared, member);
                sentToOwner |= member == owner;
            }
            if (!sentToOwner) CSharedBroadcast.sendRecipientBestEffort(shared, owner);
        } finally {
            CSharedBroadcast.closeOptional(shared);
        }
    }
}
