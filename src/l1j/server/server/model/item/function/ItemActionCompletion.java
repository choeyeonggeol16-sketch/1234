// 아이템 사용 후 수량과 충전 상태를 알리고 대기 시간을 적용한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.item.ItemTime;
import l1j.server.server.templates.CEtcItem;

final class ItemActionCompletion {
    private static final Logger LOG =
            Logger.getLogger(ItemActionCompletion.class.getName());
    private ItemActionCompletion() {}

    private static void notifyItemState(User pc, CItem item, int column) {
        try {
            pc.getInventory().updateItem(item, column);
        } catch (RuntimeException notificationFailure) {
            if (notificationFailure instanceof IllegalStateException
                    && "Item mutation refused while CacheD transfer pending".equals(notificationFailure.getMessage()))
                throw notificationFailure;
            LOG.log(Level.WARNING,
                    "Item completion notification failed", notificationFailure);
        }
    }

    static void finishCommittedConsumable(User pc, CItem input) {
        if (input.getItem().getType2() == 0
                && ((CEtcItem) input.getItem()).get_delayEffect() > 0) {
            CItem live = pc.getInventory().GetByServerID(input.getId());
            if (live == input) {
                final ItemTime oldLastUsed = live.GetLastUsedValue();
                live.SetLastUsedMillis(System.currentTimeMillis());
                try {
                    pc.getInventory().saveItem(live, CUserInventory.COL_DELAY_EFFECT);
                } catch (RuntimeException submissionFailure) {
                    live.SetLastUsedValue(oldLastUsed);
                    throw submissionFailure;
                }
                notifyItemState(pc, live, CUserInventory.COL_DELAY_EFFECT);
            }
        }
        pc.getSharedReuseDelaysOfItems().UseDelayShareItem(input);
    }

    static void finish(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        boolean isDelayEffect = use.delayEffect();
        if (isDelayEffect && pc.getInventory().GetByServerID(item.getId()) == item) {
            if (itemId == 410008 || itemId == 40414 || itemId == 700012 || itemId == 30043 || itemId == 30045
                     || itemId == 30026 || itemId == 4100131 || itemId == 4100132) {
                final int chargeCount = item.getChargeCount();
                if (chargeCount <= 1) {
                    if (pc.getInventory().DeleteItemAmount(item, 1) != 1) return;
                    item.setChargeCount(0);
                } else {
                    item.setChargeCount(chargeCount - 1);
                    final ItemTime oldLastUsed = item.GetLastUsedValue();
                    item.SetLastUsedMillis(System.currentTimeMillis());
                    try {
                        pc.getInventory().saveItem(item,
                                CUserInventory.COL_CHARGE_COUNT | CUserInventory.COL_DELAY_EFFECT);
                    } catch (RuntimeException submissionFailure) {
                        item.setChargeCount(chargeCount);
                        item.SetLastUsedValue(oldLastUsed);
                        throw submissionFailure;
                    }
                    notifyItemState(pc, item, CUserInventory.COL_CHARGE_COUNT);
                }
            } else {
                final ItemTime oldLastUsed = item.GetLastUsedValue();
                item.SetLastUsedMillis(System.currentTimeMillis());
                try {
                    pc.getInventory().saveItem(item, CUserInventory.COL_DELAY_EFFECT);
                } catch (RuntimeException submissionFailure) {
                    item.SetLastUsedValue(oldLastUsed);
                    throw submissionFailure;
                }
                notifyItemState(pc, item, CUserInventory.COL_DELAY_EFFECT);
            }
        }
        pc.getSharedReuseDelaysOfItems().UseDelayShareItem(item);
    }
}
