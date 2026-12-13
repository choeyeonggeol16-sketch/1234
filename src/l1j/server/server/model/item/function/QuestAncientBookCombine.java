// 고대인의 주술서 각 권을 확인하고 하나로 조합한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.CreatureItemActions.ITEM_USE2_LOG;

import java.util.logging.Level;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class QuestAncientBookCombine {
    private QuestAncientBookCombine() {}

    static ItemActionResult handleCombineAncientBooks(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        {
            try (CInventoryTransaction tx =
                    CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                            CacheD.accountOrderKey("item-use:", pc.getId()))) {
                if (!tx.debit(40420, 1)) {
                    SC_SystemMessage.send(pc, "고대인의 주술서 1권 이 부족합니다.");
                    return ItemActionResult.STOP;
                }
                if (!tx.debit(40421, 1)) {
                    SC_SystemMessage.send(pc, "고대인의 주술서 2권 이 부족합니다.");
                    return ItemActionResult.STOP;
                }
                if (!tx.debit(40422, 1)) {
                    SC_SystemMessage.send(pc, "고대인의 주술서 3권 이 부족합니다.");
                    return ItemActionResult.STOP;
                }
                if (!tx.debit(40423, 1)) {
                    SC_SystemMessage.send(pc, "고대인의 주술서 4권 이 부족합니다.");
                    return ItemActionResult.STOP;
                }
                if (tx.grant(702, 1) == null) {
                    SC_ServerMessage.send(pc, 82);
                    return ItemActionResult.STOP;
                }
                tx.onFailure(() -> SC_SystemMessage.send(pc, "연금술사의 돌 제작을 저장하지 못했습니다."));
                CDB.RequestUseItem(pc, tx, () -> {
                    try {
                        SC_ChatPacket.sendDirect(pc, pc, "연금술사의 돌 이 제작되었습니다.");
                    } catch (RuntimeException packetFailure) {
                        CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                                "Committed QuestAncientBookCombine notice failed", packetFailure);
                    } finally {
                        ItemActionCompletion.finishCommittedConsumable(pc, item);
                    }
                });
            } catch (RuntimeException failure) {
                ITEM_USE2_LOG.log(Level.WARNING,
                        "Alchemist stone prepare failed: " + pc.getId(), failure);
                SC_SystemMessage.send(pc, "연금술사의 돌을 제작하지 못했습니다.");
            }
            return ItemActionResult.STOP;
        }
    }
}
