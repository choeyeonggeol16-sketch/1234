// 오림의 주문서로 강화할 수 있는 한도를 확인하고 강화한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.inventory.EquipmentTraits;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class OrimProtectionScrolls {
    private static final int ORIM_SCROLL = 810012;
    private static final int BLESSED_ORIM_SCROLL = 810013;
    private static final int MAX_ENCHANT = 9;

    private OrimProtectionScrolls() {}

    static boolean isOrimScroll(int itemId) {
        return itemId == ORIM_SCROLL || itemId == BLESSED_ORIM_SCROLL;
    }

    static ItemActionResult apply(ItemActionContext use, CEnchantOptionDB options) {
        final var pc = use.player();
        final var scroll = use.item();
        final var target = use.targetItem();
        final var template = target.getItem();
        if (!EquipmentTraits.usesStandardAccessoryProgression(template)) {
            SC_ServerMessage.send(pc, 79);
            return ItemActionResult.STOP;
        }

        final int level = target.getEnchantLevel();
        if (level >= MAX_ENCHANT) {
            SC_SystemMessage.send(pc, "오림의 주문서로는 +9까지만 강화할 수 있습니다.");
            return ItemActionResult.STOP;
        }

        final boolean blessed = use.itemId() == BLESSED_ORIM_SCROLL;
        final boolean forced = !blessed && pc._EnchantArmorSuccess;
        final int result = forced ? 1 : options.roll(CEnchantOptionDB.Kind.ACCESSORY,
                use.itemId(), target.getItemId(), template.get_safeenchant(), Math.max(0, level));
        if (blessed && (result == 1 || result == CEnchantOptionDB.KEEP)) {
            ItemReceiptOperations.UseProtectionEnchant(pc, scroll, target, result == 1, true);
        } else if (result == 1 || (!blessed && result == -1 && level > 0)) {
            ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, use.client(), result,
                    forced ? () -> pc._EnchantArmorSuccess = false : null);
        } else if (!blessed && (result == CEnchantOptionDB.KEEP || result == -1)) {
            ItemReceiptOperations.useEnchantScrollOnly(pc, scroll,
                    () -> SC_ServerMessage.send(pc, 160, target.getLogName(), "$245", "$248"));
        } else {
            SC_ServerMessage.send(pc, 79);
        }
        return ItemActionResult.STOP;
    }
}
