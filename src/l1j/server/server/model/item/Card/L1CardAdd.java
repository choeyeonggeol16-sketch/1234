package l1j.server.server.model.item.Card;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.Account;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

/**
 * 카드 컬렉션과 수호성 등록: 아이템 차감과 계정 필드 변경을 하나의
 * CacheD/InnoDB receipt로 확정하고, 메모리/패킷은 커밋 후 반영한다.
 * 카드 번호는 정의 스크립트의 정렬된 primitive 배열에서 조회한다.
 */
public final class L1CardAdd {
    private static final Logger LOG = Logger.getLogger(L1CardAdd.class.getName());

    private L1CardAdd() {}

    // Collection score updates keep their independent historical semantics.
    private static int collectionScore(Account acc, int type) {
        if (type <= 2) return acc.getInfo_col_l();
        if (type <= 4) return acc.getInfo_col_h();
        return acc.getInfo_col_m();
    }

    private static void incrementScore(Account acc, int type) {
        if (type <= 2) acc.setInfo_col_l(acc.getInfo_col_l() + 1);
        else if (type <= 4) acc.setInfo_col_h(acc.getInfo_col_h() + 1);
        else acc.setInfo_col_m(acc.getInfo_col_m() + 1);
    }

    private static String collectionScoreColumn(int type) {
        return type <= 2 ? "info_col_l" : type <= 4 ? "info_col_h" : "info_col_m";
    }

    private static void showCollectionBonus(L1PcInstance pc, int type) {
        if (type <= 2) L1CardCollection.legendjoin(pc);
        else if (type <= 4) L1CardCollection.herojoin(pc);
        else L1CardCollection.mythjoin(pc);
    }

    private static void processCollection(L1PcInstance pc, int type) {
        if (pc == null) return;
        final L1ItemInstance item = pc.getCollecItem();
        if (item == null) return;
        final Account acc = pc.getAccount();
        if (acc == null) { pc.setCollecItem(null); return; }
        final int itemId = item.getItemId();
        final int cardId = CTransformCardDB.registrationCard(itemId, type);
        if (cardId == 0) { pc.setCollecItem(null); return; }
        final int before = acc.getTransformCard(cardId);
        final int scoreBefore = collectionScore(acc, type);
        if (before < 0 || before == Integer.MAX_VALUE || scoreBefore < 0 || scoreBefore == Integer.MAX_VALUE) {
            pc.setCollecItem(null);
            SC_SystemMessage.send(pc, "카드 컬렉션 수량을 확인할 수 없습니다.");
            return;
        }
        final boolean first = before == 0;
        final String scoreColumn = collectionScoreColumn(type);
        final String accountName = acc.getName();
        final String itemName = item.getItem().getNameId();
        try (L1InventoryTransaction tx = User.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey(accountName))) {
            // Recheck after the inventory gate: the selected item and account
            // balance may have changed since this menu action captured them.
            if (pc.getAccount() != acc || pc.getCollecItem() != item
                    || acc.getTransformCard(cardId) != before
                    || (first && collectionScore(acc, type) != scoreBefore)) {
                SC_SystemMessage.send(pc, "카드 선택 또는 수량이 변경되었습니다. 다시 확인해 주세요.");
                return;
            }
            if (!tx.debit(item, 1)) {
                SC_SystemMessage.send(pc, "등록할 카드를 보유하고 있지 않습니다.");
                return;
            }
            tx.requireTables("accounts", CTransformCardDB.TABLE);
            tx.sql(con -> {
                CTransformCardDB.lockAccount(con, accountName);
                CTransformCardDB.replaceCount(con, accountName, cardId, before, before + 1);
                if (first) CTransformCardDB.replaceScore(con, accountName, scoreColumn, scoreBefore, scoreBefore + 1);
            });
            tx.onFailure(() -> SC_SystemMessage.send(pc,
                    "카드 등록 거래를 저장하지 못했습니다. 보유 카드를 다시 확인해 주세요."));
            CDB.RequestUseItem(pc, tx, () -> {
                if (pc.getAccount() != acc || acc.getTransformCard(cardId) != before
                        || (first && collectionScore(acc, type) != scoreBefore))
                    throw new IllegalStateException("Card collection memory/session preimage changed");
                acc.setTransformCard(cardId, before + 1);
                if (first) incrementScore(acc, type);
                // Applying a newly earned stat bonus is part of game state;
                // never let a failure sending the success text skip it.
                showCollectionBonus(pc, type);
                try {
                    if (first) {
                        SC_SystemMessage.send(pc, itemName + "(이)가 변신컬렉션에 등록되었습니다.");
                    } else {
                        SC_SystemMessage.send(pc, itemName + "(이)가 변신컬렉션에 등록되었습니다. (현재 "
                                + (before + 1) + "장)");
                    }
                } catch (RuntimeException packetFailure) {
                    LOG.log(Level.WARNING, "Card collection committed but notification failed: " + pc.getId(),
                            packetFailure);
                }
            });
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Card collection receipt prepare failed: " + pc.getId(), failure);
            SC_SystemMessage.send(pc, "카드 등록을 처리하지 못했습니다.");
        } finally {
            // Preserve a newer UI selection; retire only our captured token.
            if (pc.getCollecItem() == item) pc.setCollecItem(null);
        }
    }

    public static void legend1(L1PcInstance pc) { processCollection(pc, 1); }
    public static void legend2(L1PcInstance pc) { processCollection(pc, 2); }
    public static void hero1(L1PcInstance pc)   { processCollection(pc, 3); }
    public static void hero2(L1PcInstance pc)   { processCollection(pc, 4); }
    public static void myth(L1PcInstance pc)    { processCollection(pc, 5); }

    // The tree card group has 14 distinct fields and four existing UI categories.
    private static String treeColumn(int itemId) {
        return switch (itemId) {
            case 875640331 -> "tree_iceq";
            case 875640332 -> "tree_fireq";
            case 875640333 -> "tree_final";
            case 875640334 -> "tree_ices";
            case 875640335 -> "tree_rain";
            case 875640336 -> "tree_cri";
            case 875640337 -> "tree_crim1";
            case 875640338 -> "tree_crim2";
            case 875640339 -> "tree_ecil1";
            case 875640340 -> "tree_ecil2";
            case 875640341 -> "tree_ecil3";
            case 875640446 -> "tree_atun1";
            case 875640447 -> "tree_atun2";
            case 875640448 -> "tree_atun3";
            default -> null;
        };
    }

    private static int treeCount(Account acc, int itemId) {
        return switch (itemId) {
            case 875640331 -> acc.getTree_iceq();
            case 875640332 -> acc.getTree_fireq();
            case 875640333 -> acc.getTree_final();
            case 875640334 -> acc.getTree_ices();
            case 875640335 -> acc.getTree_rain();
            case 875640336 -> acc.getTree_cri();
            case 875640337 -> acc.getTree_crim1();
            case 875640338 -> acc.getTree_crim2();
            case 875640339 -> acc.getTree_ecil1();
            case 875640340 -> acc.getTree_ecil2();
            case 875640341 -> acc.getTree_ecil3();
            case 875640446 -> acc.getTree_atun1();
            case 875640447 -> acc.getTree_atun2();
            case 875640448 -> acc.getTree_atun3();
            default -> -1;
        };
    }

    private static void registerTree(Account acc, int itemId) {
        switch (itemId) {
            case 875640331 -> acc.setTree_iceq(1);
            case 875640332 -> acc.setTree_fireq(1);
            case 875640333 -> acc.setTree_final(1);
            case 875640334 -> acc.setTree_ices(1);
            case 875640335 -> acc.setTree_rain(1);
            case 875640336 -> acc.setTree_cri(1);
            case 875640337 -> acc.setTree_crim1(1);
            case 875640338 -> acc.setTree_crim2(1);
            case 875640339 -> acc.setTree_ecil1(1);
            case 875640340 -> acc.setTree_ecil2(1);
            case 875640341 -> acc.setTree_ecil3(1);
            case 875640446 -> acc.setTree_atun1(1);
            case 875640447 -> acc.setTree_atun2(1);
            case 875640448 -> acc.setTree_atun3(1);
            default -> throw new IllegalArgumentException("Unknown skill tree item: " + itemId);
        }
    }

    private static int treeCategory(int itemId) {
        return switch (itemId) {
            case 875640331, 875640332, 875640333, 875640334, 875640335 -> 1;
            case 875640336, 875640337, 875640338 -> 2;
            case 875640339, 875640340, 875640341 -> 3;
            case 875640446, 875640447, 875640448 -> 4;
            default -> 0;
        };
    }

    public static void SkillTree(L1PcInstance pc) {
        if (pc == null) return;
        final L1ItemInstance item = pc.getCollecItem();
        if (item == null) return;
        final Account acc = pc.getAccount();
        if (acc == null) { pc.setCollecItem(null); return; }
        final int itemId = item.getItemId();
        final String column = treeColumn(itemId);
        if (column == null || treeCount(acc, itemId) != 0) {
            SC_SystemMessage.send(pc, "이미 추가된 수호성 스킬입니다.");
            pc.setCollecItem(null);
            return;
        }
        final int category = treeCategory(itemId);
        final String accountName = acc.getName();
        final String itemName = item.getItem().getNameId();
        final String sql = "UPDATE accounts SET " + column + "=1 WHERE login=? AND " + column + "=0";
        try (L1InventoryTransaction tx = User.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey(accountName))) {
            // An earlier selection must not consume the newly selected item.
            if (pc.getAccount() != acc || pc.getCollecItem() != item
                    || treeCount(acc, itemId) != 0) {
                SC_SystemMessage.send(pc, "수호성 선택 또는 등록 상태가 변경되었습니다. 다시 확인해 주세요.");
                return;
            }
            if (!tx.debit(item, 1)) {
                SC_SystemMessage.send(pc, "등록할 수호성 카드가 없습니다.");
                return;
            }
            tx.requireTables("accounts");
            tx.sql(con -> {
                try (PreparedStatement ps = con.prepareStatement(sql)) {
                    ps.setString(1, accountName);
                    if (ps.executeUpdate() != 1)
                        throw new SQLException("Guardian tree preimage changed: " + accountName);
                }
            });
            tx.onFailure(() -> SC_SystemMessage.send(pc,
                    "수호성 스킬 등록 거래를 저장하지 못했습니다."));
            CDB.RequestUseItem(pc, tx, () -> {
                if (pc.getAccount() != acc || treeCount(acc, itemId) != 0)
                    throw new IllegalStateException("Guardian tree memory/session preimage changed");
                registerTree(acc, itemId);
                // The account skill bit is already committed and mirrored.
                // UI rendering and chat are optional, independent effects.
                try {
                    if (category == 1) L1SkillTree.Info(pc);
                    else if (category == 2) L1SkillTree.Info2(pc);
                    else if (category == 3) L1SkillTree.Info3(pc);
                    else L1SkillTree.Info5(pc);
                } catch (RuntimeException packetFailure) {
                    LOG.log(Level.WARNING, "Guardian tree committed but UI failed: " + pc.getId(),
                            packetFailure);
                }
                try {
                    SC_SystemMessage.send(pc, itemName + "(이)가 수호성에 등록되었습니다.");
                } catch (RuntimeException packetFailure) {
                    LOG.log(Level.WARNING, "Guardian tree committed but notification failed: " + pc.getId(),
                            packetFailure);
                }
            });
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Guardian tree receipt prepare failed: " + pc.getId(), failure);
            SC_SystemMessage.send(pc, "수호성 등록을 처리하지 못했습니다.");
        } finally {
            if (pc.getCollecItem() == item) pc.setCollecItem(null);
        }
    }
}
