// 신규 캐릭터 지원과 레벨 상승 아이템의 사용 조건 및 보상을 처리한다.
package l1j.server.server.model.item.function;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.datatables.ExpTable;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.item.CTreasureBox;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NewCreateItem;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus2;
import l1j.server.server.model.network.core.sc.packet.SC_SPMR;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.storage.CacheD;

public class StarterSupportHandler {

    private static final StarterSupportHandler instance = new StarterSupportHandler();
    public static StarterSupportHandler getInstance() { return instance; }

    private StarterSupportHandler() {}

    public void handle(User pc, int itemId, CItem item) {
        if (pc == null || item == null) return;
        if (!AreaBasedRule.isRawSafetyTile(pc)) {
            SC_ChatPacket.sendDirect(pc, pc, "이 아이템은 마을에서만 사용 할 수 있습니다.");
            return;
        }
        if (pc.getInventory().GetByServerID(item.getId()) != item || item.getItemId() != itemId) return;

        final int configuredLevel = Config.STARTER_REWARD_LEVEL;
        if (configuredLevel < 1 || configuredLevel > ExpTable.MAX_LEVEL) {
            SC_SystemMessage.send(pc, "지원 레벨 설정을 확인해 주세요.");
            return;
        }
        final int minExp = pc.getLevel() < configuredLevel
                ? ExpTable.getExpByLevel(configuredLevel) : pc.getExp();
        final int durableExp = Math.max(pc.getExp(), minExp);
        final int characterId = pc.getId();
        final Runnable afterCommitted = () -> finishSupport(pc, durableExp);
        CTreasureBox supplyBox = CTreasureBox.get(itemId);
        if (supplyBox != null) {
            supplyBox.openAtomic(pc, item,
                    tx -> stageSupportSettlement(tx, characterId, durableExp),
                    afterCommitted);
        } else {
            try (CInventoryTransaction tx = CInventoryTransaction.begin(
                    pc, CacheD.accountOrderKey("item-use:", characterId))) {
                if (!tx.debit(item, 1)) return;
                stageSupportSettlement(tx, characterId, durableExp);
                tx.onFailure(() -> SC_SystemMessage.send(pc, "지원 아이템 사용을 저장하지 못했습니다."));
                tx.commitAfterInventoryRelease(() -> {
                    try { afterCommitted.run(); }
                    catch (RuntimeException failure) {
                        Logger.getLogger(StarterSupportHandler.class.getName())
                                .log(Level.SEVERE, "Committed support replay failed", failure);
                        throw failure;
                    }
                });
            } catch (RuntimeException failure) {
                SC_SystemMessage.send(pc, "지원 아이템 사용을 확정하지 못했습니다.");
            }
        }
    }

    private static void stageSupportSettlement(CInventoryTransaction tx, int characterId, int exp) {
        tx.requireTables("characters", "character_quests");
        tx.sql(con -> {
            try (PreparedStatement lock = con.prepareStatement(
                    "SELECT objid FROM characters WHERE objid=? FOR UPDATE")) {
                lock.setInt(1, characterId);
                try (ResultSet rows = lock.executeQuery()) {
                    if (!rows.next()) throw new SQLException("Missing starter character: " + characterId);
                }
            }
            try (PreparedStatement update = con.prepareStatement(
                    "UPDATE characters SET Exp=GREATEST(Exp, ?) WHERE objid=?")) {
                update.setInt(1, exp);
                update.setInt(2, characterId);
                update.executeUpdate();
            }
        });
        tx.sql(con -> {
            try (PreparedStatement update = con.prepareStatement(
                    "INSERT INTO character_quests (char_id,quest_id,quest_step) VALUES (?,?,?) "
                    + "ON DUPLICATE KEY UPDATE quest_step=VALUES(quest_step)")) {
                update.setInt(1, characterId);
                update.setInt(2, CQuestSystem.QUEST_FIRSTQUEST);
                update.setInt(3, CQuestSystem.QUEST_END);
                update.executeUpdate();
            }
        });
    }

    private void finishSupport(User pc, int exp) {
        pc.getQuest().applyCommittedStepIfLoaded(CQuestSystem.QUEST_FIRSTQUEST, CQuestSystem.QUEST_END);
        if (pc.getExp() < exp) {
            pc.setExp(exp);
            pc.onChangeExp();
        }
        fullRecovery(pc);
        SC_OwnCharStatus.send(pc);
        SC_OwnCharStatus2.send(pc);
        SC_NewCreateItem.sendTypeCk(pc, SC_NewCreateItem.퀘스트, false);
        SC_NewCreateItem.sendTypeCk(pc, SC_NewCreateItem.퀘스트2, false);
    }

    private void fullRecovery(User pc) {
        pc.setCurrentHp(pc.getBaseMaxHp());
        pc.setCurrentMp(pc.getBaseMaxMp());

        SC_SPMR.send(pc);
        SC_OwnCharStatus.send(pc);
    }

}
