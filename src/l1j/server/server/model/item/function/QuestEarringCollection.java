// 퀘스트 재료를 확인하고 귀걸이 보상 획득 여부를 판정한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsumeTwoInput;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableTwoInput;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.isOwnedScrollTarget;

import java.util.logging.Level;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.shared.GameRandom;

final class QuestEarringCollection {
    private QuestEarringCollection() {}

    static ItemActionResult handleBagCollection(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        CItem targetItem = use.targetItem();
        int itemId = use.itemId();
        {
            if (!isOwnedScrollTarget(pc, item, targetItem)
                    || targetItem.getItemId() != itemId + 230) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.STOP;
            }
            final int earingId = targetItem.getItemId();
            int earingReward = -1;
            switch (earingId) {
                case 41161: earingReward = 21014; break;
                case 41162: earingReward = 21006; break;
                case 41163: earingReward = 21007; break;
                case 41164: earingReward = 21015; break;
                case 41165: earingReward = 21009; break;
                case 41166: earingReward = 21008; break;
                case 41167: earingReward = 21016; break;
                case 41168: earingReward = 21012; break;
                case 41169: earingReward = 21010; break;
                case 41170: earingReward = 21017; break;
                case 41171: earingReward = 21013; break;
                case 41172: earingReward = 21011; break;
                default: break;
            }
            if (earingReward <= 0) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.STOP;
            }
            if ((GameRandom.nextInt(99) + 1) < Config.CREATE_CHANCE_PROCESSING) {
                UseDurableTwoInput(pc, item, targetItem, earingReward,
                        () -> ItemActionCompletion.finishCommittedConsumable(pc, item));
            } else {
                final String failedName = targetItem.getName();
                UseDurableConsumeTwoInput(pc, item, targetItem,
                        () -> {
                            try {
                                SC_ServerMessage.send(pc, 158, failedName);
                            } catch (RuntimeException packetFailure) {
                                CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                                        "Committed QuestEarringCollection notice failed", packetFailure);
                            } finally {
                                ItemActionCompletion.finishCommittedConsumable(pc, item);
                            }
                        });
            }
            return ItemActionResult.STOP;
        }
    }
}
