// 기존 장비를 교환하고 대체 아이템 지급 결과를 저장한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class LegacyEquipmentExchangeReceipt {
    private LegacyEquipmentExchangeReceipt() {}
    private static final Logger LOG = Logger.getLogger("l1j.server.server.model.item.function.EconomyRewardItems");

    public static void exchangeLegacyItem(User pc, CItem source) {
        if (pc == null || source == null
                || pc.getInventory().GetByServerID(source.getId()) != source) return;
        final int id = source.getItemId();
        final int rewardId;
        if (id >= 40280 && id <= 40288) {
            rewardId = id + 9;
        } else if (id >= 830032 && id <= 830041) {
            rewardId = id - 20;
        } else if (id == 3000063) {
            rewardId = 900007;
        } else {
            return;
        }
        try (CInventoryTransaction tx = CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey("item-use:", pc.getId()))) {
            if (!tx.debit(source, 1)) return;
            final CItem reward = tx.grant(rewardId, 1);
            if (reward == null) {
                SC_SystemMessage.send(pc, "아이템을 소지할 수 없습니다.");
                return;
            }
            tx.onFailure(() -> SC_SystemMessage.send(pc, "아이템 교환 저장에 실패했습니다."));
            CDB.RequestUseItem(pc, tx, () -> {
                try {
                    try {
                        SC_ServerMessage.send(pc, 403,
                                reward.getLogName());
                    } catch (RuntimeException outputFailure) {
                        LOG.log(Level.WARNING, "Committed equipment exchange notice failed: " + id,
                                outputFailure);
                    }
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, source);
                }
            });
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Sealed item exchange failed: " + pc.getId() + " / " + id,
                    failure);
            SC_SystemMessage.send(pc, "아이템 교환을 처리하지 못했습니다.");
        }
    }
}
