// 무기 피해 계산에 필요한 소형 대상 여부를 판별한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;

public final class TargetSizeHelper {

    private TargetSizeHelper() {}

    public static boolean isSmall(final boolean pvp, final CCreature target) {
        if (pvp || target == null) return true;
        if (!(target instanceof CNPC)) return true;

        final CNPC npc = (CNPC) target;
        final String sz = (npc.getNpcTemplate() != null) ? npc.getNpcTemplate().get_size() : null;
        return (sz == null) || !sz.trim().equalsIgnoreCase("large");
    }
}
