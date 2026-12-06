package l1j.server.server.model.world.door;

import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;

/** Stages a special door's key and reward in the existing inventory receipt. */
final class DoorUse {
    private static final Logger LOG = Logger.getLogger(DoorUse.class.getName());
    private static final int[] CHEST_ROLLS = {15, 29, 49, 59, 64, 69, 72, 75, 78, 80};
    private static final int[] CHEST_ADENA = {10_000, 20_000, 30_000, 50_000, 100_000, 200_000, 300_000, 400_000, 500_000, 1_000_000};
    private static final int[] EGG_COUNTS = {5, 10, 15, 30, 50};

    private DoorUse() {}

    static void Submit(CDoor door, CDoor.PendingUse use, boolean chest, boolean egg) {
        final var pc = use.pc;
        final int key = chest ? L1ItemId.GIRANCAVE_BOXKEY : egg ? 0 : 40163;
        boolean submitted = false;
        try {
            if (key != 0) {
                final var keys = pc.getInventory().GetUnequippedItemListByClassID(key);
                if (keys.length == 0) return;
                for (var item : keys) {
                    if (item.getRecordingColumns() != 0)
                        pc.getInventory().saveItem(item, CUserInventory.COL_SAVE_ALL);
                }
            }
            // The door lane also fences other users if CacheD cannot determine the outcome.
            final int doorLane = CacheD.accountOrderKey("door-use:" + door.getMapId() + "/", door.getDoorId());
            try (var transaction = L1InventoryTransaction.begin(pc, doorLane)) {
                if (key != 0 && !transaction.debit(key, 1)) return;
                final Prize prize = chest ? chestPrize() : egg ? eggPrize() : null;
                final var reward = prize == null ? null : transaction.grant(prize.itemId(), prize.count());
                if (prize != null && reward == null) return;
                transaction.checkBeforeItemWrites(connection -> {
                    if (!door.IsCurrent(use)) throw new SQLException("Door action is no longer available", "45000");
                });
                transaction.onDurableCommit(() -> door.Committed(use));
                transaction.onTerminalFailure(() -> door.Rollback(use));
                transaction.onFailure(() -> SC_SystemMessage.send(pc, "문 사용을 완료하지 못했습니다."));
                transaction.commit(() -> {
                    door.Complete(use);
                    if (egg && reward != null) {
                        SC_ServerMessage.send(pc, 403, reward.getName() + " (" + prize.count() + ")");
                    } else if (chest && prize != null) {
                        SC_SystemMessage.send(pc, prize.name() + " (" + prize.count() + ")을 얻었습니다.");
                    }
                });
                submitted = true;
            }
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Door inventory receipt could not be submitted", failure);
        } finally {
            if (!submitted) door.Rollback(use);
        }
    }

    private record Prize(int itemId, int count, String name) {}

    private static Prize chestPrize() {
        final int roll = GameRandom.nextInt(100) + 1;
        for (int i = 0; i < CHEST_ROLLS.length; i++) {
            if (roll <= CHEST_ROLLS[i]) return new Prize(40308, CHEST_ADENA[i], "아데나");
        }
        return roll <= 90 ? new Prize(40074, 3, "갑옷 마법 주문서") : new Prize(40087, 3, "무기 마법 주문서");
    }

    private static Prize eggPrize() {
        final int tier = GameRandom.nextInt(100) / 10;
        return new Prize(tier < 5 ? 40010 : 40012, EGG_COUNTS[tier % 5], null);
    }
}
