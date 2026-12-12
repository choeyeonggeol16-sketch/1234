package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.item.doll.DollPotentialEffects;
import l1j.server.server.model.item.doll.DollRegistry;

/** Resolves the strongest configured regeneration from type and potential. */
final class DollTickBonuses {
    private DollTickBonuses() {}

    public static int calcMpTick(CMagicDoll doll) {
        if (doll == null) return 0;
        final DollRegistry.Profile profile = doll.getDollTemplate().getProfile();
        return Math.max(profile == null ? 0 : profile.mpTick(), DollPotentialEffects.mpTick(doll.getDollLevel()));
    }

    public static int calcHpTick(CMagicDoll doll) {
        if (doll == null) return 0;
        final DollRegistry.Profile profile = doll.getDollTemplate().getProfile();
        return Math.max(profile == null ? 0 : profile.hpTick(), DollPotentialEffects.hpTick(doll.getDollLevel()));
    }
}
