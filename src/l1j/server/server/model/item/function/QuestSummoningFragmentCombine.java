// 퀘스트 소환 조각을 모아 소환용 아이템으로 합친다.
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

final class QuestSummoningFragmentCombine {
    private QuestSummoningFragmentCombine() {}

    static ItemActionResult handleSummonFragments(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        CItem targetItem = use.targetItem();
        {
            if (!isOwnedScrollTarget(pc, item, targetItem)) return ItemActionResult.STOP;
            final int coreId = targetItem.getItemId();
            if (coreId < 41030 || coreId > 41034) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.STOP;
            }
            if ((GameRandom.nextInt(99) + 1) < Config.CREATE_CHANCE_DANTES) {
                UseDurableTwoInput(pc, item, targetItem, coreId + 1,
                        () -> ItemActionCompletion.finishCommittedConsumable(pc, item));
            } else {
                final String coreName = targetItem.getName();
                UseDurableConsumeTwoInput(pc, item, targetItem,
                        () -> {
                            try {
                                SC_ServerMessage.send(pc, 158, coreName);
                            } catch (RuntimeException packetFailure) {
                                CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                                        "Committed QuestSummoningFragmentCombine notice failed", packetFailure);
                            } finally {
                                ItemActionCompletion.finishCommittedConsumable(pc, item);
                            }
                        });
            }
            return ItemActionResult.STOP;
        }
    }
}
