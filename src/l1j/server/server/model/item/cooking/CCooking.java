package l1j.server.server.model.item.cooking;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

public class CCooking {

	private CCooking() {}

    public static void useCookingItem(User pc, CItem item) {
        CookingUseService.useCookingItem(pc, item);
    }

    public static void eatCooking(User pc, int cookingId, int timeSec) {
        CookingUseService.startCookingSkill(pc, cookingId, timeSec);
    }
}