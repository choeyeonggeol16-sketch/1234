// 시전에 필요한 마법 재료를 확인하고 소모 내역을 저장한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class DurableSkillReagentTransaction {
    private DurableSkillReagentTransaction() {}

    private static final Logger _log = Logger.getLogger(SpecialConsumableRouter.class.getName());

    static void useDurableSkillReagent(User pc, int materialId,
            int amount, Runnable afterCommitted) {
        if (pc == null || amount <= 0) return;
        try (CInventoryTransaction tx =
                CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                        CacheD.accountOrderKey("item-use:", pc.getId()))) {
            if (!tx.debit(materialId, amount)) {
                SC_SystemMessage.send(pc, "마법재료가 부족합니다.");
                return;
            }
            tx.onFailure(() -> SC_SystemMessage.send(pc, "마법재료 소모를 저장하지 못했습니다."));
            CDB.RequestUseItem(pc, tx, afterCommitted);
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Skill material transaction prepare failed: "
                    + pc.getId() + "/" + materialId, failure);
            SC_SystemMessage.send(pc, "마법재료 사용을 처리하지 못했습니다.");
        }
    }
}
