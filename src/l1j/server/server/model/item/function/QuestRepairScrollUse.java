// 수리 주문서로 손상된 장비의 내구도를 복구한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.DurabilityRepairItems.UseDurableRepair;

import java.util.logging.Level;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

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
                            CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                                    "Whetstone armor status notice failed after commit", packetFailure);
                        }
                    }
                    try {
                        SC_ServerMessage.send(pc, repairTarget.get_durability() == 0 ? 464 : 463,
                                repairTarget.getLogName());
                    } catch (RuntimeException packetFailure) {
                        CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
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
