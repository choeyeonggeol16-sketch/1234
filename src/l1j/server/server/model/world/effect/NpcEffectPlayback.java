// 주변 캐릭터에게 지정한 횟수와 간격으로 몬스터의 동작이나 효과음을 전송한다.
package l1j.server.server.model.world.effect;

import java.util.function.ObjIntConsumer;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.network.core.sc.packet.SC_DoActionGFX;
import l1j.server.server.model.network.core.sc.packet.SC_Sound;
import l1j.server.server.model.network.thread.CIOThreadCallback;

final class NpcEffectPlayback implements CIOThreadCallback.WheelTask {
    private static final Logger LOG = Logger.getLogger(NpcEffectPlayback.class.getName());

    private volatile CNPC npc;
    private int remaining;
    private final int effectId;
    private final long delayMs;
    private final ObjIntConsumer<CNPC> broadcast;

    private NpcEffectPlayback(CNPC npc, int effectId, int count, long delayMs,
            ObjIntConsumer<CNPC> broadcast) {
        this.npc = npc;
        this.effectId = effectId;
        remaining = count;
        this.delayMs = Math.max(0L, delayMs);
        this.broadcast = broadcast;
    }

    static void action(CNPC npc, int actionId, int count, long delayMs) {
        if (npc != null && count > 0) {
            new NpcEffectPlayback(npc, actionId, count, delayMs, SC_DoActionGFX::broadcast).submit();
        }
    }

    static void sound(CNPC npc, int soundId, int count, long delayMs) {
        if (npc != null && count > 0) {
            new NpcEffectPlayback(npc, soundId, count, delayMs, SC_Sound::broadcast).submit();
        }
    }

    private void submit() {
        if (!CIOThreadCallback.getInstance().postCharacterEffectOnOwner(npc, this)) {
            npc = null;
        }
    }

    @Override public void run() { submit(); }

    @Override public boolean isCancelled() {
        final CNPC actor = npc;
        return actor == null || actor.isDestroyed();
    }

    @Override public void runOnNpc(CNPC actor) {
        if (actor != npc || isCancelled()) return;
        try {
            broadcast.accept(actor, effectId);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "NPC repeated effect failed", failure);
        }
        if (--remaining > 0 && CIOThreadCallback.getInstance()
                .scheduleCharacterEffectTick(actor, this, delayMs)) return;
        npc = null;
    }
}
