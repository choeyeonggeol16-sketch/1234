// 봉인 해제 주문서를 소모하고 아이템의 봉인 상태를 갱신한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class SealRemovalScrolls {
    private static final Logger LOG = Logger.getLogger(SealRemovalScrolls.class.getName());

    private SealRemovalScrolls() {}

    public static void use(User pc, CItem itemInstance,
            CItem otherItemInstance, int itemId) {
                    if (!SpecialEnchantScrolls.isOwnedScrollTarget(
                            pc, itemInstance, otherItemInstance)) {
                        SC_ServerMessage.send(pc, 79);
                        return;
                    }
                    final int oldBless = otherItemInstance.getBless();
                    final boolean sealing = itemId == 50020;
                    if (sealing ? oldBless < 0 || oldBless > 3
                            : oldBless < 128 || oldBless > 131) {
                        SC_ServerMessage.send(pc, 79);
                        return;
                    }
                    final int newBless = sealing ? oldBless + 128 : oldBless - 128;
                    try (CInventoryTransaction tx =
                            CInventoryTransaction.begin(pc, otherItemInstance.getId())) {
                        if (!tx.debit(itemInstance, 1)) {
                            SC_ServerMessage.send(pc, 79);
                            return;
                        }
                        tx.changeBless(otherItemInstance, newBless);
                        tx.requireTables("character_items");
                        tx.onFailure(() -> SC_SystemMessage.send(pc,
                                "봉인 변경이 확정되지 않았습니다. 주문서와 아이템을 확인해 주세요."));
                        tx.commitAfterInventoryRelease(() -> {
                            ItemActionCompletion.finishCommittedConsumable(pc, itemInstance);
                            int st = otherItemInstance.isIdentified() ? 1 : 0;
                            if (!otherItemInstance.getItem().isTradable()) st += 2;
                            if (otherItemInstance.getItem().isCantDelete()) st += 4;
                            if (otherItemInstance.getItem().get_safeenchant() < 0) st += 8;
                            if (otherItemInstance.getBless() >= 128) {
                                st = otherItemInstance.isIdentified() ? 47 : 46;
                            }
                            try {
                                SC_PacketBox.send(pc, SC_PacketBox.ITEM_STATUS, otherItemInstance, st);
                            } catch (RuntimeException notificationFailure) {
                                LOG.log(Level.WARNING,
                                        "Seal status packet failed after durable commit", notificationFailure);
                            }
                        });
                    } catch (RuntimeException failure) {
                        LOG.log(Level.WARNING, "Seal item transaction prepare failed", failure);
                        SC_SystemMessage.send(pc, "봉인 변경에 실패했습니다. 주문서는 소비되지 않았습니다.");
                    }
    }
}
