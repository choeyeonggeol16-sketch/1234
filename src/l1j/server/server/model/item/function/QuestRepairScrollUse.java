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
final class QuestRepairScrollUse {
    private QuestRepairScrollUse() {}

    static ItemActionResult handleCombineMapFragments(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        CItem targetItem = use.targetItem();
        {
            if (targetItem == null || targetItem.getItem().getType2() == 0
                    || targetItem.get_durability() <= 0) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.STOP;
            }
            final CItem repairTarget = targetItem;
            final boolean equippedArmor = repairTarget.getItem().getType2() == 2
                    && repairTarget.isEquipped();
            UseDurableRepair(pc, item, repairTarget, () -> {
                try {
                    if (equippedArmor) {
                        pc.addAc(-1);
                        try {
                            SC_OwnCharAttrDef.send(pc);
                        } catch (RuntimeException packetFailure) {
                            CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                                    "Whetstone armor status notice failed after commit", packetFailure);
                        }
                    }
                    try {
                        SC_ServerMessage.send(pc, repairTarget.get_durability() == 0 ? 464 : 463,
                                repairTarget.getLogName());
                    } catch (RuntimeException packetFailure) {
                        CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                                "Whetstone result notice failed after commit", packetFailure);
                    }
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
            });
            return ItemActionResult.STOP;
        }
    }
}
