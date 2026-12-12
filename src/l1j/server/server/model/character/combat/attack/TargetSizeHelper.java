package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;

public final class TargetSizeHelper {

    private TargetSizeHelper() {}

    /**
     * 타겟이 SMALL인지 판정.
     * - PVP(PC 대상)면 무조건 SMALL
     * - NPC면 템플릿 size가 "large"면 LARGE, 그 외(unknown/null 포함)는 SMALL
     */
    public static boolean isSmall(final boolean pvp, final CCreature target) {
        if (pvp || target == null) return true;
        if (!(target instanceof CNPC)) return true;

        final CNPC npc = (CNPC) target;
        final String sz = (npc.getNpcTemplate() != null) ? npc.getNpcTemplate().get_size() : null;
        return (sz == null) || !sz.trim().equalsIgnoreCase("large");
    }
}
