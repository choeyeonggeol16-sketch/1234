// 변신 카드 수집 현황을 확인하고 컬렉션 해제와 선택을 처리한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.Card.CCardAdd;
import l1j.server.server.model.item.Card.CCardCollection;
import l1j.server.server.model.item.Card.CTransformCardDB;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class TransformationCollectionCards {
    private static final Logger ITEM_LOG =
            Logger.getLogger(TransformationCollectionCards.class.getName());
    private TransformationCollectionCards() {}

    static ItemActionResult handleUnlockCollection(ItemActionContext use) {
        final User pc = use.player();
        final CItem item = use.item();
        if (pc == null || item == null || item.getItemId() != 875640295)
            return ItemActionResult.COMPLETE;
        final Account account = pc.getAccount();
        if (account == null) return ItemActionResult.COMPLETE;
        final int before = account.getInfo_kir_poly();
        final int scoreBefore = account.getInfo_col_y();
        if (before < 0 || before == Integer.MAX_VALUE) {
            SC_SystemMessage.send(pc, "카드 컬렉션 수량을 확인할 수 없습니다.");
            return ItemActionResult.COMPLETE;
        }
        final String accountName = account.getName();
        try (CInventoryTransaction tx =
                CUserPacketHandler.CheckAndSetPendingUseETCItem(
                        pc, CacheD.accountOrderKey(accountName))) {
            if (pc.getAccount() != account || account.getInfo_kir_poly() != before
                    || account.getInfo_col_y() != scoreBefore) {
                SC_SystemMessage.send(pc, "유일 카드 등록 상태가 변경되었습니다. 다시 확인해 주세요.");
                return ItemActionResult.COMPLETE;
            }
            if (!tx.debit(item, 1)) {
                SC_SystemMessage.send(pc, "등록할 유일 카드를 보유하고 있지 않습니다.");
                return ItemActionResult.COMPLETE;
            }
            tx.requireTables("accounts", CTransformCardDB.TABLE);
            tx.sql(con -> {
                CTransformCardDB.lockAccount(con, accountName);
                CTransformCardDB.replaceCount(con, accountName, 301, before, before + 1);
                CTransformCardDB.replaceScore(con, accountName, "info_col_y", scoreBefore, 1);
            });
            tx.onFailure(() -> SC_SystemMessage.send(pc,
                    "유일 카드 등록 거래를 저장하지 못했습니다."));
            CDB.RequestUseItem(pc, tx, () -> {
                if (pc.getAccount() != account || account.getInfo_kir_poly() != before
                        || account.getInfo_col_y() != scoreBefore)
                    throw new IllegalStateException("Unique card memory/session preimage changed");
                account.setInfo_kir_poly(before + 1);
                account.setInfo_col_y(1);
                CCardCollection.solejoin(pc);
                try {
                    SC_ChatPacket.sendDirect(pc, pc,
                            "\\aD[유일]지배자 기르타스 (이)가 변신 컬렉션에 등록되었습니다.");
                } catch (RuntimeException packetFailure) {
                    ITEM_LOG.log(Level.WARNING,
                            "Unique collection committed but notification failed: " + pc.getId(),
                            packetFailure);
                }
            });
        } catch (RuntimeException failure) {
            ITEM_LOG.log(Level.WARNING,
                    "Unique collection card receipt prepare failed: " + pc.getId(), failure);
            SC_SystemMessage.send(pc, "유일 카드 등록을 처리하지 못했습니다.");
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleSelectCollection(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        pc.setCollecItem(item);
        CCardAdd.myth(pc);
            return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleSelectCollectionGroup2(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        pc.setCollecItem(item);
        CCardAdd.legend1(pc);
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleSelectCollectionGroup3(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        pc.setCollecItem(item);
        CCardAdd.legend2(pc);
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleSelectCollectionGroup4(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        pc.setCollecItem(item);
        CCardAdd.hero1(pc);
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleSelectCollectionGroup5(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        pc.setCollecItem(item);
        CCardAdd.hero2(pc);
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleSelectCollectionGroup6(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        pc.setCollecItem(item);
        CCardAdd.SkillTree(pc);
        return ItemActionResult.COMPLETE;
    }

}
