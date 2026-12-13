// 요리 섭취와 가구 설치 요청을 각각 처리한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.FurniturePlacementItems.useFurnitureItem;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.cooking.CCooking;
import l1j.server.server.model.network.core.connection.CUserSocket;

final class CookingAndFurnitureItems {
    private CookingAndFurnitureItems() {}

    static ItemActionResult cooking(ItemActionContext use) {
        User pc = use.player();
        CUserSocket client = use.client();
        CItem item = use.item();
        int itemId = use.itemId();
        int itemObjectId = use.itemObjectId();
        int skillId = use.skillId();
        int spellTargetId = use.spellTargetId();
        int spellTargetX = use.spellX();
        int spellTargetY = use.spellY();

            CCooking.useCookingItem(pc, item);
                return ItemActionResult.COMPLETE;
    }

    static ItemActionResult furniture(ItemActionContext use) {
        User pc = use.player();
        CUserSocket client = use.client();
        CItem item = use.item();
        int itemId = use.itemId();
        int itemObjectId = use.itemObjectId();
        int skillId = use.skillId();
        int spellTargetId = use.spellTargetId();
        int spellTargetX = use.spellX();
        int spellTargetY = use.spellY();

            useFurnitureItem(pc, itemId, itemObjectId);
                return ItemActionResult.COMPLETE;
    }
}
