// 합성 재료와 아데나를 다시 확인하고 카드 합성 결과를 저장한다.
package l1j.server.server.model.item.Card;

import java.sql.PreparedStatement;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.Account;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

final class CardAlchemyReceipt {
    private static final Logger LOG = Logger.getLogger(CardAlchemyReceipt.class.getName());

    private CardAlchemyReceipt() {}

    static boolean submit(User pc, Account account, int cost, int resultItemId,
            int tier, int cardA, int cardB, int cardC, int cardD,
            int selectedCount, Runnable afterCommit) {
        if (pc == null || account == null || pc.getAccount() != account || cost <= 0
                || resultItemId <= 0 || (selectedCount != 2 && selectedCount != 4)) return false;
        if (afterCommit == null || selectedCount != (tier == 1 ? 2 : 4)) return false;
        if (cardA == cardB || (selectedCount == 4 &&
                (cardA == cardC || cardA == cardD || cardB == cardC ||
                 cardB == cardD || cardC == cardD))) return false;
        if (!CTransformCardDB.allowsFusion(cardA, tier) || !CTransformCardDB.allowsFusion(cardB, tier)
                || (selectedCount == 4 && (!CTransformCardDB.allowsFusion(cardC, tier)
                    || !CTransformCardDB.allowsFusion(cardD, tier)))) return false;
        final int countA = account.getTransformCard(cardA);
        final int countB = account.getTransformCard(cardB);
        final int countC = selectedCount == 4 ? account.getTransformCard(cardC) : 0;
        final int countD = selectedCount == 4 ? account.getTransformCard(cardD) : 0;
        if (countA <= 1 || countB <= 1 ||
                (selectedCount == 4 && (countC <= 1 || countD <= 1))) return false;
        final int selectionC = selectedCount == 4 ? cardC : account.getInfo_card_c();
        final int selectionD = selectedCount == 4 ? cardD : account.getInfo_card_d();
        if (account.getInfo_card_a() != cardA || account.getInfo_card_b() != cardB
                || account.getInfo_card_c() != selectionC
                || account.getInfo_card_d() != selectionD) return false;
        final String accountName = account.getName();

        try (CInventoryTransaction tx = CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey(accountName))) {
            if (pc.getAccount() != account
                    || account.getInfo_card_a() != cardA
                    || account.getInfo_card_b() != cardB
                    || account.getInfo_card_c() != selectionC
                    || account.getInfo_card_d() != selectionD
                    || account.getTransformCard(cardA) != countA
                    || account.getTransformCard(cardB) != countB
                    || (selectedCount == 4 &&
                        (account.getTransformCard(cardC) != countC
                         || account.getTransformCard(cardD) != countD))) {
                SC_SystemMessage.send(pc, "카드 선택 또는 수량이 변경되었습니다. 다시 확인해 주세요.");
                return false;
            }
            if (!tx.debit(40308, cost)) {
                SC_SystemMessage.send(pc, "합성에 필요한 아데나가 부족합니다.");
                return false;
            }
            if (tx.grant(resultItemId, 1) == null) {
                SC_SystemMessage.send(pc, "합성 보상을 지급할 공간이나 아이템 데이터가 없습니다.");
                return false;
            }
            tx.requireTables("accounts", CTransformCardDB.TABLE);
            tx.sql(con -> {
                CTransformCardDB.lockAccount(con, accountName);
                CTransformCardDB.replaceCount(con, accountName, cardA, countA, countA - 1);
                CTransformCardDB.replaceCount(con, accountName, cardB, countB, countB - 1);
                if (selectedCount == 4) {
                    CTransformCardDB.replaceCount(con, accountName, cardC, countC, countC - 1);
                    CTransformCardDB.replaceCount(con, accountName, cardD, countD, countD - 1);
                }
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE accounts SET info_card_a=0,info_card_b=0,info_card_c=0,info_card_d=0 WHERE login=?")) {
                    ps.setString(1, accountName);
                    ps.executeUpdate();
                }
            });
            tx.onFailure(() -> SC_SystemMessage.send(pc,
                    "카드 합성 거래를 저장하지 못했습니다. 재료와 카드를 확인해 주세요."));
            CDB.RequestUseItem(pc, tx, () -> {
                if (pc.getAccount() != account)
                    throw new IllegalStateException("Card synthesis account session changed");
                if (account.getTransformCard(cardA) != countA ||
                        account.getTransformCard(cardB) != countB ||
                        (selectedCount == 4 &&
                            (account.getTransformCard(cardC) != countC ||
                             account.getTransformCard(cardD) != countD)))
                    throw new IllegalStateException("Card synthesis memory preimage changed");
                account.setTransformCard(cardA, countA - 1);
                account.setTransformCard(cardB, countB - 1);
                if (selectedCount == 4) {
                    account.setTransformCard(cardC, countC - 1);
                    account.setTransformCard(cardD, countD - 1);
                }
                if (account.getInfo_card_a() == cardA && account.getInfo_card_b() == cardB
                        && account.getInfo_card_c() == selectionC
                        && account.getInfo_card_d() == selectionD) {
                    account.setInfo_card_a(0);
                    account.setInfo_card_b(0);
                    account.setInfo_card_c(0);
                    account.setInfo_card_d(0);
                }
                try {
                    afterCommit.run();
                } catch (RuntimeException effectFailure) {
                    LOG.log(Level.WARNING,
                            "Card synthesis committed but presentation failed: " + pc.getId(),
                            effectFailure);
                }
            });
            return true;
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Card synthesis receipt prepare failed: " + pc.getId(), failure);
            SC_SystemMessage.send(pc, "카드 합성 거래를 시작하지 못했습니다.");
            return false;
        }
    }
}
