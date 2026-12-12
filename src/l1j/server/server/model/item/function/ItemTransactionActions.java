package l1j.server.server.model.item.function;

import java.util.logging.Level;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.CUserPacketHandler;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

/** Shared admission, debit and failure handling; effects remain in their
 * original handlers. A prepared debit never changes the live input item.
 */
public final class ItemTransactionActions {
    private ItemTransactionActions() {}

    public static void consume(User pc, CItem input, Runnable effect) {
        if (!owned(pc, input)) return;
        consumeInputs(pc, input, 1, null, effect, null);
    }

    public static void consumeTwo(User pc, CItem first,
                                  CItem second, Runnable effect) {
        if (first == second || !owned(pc, first) || !owned(pc, second)) return;
        consumeInputs(pc, first, 1, second, effect, null);
    }

    static void consumeTeleport(User pc, CItem input, int count, User.PaidTeleport request,
            Runnable effect) {
        if (owned(pc, input)) consumeInputs(pc, input, count, null, effect, request);
    }

    // A rolled-back receipt has already released its owner gate. A disconnected
    // client's error packet must never turn the confirmed rollback callback
    // itself into another failure.
    static void failureNotice(User pc, String message) {
        try {
            SC_SystemMessage.send(pc, message);
        } catch (RuntimeException notificationFailure) {
            CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                    "Item rollback notification failed: " + pc.getId(), notificationFailure);
        }
    }

    private static boolean owned(User pc, CItem input) {
        return pc != null && input != null && pc.getInventory().GetByServerID(input.getId()) == input;
    }

    private static void consumeInputs(User pc, CItem first, int count,
                                      CItem second, Runnable effect, User.PaidTeleport teleport) {
        try {
            // Older legacy item actions can leave a changed live stack waiting
            // for the periodic inventory save. Submit only the input rows that
            // are actually dirty, BEFORE reserving the economy FIFO owner lane.
            // Their CacheD updates then commit ahead of the receipt's preimage
            // SELECT; this does not run SQL on the CIO/game thread.
            if (first.getRecordingColumns() != 0)
                pc.getInventory().saveItem(first, CUserInventory.COL_SAVE_ALL);
            if (second != null && second.getRecordingColumns() != 0)
                pc.getInventory().saveItem(second, CUserInventory.COL_SAVE_ALL);
        } catch (RuntimeException failure) {
            CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                    "Item preimage persistence admission failed: " + pc.getId(), failure);
            failureNotice(pc, "아이템 저장 준비에 실패했습니다.");
            return;
        }
        try (CInventoryTransaction tx = CUserPacketHandler.CheckAndSetPendingUseETCItem(pc,
                CacheD.accountOrderKey("item-use:", pc.getId()))) {
            if (!tx.debit(first, count) || (second != null && !tx.debit(second, 1))) return;
            if (teleport != null) TeleportItemPayment.checkBeforeCharge(tx, pc, teleport);
            tx.onFailure(() -> {
                failureNotice(pc, "재료 소모 저장에 실패했습니다.");
                if (teleport != null) pc.RejectTeleportRequest();
            });
            CDB.RequestUseItem(pc, tx, effect);
        } catch (RuntimeException failure) {
            CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING,
                    "Item consume prepare failed: " + pc.getId(), failure);
            failureNotice(pc, "아이템 사용을 처리하지 못했습니다.");
        }
    }
}
