// 탐 상자를 소모하고 탐 포인트 지급 내역을 저장한다.
package l1j.server.server.model.item.function;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class TamPointBoxReceipt {
    private static final Logger _log = Logger.getLogger(SpecialConsumableRouter.class.getName());

    private TamPointBoxReceipt() {}

    static void useTamBoxAtomic(User pc, CItem box) {
        if (pc == null || box == null || pc.getNetConnection() == null) return;
        final Account account = pc.getNetConnection().getAccount();
        if (account == null || !account.tryBeginTamAward()) return;
        boolean submitted = false;
        try (CInventoryTransaction tx =
                CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                        CacheD.accountOrderKey(account.getName()))) {
            if (!tx.debit(box, 1)) return;
            tx.requireTables("accounts");
            tx.sql(con -> {
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE accounts SET Tam_Point=Tam_Point+100000 "
                        + "WHERE login=? AND Tam_Point BETWEEN 0 AND 2147383647")) {
                    ps.setString(1, account.getName());
                    if (ps.executeUpdate() != 1) throw new SQLException("Tam award account missing or overflow");
                }
            });
            tx.onFailure(() -> {
                account.endTamAward();
                account.updateTam();
                SC_SystemMessage.send(pc, "탐 상자 사용을 저장하지 못했습니다.");
            });
            CDB.RequestUseItem(pc, tx, () -> {
                account.addTamPoint(100000);
                account.endTamAward();
                account.updateTam();
                SC_NewCreateItem.sendTamPoint(pc, pc.getNetConnection());
                SC_SystemMessage.send(pc, "탐 10만개를 얻었습니다.");
            });
            submitted = true;
        } catch (RuntimeException failure) {
            _log.log(Level.WARNING, "Tam box prepare failed: " + pc.getId(), failure);
            SC_SystemMessage.send(pc, "탐 상자를 처리하지 못했습니다.");
        } finally {
            if (!submitted) account.endTamAward();
        }
    }
}
