// 직업 변경과 능력치 초기화 아이템 사용을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.tam.TamFruitUseService;

final class CharacterServiceItems {
    private CharacterServiceItems() {}

    static ItemActionResult handleStoreClassChange(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        int storedItemObjectId = use.storedItemObjectId();
        if (pc.getId() == 0) return ItemActionResult.STOP;

         int day = (itemId == 600226) ? 3 : (itemId == 3000235) ? 7 : 30;

        TamFruitUseService.useFruit(pc, storedItemObjectId, item, day,
                () -> ItemActionCompletion.finishCommittedConsumable(pc, item));
        return ItemActionResult.STOP;
    }

    static ItemActionResult handleResetStats(ItemActionContext use) {
        StatReset.useCandle(use.player(), use.item());
        return ItemActionResult.STOP;
    }
}
