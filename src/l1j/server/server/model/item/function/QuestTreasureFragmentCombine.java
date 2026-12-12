package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;
import static l1j.server.server.model.item.function.CreatureItemActions.ITEM_USE2_LOG;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsumeTwoInput;
import static l1j.server.server.model.item.function.DurabilityRepairItems.UseDurableRepair;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableTwoInput;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.isOwnedScrollTarget;

/** Dedicated item-use handler extracted from a mixed domain. */
final class QuestTreasureFragmentCombine {
    private QuestTreasureFragmentCombine() {}

    static ItemActionResult handleCombineTreasureFragments(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        CItem targetItem = use.targetItem();
        int itemId = use.itemId();
        {
            final int requiredId;
            final int rewardId;
            switch (itemId) {
            case 210073: requiredId = 210074; rewardId = 210075; break;
            case 210077: requiredId = 210078; rewardId = 210079; break;
            case 500205: requiredId = 500204; rewardId = 500208; break;
            default: requiredId = 500206; rewardId = 500209; break;
            }
            if (targetItem == null || targetItem == item
                    || targetItem.getItemId() != requiredId
                    || pc.getInventory().GetByServerID(item.getId()) != item
                    || pc.getInventory().GetByServerID(targetItem.getId()) != targetItem) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.STOP;
            }

            UseDurableTwoInput(pc, item, targetItem, rewardId,
                    () -> ItemActionCompletion.finishCommittedConsumable(pc, item));
            return ItemActionResult.STOP;
        }
    }
}
