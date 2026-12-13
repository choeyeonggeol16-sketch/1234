// 아이템으로 매직 실드와 광역 기절 등 전투 효과를 발동한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;

public final class CombatSkillItemEffects {
    private CombatSkillItemEffects() {}
	public static void 매직실드(User pc) {
        MagicShieldItemEffect.매직실드(pc);
    }

    public static void 군주광역스턴(User pc) {
        CrownAreaStunItemEffect.군주광역스턴(pc);
    }

	public static void 비전텔레포트(User pc, int spellsc_x, int spellsc_y ) {
        VisionTeleportItemEffect.비전텔레포트(pc, spellsc_x, spellsc_y);
    }
}
