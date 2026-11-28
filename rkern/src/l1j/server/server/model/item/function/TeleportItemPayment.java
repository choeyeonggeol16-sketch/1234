package l1j.server.server.model.item.function;

import java.sql.SQLException;
import java.util.logging.Level;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

/** A consumable receipt and its delayed teleport use the same captured map generation. */
public final class TeleportItemPayment {
    private TeleportItemPayment() {}

    static void use(L1PcInstance pc, L1ItemInstance item, int x, int y, int mapId,
            boolean skillCheck, Runnable afterStarted) {
        use(pc, item, x, y, mapId, skillCheck, afterStarted, false);
    }

    static void use(L1PcInstance pc, L1ItemInstance item, int x, int y, int mapId,
            boolean skillCheck, Runnable afterStarted, boolean finishItem) {
        useExact(pc, item, 1, x, y, mapId, skillCheck, afterStarted, finishItem);
    }

    public static void useExact(L1PcInstance pc, L1ItemInstance item, int count,
            int x, int y, int mapId, boolean skillCheck) {
        useExact(pc, item, count, x, y, mapId, skillCheck, null, false);
    }

    private static void useExact(L1PcInstance pc, L1ItemInstance item, int count,
            int x, int y, int mapId, boolean skillCheck, Runnable afterStarted, boolean finishItem) {
        final var request = prepare(pc, x, y, mapId, skillCheck);
        if (request == null) return;
        ItemTransactionActions.consumeTeleport(pc, item, count, request, () -> {
            try {
                if (start(pc, request) && afterStarted != null) afterStarted.run();
            } finally {
                if (finishItem) ItemActionCompletion.finishCommittedConsumable(pc, item);
            }
        });
    }

    static L1PcInstance.PaidTeleport prepare(L1PcInstance pc, int x, int y, int mapId, boolean skillCheck) {
        final var request = pc.PreparePaidTeleport(x, y, mapId, skillCheck);
        if (request == null) {
            pc.RejectTeleportRequest();
            SC_ServerMessage.send(pc, 79);
        }
        return request;
    }

    static void checkBeforeCharge(L1InventoryTransaction tx, L1PcInstance pc, L1PcInstance.PaidTeleport request) {
        tx.checkBeforeItemWrites(con -> {
            if (!pc.CanPayForTeleport(request))
                throw new SQLException("The captured teleport destination or player's state changed before debit");
        });
    }

    static boolean start(L1PcInstance pc, L1PcInstance.PaidTeleport request) {
        if (pc.StartPaidTeleport(request)) return true;
        pc.RejectTeleportRequest();
        SC_SystemMessage.send(pc, "이동 비용은 처리됐지만 주변 상황이 바뀌어 이동이 취소되었습니다.");
        return false;
    }

    /** NPC portals can debit quantities across separate stacks of the same item. */
    public static boolean chargePortal(L1PcInstance pc, int itemId, int count, int x, int y, int mapId) {
        return chargePortal(pc, itemId, count, x, y, mapId, false, null);
    }

    public static boolean chargePortal(L1PcInstance pc, int itemId, int count,
            int x, int y, int mapId, boolean skillCheck, Runnable afterStarted) {
        final var inputs = pc.getInventory().GetUnequippedItemListByClassID(itemId);
        if (!hasCost(inputs, count)) return false;
        final var request = prepare(pc, x, y, mapId, skillCheck);
        if (request == null) return false;
        try {
            for (L1ItemInstance input : inputs) {
                if (input.getRecordingColumns() != 0)
                    pc.getInventory().saveItem(input, CUserInventory.COL_SAVE_ALL);
            }
            try (var tx = L1InventoryTransaction.begin(pc, CacheD.accountOrderKey("item-use:", pc.getId()))) {
                if (!tx.debit(itemId, count)) return false;
                checkBeforeCharge(tx, pc, request);
                tx.onFailure(() -> {
                    pc.RejectTeleportRequest();
                    ItemTransactionActions.failureNotice(pc, "이동 비용을 차감하지 못했습니다.");
                });
                tx.commitAfterInventoryRelease(() -> {
                    if (start(pc, request) && afterStarted != null) afterStarted.run();
                });
                return true;
            }
        } catch (RuntimeException failure) {
            CreatureItemActions.ITEM_USE2_LOG.log(Level.WARNING, "Could not prepare portal payment: " + pc.getId(), failure);
            ItemTransactionActions.failureNotice(pc, "이동 비용을 처리하지 못했습니다.");
            return false;
        }
    }

    public static boolean hasPortalCost(L1PcInstance pc, int itemId, int count) {
        return hasCost(pc.getInventory().GetUnequippedItemListByClassID(itemId), count);
    }

    private static boolean hasCost(L1ItemInstance[] inputs, int count) {
        if (count <= 0) return false;
        long total = 0L;
        for (L1ItemInstance item : inputs) {
            total += item.getCount();
            if (total >= count) return true;
        }
        return false;
    }
}
