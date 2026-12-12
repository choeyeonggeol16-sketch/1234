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

/**
 * Card synthesis economy boundary. Account card decrements, adena debit and
 * reward grant are one CacheD/InnoDB receipt. No account object is changed
 * until that receipt has committed and the inventory owner has been released.
 * No new worker, queue, or long-lived transaction state is introduced.
 */
final class CardAlchemyReceipt {
    private static final Logger LOG = Logger.getLogger(CardAlchemyReceipt.class.getName());

    private CardAlchemyReceipt() {}

    static boolean submit(User pc, Account account, int cost, int resultItemId,
            int tier, int cardA, int cardB, int cardC, int cardD,
            int selectedCount, Runnable afterCommit) {
        if (pc == null || account == null || pc.getAccount() != account || cost <= 0
                || resultItemId <= 0 || (selectedCount != 2 && selectedCount != 4)) return false;
        if (afterCommit == null || selectedCount != (tier == 1 ? 2 : 4)) return false;
        // Validate the four primitive IDs directly. Synthesis does not need to
        // allocate temporary card/count arrays on every click.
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
        // The selection is transient Account state. Snapshot both unused slots
        // in a two-card synthesis as well: a prior four-card menu may have
        // left values there. Do not discard another session's later selection
        // silently after this receipt commits.
        final int selectionC = selectedCount == 4 ? cardC : account.getInfo_card_c();
        final int selectionD = selectedCount == 4 ? cardD : account.getInfo_card_d();
        if (account.getInfo_card_a() != cardA || account.getInfo_card_b() != cardB
                || account.getInfo_card_c() != selectionC
                || account.getInfo_card_d() != selectionD) return false;
        final String accountName = account.getName();

        try (CInventoryTransaction tx = CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey(accountName))) {
            // The selection and balances above were read before the inventory
            // owner gate was acquired. A menu action or another account session
            // could have changed them in that window. Never start a receipt
            // using a stale set of cards, even if the later SQL CAS would fail.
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
                // Selection clearing and card decrements remain in the same inventory receipt.
                try (PreparedStatement ps = con.prepareStatement(
                        "UPDATE accounts SET info_card_a=0,info_card_b=0,info_card_c=0,info_card_d=0 WHERE login=?")) {
                    ps.setString(1, accountName);
                    ps.executeUpdate(); // account row was locked above; same-value update is valid.
                }
            });
            tx.onFailure(() -> SC_SystemMessage.send(pc,
                    "카드 합성 거래를 저장하지 못했습니다. 재료와 카드를 확인해 주세요."));
            CDB.RequestUseItem(pc, tx, () -> {
                if (pc.getAccount() != account)
                    throw new IllegalStateException("Card synthesis account session changed");
                // Selection is a transient UI hint, not part of the committed
                // economy. A different account session may have chosen new cards
                // while this receipt was in flight. The inventory and account
                // counters are already durable; quarantining on UI-only changes
                // would strand a successfully committed synthesis. Keep the
                // economic preimage guard below, but preserve newer selections.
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
                // The receipt clears persisted selection slots. Clear the
                // live slots only if the player has not selected another set
                // in the meantime. Later selection edits are never overwritten.
                if (account.getInfo_card_a() == cardA && account.getInfo_card_b() == cardB
                        && account.getInfo_card_c() == selectionC
                        && account.getInfo_card_d() == selectionD) {
                    account.setInfo_card_a(0);
                    account.setInfo_card_b(0);
                    account.setInfo_card_c(0);
                    account.setInfo_card_d(0);
                }
                // Only the UI/effects/notice callback remains. The durable
                // item grant and account counter reconciliation above have
                // completed successfully. An optional packet/broadcast failure
                // must not quarantine a committed economy receipt.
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
