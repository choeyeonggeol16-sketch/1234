// 제작 재료를 확인하고 재료 소모와 완성품 지급을 저장한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

public final class ReceiptCraftingItems {
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;
    private ReceiptCraftingItems() {}

	public static void UseDurableCraft(User pc, int inputId, int inputCount,
			int rewardId, Runnable afterCommitted) {
		try (CInventoryTransaction tx =
				CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
						CacheD.accountOrderKey("item-use:", pc.getId()))) {
			if (!tx.debit(inputId, inputCount)) {
				SC_SystemMessage.send(pc, "제작 재료가 부족합니다.");
				return;
			}
			if (tx.grant(rewardId, 1) == null) {
				SC_ServerMessage.send(pc, 82);
				return;
			}
			tx.onFailure(() -> SC_SystemMessage.send(pc, "아이템 제작이 저장되지 않았습니다."));
			CDB.RequestUseItem(pc, tx, afterCommitted);
		} catch (RuntimeException failure) {
			ITEM_USE2_LOG.log(Level.WARNING, "Item craft prepare failed: " + pc.getId() + " / " + inputId, failure);
			SC_SystemMessage.send(pc, "아이템 제작을 처리하지 못했습니다.");
		}
	}
}
