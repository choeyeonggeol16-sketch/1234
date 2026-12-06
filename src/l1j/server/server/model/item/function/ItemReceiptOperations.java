package l1j.server.server.model.item.function;


import java.util.logging.Logger;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.enchant.AccessoryEnchantCap;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.cs.packet.CDB;
import l1j.server.server.model.network.core.cs.packet.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.storage.CacheD;

public final class ItemReceiptOperations {
    private static final Logger ITEM_USE2_LOG = CreatureItemActions.ITEM_USE2_LOG;
    private ItemReceiptOperations() {}

    public static void UseDurableConsume(L1PcInstance pc, L1ItemInstance input, Runnable afterCommitted) {
        ItemTransactionActions.consume(pc, input, afterCommitted);
    }

    public static void UseDurableConsumeTwoInput(L1PcInstance pc, L1ItemInstance first,
            L1ItemInstance second, Runnable afterCommitted) {
        ItemTransactionActions.consumeTwo(pc, first, second, afterCommitted);
    }

    public static void UseAtomicEnchantSuccess(L1PcInstance pc, L1ItemInstance scroll,
            L1ItemInstance target, CUserSocket client, Runnable afterCommitted) {
        UseAtomicEnchantSuccess(pc, scroll, target, client, 1, afterCommitted);
    }

    static void UseAtomicEnchantSuccess(L1PcInstance pc, L1ItemInstance scroll,
            L1ItemInstance target, CUserSocket client, int delta, Runnable afterCommitted) {
        submitEnchant(pc, scroll, target, client, delta, false, false, afterCommitted);
    }

    static void useAtomicEnchantFailure(L1PcInstance pc, L1ItemInstance scroll,
            L1ItemInstance target, Runnable afterCommitted) {
        useAtomicEnchantFailure(pc, scroll, target, target != null && EnchantmentOutcomeEffects.resetsOnFailure(target), afterCommitted);
    }

    static void useAtomicEnchantFailure(L1PcInstance pc, L1ItemInstance scroll,
            L1ItemInstance target, boolean reset, Runnable afterCommitted) {
        submitEnchant(pc, scroll, target, null, 0, true, reset, afterCommitted);
    }

    static void useEnchantScrollOnly(L1PcInstance pc, L1ItemInstance scroll, Runnable afterCommitted) {
        UseDurableConsume(pc, scroll, () -> {
            ItemActionCompletion.finishCommittedConsumable(pc, scroll);
            if (afterCommitted != null) {
                try { afterCommitted.run(); }
                catch (RuntimeException failure) {
                    ITEM_USE2_LOG.log(java.util.logging.Level.WARNING, "Committed scroll notice failed", failure);
                }
            }
        });
    }

    private static void submitEnchant(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target,
            CUserSocket client, int delta, boolean failure, boolean reset, Runnable afterCommitted) {
        if (!SpecialEnchantScrolls.isOwnedScrollTarget(pc, scroll, target)) return;
        final int previous = target.getEnchantLevel();
        if (failure ? !AccessoryEnchantCap.canStrengthen(target.getItemId(), previous)
                : delta > 0 && !AccessoryEnchantCap.canCreate(target.getItemId(), (long) previous + delta)) {
            SC_SystemMessage.send(pc, AccessoryEnchantCap.NOTICE);
            return;
        }
        try (L1InventoryTransaction tx = beginEnchantReceipt(pc, scroll, target)) {
            if (!tx.debit(scroll, 1)) return;
            if (failure) tx.stageEnchantFailure(target, previous, reset);
            else tx.changeEnchantLevel(target, previous, Math.addExact(previous, delta));
            tx.onFailure(() -> ItemTransactionActions.failureNotice(pc, "강화 결과가 저장되지 않았습니다."));
            CDB.RequestUseItem(pc, tx, () -> {
                try {
                    if (failure) EnchantmentOutcomeEffects.failureCommitted(pc, target, previous, reset);
                    else EnchantmentOutcomeEffects.SuccessEnchantCommitted(pc, target, client, delta);
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, scroll);
                }
                if (afterCommitted != null) afterCommitted.run();
            });
        } catch (RuntimeException e) {
            ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                    "Enchant receipt prepare failed: " + pc.getId(), e);
            ItemTransactionActions.failureNotice(pc, "강화를 처리하지 못했습니다.");
        }
    }

    static L1InventoryTransaction beginEnchantReceipt(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target) {
        // Queue older dirty fields before the receipt verifies its SQL preimages.
        final CUserInventory inventory = pc.getInventory();
        if (scroll.getRecordingColumns() != 0) inventory.saveItem(scroll, CUserInventory.COL_SAVE_ALL);
        if (target.getRecordingColumns() != 0) inventory.saveItem(target, CUserInventory.COL_SAVE_ALL);
        return User.CheckAndSetPendingUseETCItem(pc, CacheD.accountOrderKey("item-use:", pc.getId()));
    }

    /** Non-destructive protection scrolls: success changes the target +1 in
     * the same receipt as scroll consumption; failure consumes only the scroll.
     * Existing probability checks and limit rules remain in the callers.
     */
    public static void UseProtectionEnchant(L1PcInstance pc, L1ItemInstance scroll,
            L1ItemInstance target, boolean success, boolean announceSuccess) {
        if (!SpecialEnchantScrolls.isOwnedScrollTarget(pc, scroll, target)) return;
        if (!AccessoryEnchantCap.canStrengthen(target.getItemId(), target.getEnchantLevel())) {
            SC_SystemMessage.send(pc, AccessoryEnchantCap.NOTICE);
            return;
        }
        if (success) {
            UseAtomicEnchantSuccess(pc, scroll, target, pc.getNetConnection(),
                    announceSuccess ? () -> protectionNotice(pc,
                            "순간 강렬하게 빛을내어 인챈트에 성공 하였습니다.") : null);
        } else {
            useEnchantScrollOnly(pc, scroll,
                    () -> protectionNotice(pc, "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다."));
        }
    }

    private static void protectionNotice(L1PcInstance pc, String message) {
        try {
            SC_SystemMessage.send(pc, message);
        } catch (RuntimeException failure) {
            ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                    "Protection enchant result notification failed", failure);
        }
    }

	public static void UseDurableExchange(L1PcInstance pc, L1ItemInstance input, int rewardId) {
		UseDurableExchange(pc, input, rewardId, null);
	}

	public static void UseDurableExchange(L1PcInstance pc, L1ItemInstance input, int rewardId,
			Runnable afterCommitted) {
		UseDurableExchange(pc, input, rewardId, 1, afterCommitted);
	}

	public static void UseDurableExchange(L1PcInstance pc, L1ItemInstance input, int rewardId,
			int rewardCount, Runnable afterCommitted) {
		try (l1j.server.server.model.inventory.L1InventoryTransaction tx =
				User.CheckAndSetPendingUseETCItem(pc,
						l1j.server.server.storage.CacheD.accountOrderKey("item-use:", pc.getId()))) {
			if (!tx.debit(input, 1)) return;
			if (tx.grant(rewardId, rewardCount) == null) {
				SC_ServerMessage.send(pc, 82);
				return;
			}
			tx.onFailure(() -> ItemTransactionActions.failureNotice(pc, "아이템 교환이 저장되지 않았습니다."));
			CDB.RequestUseItem(pc, tx, afterCommitted);
		} catch (RuntimeException failure) {
			ITEM_USE2_LOG.log(java.util.logging.Level.WARNING, "Item exchange prepare failed: " + pc.getId(), failure);
			ItemTransactionActions.failureNotice(pc, "아이템 교환을 처리하지 못했습니다.");
		}
	}

	public static void UseDurableTwoInput(L1PcInstance pc, L1ItemInstance catalyst,
			L1ItemInstance target, int rewardId, Runnable afterCommitted) {
		UseDurableTwoInput(pc, catalyst, target, rewardId, 1, afterCommitted);
	}

	static void UseDurableTwoInput(L1PcInstance pc, L1ItemInstance catalyst,
			L1ItemInstance target, int rewardId, int rewardCount, Runnable afterCommitted) {
		if (catalyst == null || target == null || catalyst == target || rewardCount <= 0)
			return;
		try (l1j.server.server.model.inventory.L1InventoryTransaction tx =
				User.CheckAndSetPendingUseETCItem(pc,
						l1j.server.server.storage.CacheD.accountOrderKey("item-use:", pc.getId()))) {
			if (!tx.debit(catalyst, 1) || !tx.debit(target, 1)) {
				SC_SystemMessage.send(pc, "사용할 재료가 부족합니다.");
				return;
			}
			if (tx.grant(rewardId, rewardCount) == null) {
				SC_ServerMessage.send(pc, 82);
				return;
			}
			tx.onFailure(() -> ItemTransactionActions.failureNotice(pc, "아이템 교환이 저장되지 않았습니다."));
			CDB.RequestUseItem(pc, tx, afterCommitted);
		} catch (RuntimeException failure) {
			ITEM_USE2_LOG.log(java.util.logging.Level.WARNING, "Two-input item use failed: " + pc.getId() + " / " + rewardId, failure);
			ItemTransactionActions.failureNotice(pc, "아이템 사용을 처리하지 못했습니다.");
		}
	}
}
