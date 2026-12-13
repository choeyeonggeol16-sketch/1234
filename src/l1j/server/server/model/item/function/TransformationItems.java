// 물약과 주문서 등 변신 수단별 효과를 적용한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;

public final class TransformationItems {
    private TransformationItems() {}
	public static boolean usePolyScroll(User pc, int item_id, String s) {
		return PolymorphScrollEffects.usePolyScroll(pc, item_id, s);
	}

	public static void usePolyPotion(User pc, int itemId) {
		PolymorphPotionEffects.usePolyPotion(pc, itemId);
	}

	public static void useLevelPolyScroll(User pc, int itemId) {
		LevelPolymorphScrollEffects.useLevelPolyScroll(pc, itemId);
	}

	public static void polyAction(User attacker, CCreature cha, int itemId, String s) {
		TargetPolymorphEffects.polyAction(attacker, cha, itemId, s);
	}

}
