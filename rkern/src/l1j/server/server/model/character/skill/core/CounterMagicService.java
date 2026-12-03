
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.network.core.sc.packet.SC_OnlyEffect;

public enum CounterMagicService {
    INSTANCE;

    private static final int BREAK_EFFECT = 10702;

    public boolean consumeIfPresent(boolean enabled, L1Character target) {
        return consumeIfPresent(enabled, target, null);
    }

    public boolean consumeIfPresent(boolean enabled, L1Character target, L1Character stackingCaster) {
        if (!enabled || target == null) return false;
        final L1PcInstance victim = stackingCaster != null && stackingCaster != target
                && target instanceof L1PcInstance pc && stackingCaster.getMap() == pc.getMap() ? pc : null;
        final long victimLife = victim == null ? 0L : L1PcInstance.focusWaveLifeOf(victim);
        final int victimSession = victim == null ? 0 : victim.getSessionStamp();
        if (!target.claimCounterMagicWard()) return false;
        if (victim != null) victim.getCreatureController().OnCounteredSpell(stackingCaster, victimLife, victimSession);

        final int id = target.getId();
        SC_OnlyEffect.send(target, id, BREAK_EFFECT);
        SC_OnlyEffect.broadcastFast(target, id, BREAK_EFFECT);
        return true;
    }
}
