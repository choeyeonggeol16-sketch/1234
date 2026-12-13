// 퀘스트 교환권과 대상 아이템을 일지 보상으로 교환한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableTwoInput;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.isOwnedScrollTarget;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

final class QuestVoucherExchange {
    private QuestVoucherExchange() {}

    static ItemActionResult handleVoucher(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        CItem targetItem = use.targetItem();
        int itemId = use.itemId();
        {
            if (!isOwnedScrollTarget(pc, item, targetItem)
                    || targetItem.getItemId() != itemId + 8034) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.STOP;
            }
            final int logbookRewardId = itemId <= 41055
                    ? targetItem.getItemId() + 2 : 41058;
            UseDurableTwoInput(pc, item, targetItem,
                    logbookRewardId,
                    () -> ItemActionCompletion.finishCommittedConsumable(pc, item));
            return ItemActionResult.STOP;
        }
    }
}
