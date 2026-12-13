// 랜턴 오일 사용과 연료 충전 결과를 저장한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ItemName;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class LanternOilReceipt {
    private static final Logger _log = Logger.getLogger(SpecialConsumableRouter.class.getName());

    private LanternOilReceipt() {}

    static void useDurableLanternOil(User pc, CItem oil) {
        if (pc == null || oil == null || pc.getInventory().GetByServerID(oil.getId()) != oil) return;
        try (CInventoryTransaction tx =
                CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                        CacheD.accountOrderKey("item-use:", pc.getId()))) {
            if (!tx.debit(oil, 1)) return;
            final CItem lamp = pc.getInventory().GetFirstItemByClassIDs(40002, 7005);
            if (lamp != null) tx.changeRemainingTime(lamp, oil.getItem().getLightFuel());
            tx.onFailure(() -> SC_SystemMessage.send(pc, "랜턴오일 사용 내역을 저장하지 못했습니다."));
            CDB.RequestUseItem(pc, tx, () -> {
                if (lamp != null) {
                    SC_ItemName.send(pc, lamp);
                    SC_ServerMessage.send(pc, 230);
                }
            });
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Lantern oil prepare failed: " + pc.getId(), failure);
            SC_SystemMessage.send(pc, "랜턴오일을 사용하지 못했습니다.");
        }
    }
}
