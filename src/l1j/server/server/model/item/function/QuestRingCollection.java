// 퀘스트 재료를 확인하고 반지 보상 획득 여부를 판정한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableTwoInput;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.isOwnedScrollTarget;

import java.util.logging.Level;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.shared.GameRandom;

final class QuestRingCollection {
    private QuestRingCollection() {}

    static ItemActionResult handleMixedBagCollection(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        CItem targetItem = use.targetItem();
        int itemId = use.itemId();
        {
            if (!isOwnedScrollTarget(pc, item, targetItem)
                    || targetItem.getItemId() != itemId + 242) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.COMPLETE;
            }
            final int ringId = targetItem.getItemId();
            if (ringId < 41185 || ringId > 41200) return ItemActionResult.COMPLETE;
            final int ringReward = 20435 + (ringId - 41185);
            final int ringGroup = (itemId - 40943) & 3;
            final int successCode = ringGroup == 0 ? 443 : ringGroup == 1 ? 442
                    : ringGroup == 2 ? 441 : 444;
            final int failureCode = ringGroup == 0 ? 447 : ringGroup == 1 ? 446
                    : ringGroup == 2 ? 445 : 448;
            if ((GameRandom.nextInt(99) + 1) < Config.CREATE_CHANCE_PROCESSING_DIAMOND) {
                final String ringName = targetItem.getName();
                UseDurableTwoInput(pc, item, targetItem, ringReward, () -> {
                    try {
                        SC_ServerMessage.send(pc, successCode, ringName);
                    } catch (RuntimeException outputFailure) {
                        CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                                "Committed ring success notice failed: " + pc.getId(), outputFailure);
                    } finally {
                        ItemActionCompletion.finishCommittedConsumable(pc, item);
                    }
                });
            } else {
                final String catalystName = item.getName();
                UseDurableConsume(pc, item, () -> {
                    try {
                        SC_ServerMessage.send(pc, failureCode, catalystName);
                    } catch (RuntimeException outputFailure) {
                        CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                                "Committed ring failure notice failed: " + pc.getId(), outputFailure);
                    } finally {
                        ItemActionCompletion.finishCommittedConsumable(pc, item);
                    }
                });
            }
            return ItemActionResult.STOP;
        }
    }
}
