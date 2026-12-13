// 음식과 물약을 사용하고 포만도 및 우호도 변화를 알린다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_FLOATING_EYE;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;
import static l1j.server.server.model.item.function.PotionEffects.useCashScroll;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_CurseBlind;
import l1j.server.server.model.network.core.sc.packet.SC_Karma;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class FoodAndPotionConsumables {
    private static final Logger LOG =
            Logger.getLogger(FoodAndPotionConsumables.class.getName());

    private FoodAndPotionConsumables() {}

    private static void sendFoodNotices(User pc, String nameId,
                                         boolean blindNotice, boolean foodNotice) {
        if (blindNotice) {
            try {
                SC_CurseBlind.send(pc, 2);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Committed floating-eye food: blind notice failed", failure);
            }
            try {
                pc.showFloatingEyeToInvis();
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Committed floating-eye food: reveal sync failed", failure);
            }
        }
        if (foodNotice) {
            try {
                SC_PacketBox.send(pc, SC_PacketBox.FOOD, pc.get_food());
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Committed food: hunger packet failed", failure);
            }
            try {
                SC_ServerMessage.send(pc, 76, nameId);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Committed food: item notice failed", failure);
            }
        }
    }

    private static void sendKarmaNotices(User pc) {
        try {
            SC_Karma.send(pc);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Committed karma potion: karma packet failed", failure);
        }
        try {
            SC_SystemMessage.send(pc, pc.getName() + "님의 우호도가 향상되었습니다.");
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Committed karma potion: notice failed", failure);
        }
    }

    static ItemActionResult handleCashScroll(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        if (itemId == 30063) {
            if (!(pc.getMapId() >= 1005 && pc.getMapId() <= 1022
                    || pc.getMapId() > 6000 && pc.getMapId() < 6999)) {
                SC_ServerMessage.send(pc, 1891);

                return ItemActionResult.STOP;
            }
        }
        UseDurableConsume(pc, item, () -> {
            try {
                useCashScroll(pc, itemId);
            } finally {
                ItemActionCompletion.finishCommittedConsumable(pc, item);
            }
        });
        return ItemActionResult.STOP;
    }

    static ItemActionResult handlePotion(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        if (PotionEffects.usePotionCase(pc, item, itemId)) return ItemActionResult.STOP;
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult handleFood(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        int itemId = use.itemId();
        final int foodVolume = item.getItem().getFoodVolume() / 10;
        final String nameId = item.getItem().getNameId();
        final boolean floatingEye = itemId == 40057;
        final boolean extraFood = itemId == 210039 || itemId == 30085;
        UseDurableConsume(pc, item, () -> {
            try {
                boolean blindNotice = false;
                if (floatingEye) {
                    pc.setSkillEffect(STATUS_FLOATING_EYE, 0);
                    blindNotice = pc.isBlind();
                }
                final boolean foodNotice = pc.get_food() < 225;
                if (foodNotice) {
                    pc.set_food(pc.get_food() + 10);
                    if (extraFood) pc.set_food(pc.get_food() + 90);
                    pc.add_food(foodVolume <= 0 ? 5 : foodVolume);
                }
                sendFoodNotices(pc, nameId, blindNotice, foodNotice);
            } finally {
                ItemActionCompletion.finishCommittedConsumable(pc, item);
            }
        });
        return ItemActionResult.STOP;
    }

    static ItemActionResult handleKarmaPotion(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        if (pc.GetKarma() >= -10000000) {
            final int karmaDelta = (int) (-15000 * Config.RATE_KARMA);
            UseDurableConsume(pc, item, () -> {
                try {
                    pc.ChangeKarmaByDelta(karmaDelta);
                    sendKarmaNotices(pc);
                } finally {
                    ItemActionCompletion.finishCommittedConsumable(pc, item);
                }
            });
            return ItemActionResult.STOP;
        } else {
            SC_ServerMessage.send(pc, 79);
        }
        return ItemActionResult.COMPLETE;
    }
}
