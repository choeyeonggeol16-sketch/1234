package l1j.server.server.model.item.enchant;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.storage.CacheD;

public record ItemEnchanter(int enchanterId, int itemId, int itemAmount,
        int vaporizationProbabilityByMillions, String successFormatString, String failureFormatString) {
    private static final int ROLL_TOTAL = 1_000_000;
    private static final Logger LOG = Logger.getLogger(ItemEnchanter.class.getName());

    public static boolean use(L1PcInstance pc, L1ItemInstance scroll, L1ItemInstance target) {
        if (pc == null || scroll == null || target == null
                || !pc.getInventory().HaveItemByClassId(scroll.getItemId())
                || !pc.getInventory().HaveItemByClassId(target.getItemId())) return false;

        final var options = CEnchantOptionDB.current();
        final ItemEnchanter enchanter = options.enchanter(scroll.getItemId());
        if (enchanter == null) return false;

        final ItemEnchantee recipe = options.enchantee(enchanter.enchanterId(), target.getItemId());
        if (recipe == null) {
            pc.sendPackets(String.format("%s은(는) 강화할 수 없는 아이템입니다.", target.getName()));
        } else if (scroll.getCount() < enchanter.itemAmount()) {
            pc.sendPackets(String.format("%s 사용에는 %d개가 필요합니다.", scroll.getName(), enchanter.itemAmount()));
        } else {
            enchanter.enchant(pc, scroll, target, recipe);
        }
        return true;
    }

    private void enchant(L1PcInstance pc, L1ItemInstance scroll,
            L1ItemInstance target, ItemEnchantee recipe) {
        if (pc.isItemTransferBusy() || pc.getTradeID() != 0) return;
        final var templates = CObjectDB.LoadItem();
        if (templates.getTemplate(recipe.itemId()) == null
                || templates.getTemplate(recipe.rewardItemId()) == null) {
            pc.sendPackets(String.format("%s은(는) 운영자에 의해 인챈트가 일시 중지되어 있는 상태입니다.", target.getName()));
            return;
        }
        if (scroll.getItemId() != itemId || target.getItemId() != recipe.itemId()
                || scroll.isEquipped() || target.isEquipped()
                || itemAmount <= 0 || recipe.itemAmount() <= 0 || recipe.rewardItemAmount() <= 0) return;

        final boolean success = pc._Blessleaf
                || GameRandom.isWinning(ROLL_TOTAL, recipe.enchantProbabilityByMillions());
        final boolean consumeTarget = success || vaporizationProbabilityByMillions >= ROLL_TOTAL
                || (vaporizationProbabilityByMillions > 0
                        && GameRandom.isWinning(ROLL_TOTAL, vaporizationProbabilityByMillions));
        final String targetName = target.getName();
        try (L1InventoryTransaction tx = L1InventoryTransaction.begin(pc,
                CacheD.accountOrderKey("enchant:" + pc.getId()))) {
            if (!tx.debit(scroll, itemAmount) || (consumeTarget && !tx.debit(target, recipe.itemAmount()))) return;
            if (success && tx.grant(recipe.rewardItemId(), recipe.rewardItemAmount()) == null) return;
            tx.commit(() -> {
                if (success) {
                    // Effects and guarantee consumption describe the durable outcome.
                    pc._Blessleaf = false;
                    if (successFormatString != null) {
                        String message = String.format(successFormatString, targetName);
                        if (recipe.broadcast()) {
                            String broadcast = String.format("어느 아덴 용사 님께서 %s", message);
                            SC_PacketBox.broadcastGreen(broadcast);
                            SC_SystemMessage.broadcast(broadcast);
                        }
                        pc.sendPackets(message);
                    }
                    pc.send_effect(recipe.successEffectId());
                } else {
                    if (failureFormatString != null)
                        pc.sendPackets(String.format(failureFormatString, targetName));
                    pc.send_effect(recipe.failureEffectId());
                }
            });
        } catch (RuntimeException failure) {
            pc.sendPackets("아이템 변경을 완료하지 못했습니다. 잠시 후 다시 시도해 주세요.");
            LOG.log(Level.WARNING, "Enchant preparation failed", failure);
        }
    }
}
