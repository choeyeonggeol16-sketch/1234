// 마법을 차단할 때 대상의 카운터 매직을 소모한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_OnlyEffect;

public enum CounterMagicService {
    INSTANCE;

    private static final int BREAK_EFFECT = 10702;

    public boolean consumeIfPresent(boolean enabled, CCreature target) {
        return consumeIfPresent(enabled, target, null);
    }

    public boolean consumeIfPresent(boolean enabled, CCreature target, CCreature stackingCaster) {
        if (!enabled || target == null) return false;
        final User victim = stackingCaster != null && stackingCaster != target
                && target instanceof User pc && stackingCaster.getMap() == pc.getMap() ? pc : null;
        final long victimLife = victim == null ? 0L : User.focusWaveLifeOf(victim);
        final int victimSession = victim == null ? 0 : victim.getSessionStamp();
        if (!target.claimCounterMagicWard()) return false;
        if (victim != null) victim.getCreatureController().OnCounteredSpell(stackingCaster, victimLife, victimSession);

        final int id = target.getId();
        SC_OnlyEffect.send(target, id, BREAK_EFFECT);
        SC_OnlyEffect.broadcastFast(target, id, BREAK_EFFECT);
        return true;
    }
}
