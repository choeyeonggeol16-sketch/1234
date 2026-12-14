// 마법인형이 주기적으로 회복하는 체력과 마나를 계산한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.item.doll.DollRegistry;

final class DollTickBonuses {
    private DollTickBonuses() {}

    public static int calcMpTick(CMagicDoll doll) {
        if (doll == null) return 0;
        final DollRegistry.Profile profile = doll.getDollTemplate().getProfile();
        return profile == null ? 0 : profile.mpTick();
    }

    public static int calcHpTick(CMagicDoll doll) {
        if (doll == null) return 0;
        final DollRegistry.Profile profile = doll.getDollTemplate().getProfile();
        return profile == null ? 0 : profile.hpTick();
    }
}
