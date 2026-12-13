// 성향 물약 사용 조건을 확인하고 성향 변경을 저장한다.
package l1j.server.server.model.item.function;

import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;
import l1j.server.server.storage.cached.CUser;

public final class LawfulPotionTransactions {
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;
    private LawfulPotionTransactions() {}

    public static void UseLawfulPotionAtomic(User pc, CItem input) {
        if (pc == null || input == null || pc.getInventory().GetByServerID(input.getId()) != input)
            return;
        final int itemId = input.getItemId();
        if (itemId != 490028 && itemId != 490029) return;
        if (Config.STANDBY_SERVER) return;
        final int before = pc.getLawful();
        if (itemId == 490028 && before >= 32767) {
            pc.sendPackets("현재 사용할수있는 조건이 아닙니다.");
            return;
        }
        if (itemId == 490029 && before <= -32768) {
            pc.sendPackets("현재 사용할수있는 조건이 아닙니다.");
            return;
        }
        if (before < -32768 || before > 32767) return;
        final int next = itemId == 490028 ? 32767 : -32768;
        final int characterId = pc.getId();
        try {
            CacheD.getInstance().saveCharacter(
                    new CUser.CharacterSnapshot(pc));
            try (CInventoryTransaction tx =
                    CInventoryTransaction.begin(pc, input.getId())) {
                if (!tx.debit(input, 1)) return;
                tx.requireTables("characters");
                tx.sql(con -> {
                    try (PreparedStatement ps = con.prepareStatement(
                            "UPDATE characters SET Lawful=? WHERE objid=? AND Lawful=?")) {
                        ps.setInt(1, next);
                        ps.setInt(2, characterId);
                        ps.setInt(3, before);
                        if (ps.executeUpdate() != 1)
                            throw new SQLException("Lawful preimage changed: " + characterId);
                    }
                });
                tx.onFailure(() -> SC_SystemMessage.send(pc, "성향 물약을 저장하지 못했습니다."));
                tx.commitAfterInventoryRelease(() -> {
                    if (pc.getLawful() != before)
                        throw new IllegalStateException("Lawful changed before receipt apply: " + characterId);
                    pc.setLawful(next);
                    pc.onChangeLawful();
                    pc.save();
                    try {
                        if (itemId == 490028) SC_ServerMessage.send(pc, 674);
                        else pc.sendPackets("영혼이 지저분해 지는것을 느낍니다.");
                    } catch (RuntimeException noticeFailure) {
                        ITEM_USE2_LOG.log(Level.WARNING,
                                "Committed lawful potion notice failed", noticeFailure);
                    }
                });
            }
        } catch (RuntimeException failure) {
            ITEM_USE2_LOG.log(Level.WARNING,
                    "Lawful potion prepare failed: " + characterId, failure);
            SC_SystemMessage.send(pc, "성향 물약 사용을 처리하지 못했습니다.");
        }
    }
}
