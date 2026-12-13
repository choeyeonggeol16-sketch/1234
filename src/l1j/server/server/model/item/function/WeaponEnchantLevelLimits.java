// 무기 강화 주문서별 최대 강화 단계를 확인한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class WeaponEnchantLevelLimits {
    private WeaponEnchantLevelLimits() {}

    static ItemActionResult validate(ItemActionContext use, CEnchantOptionDB options) {
        int scrollId = use.itemId();
        if (isAttributeScroll(scrollId)) return ItemActionResult.COMPLETE;

        CItem target = use.targetItem();
        int level = target.getEnchantLevel();
        int limit = options.setting("무기인첸트");
        if (level >= limit) {
            SC_SystemMessage.send(use.player(), "무기는 +" + limit + "이상 강화할 수 없습니다.");
            return ItemActionResult.STOP;
        }
        if (target.getItem().get_safeenchant() == 0) {
            int rareLimit = options.setting("무기고급인첸트");
            if (level >= rareLimit) {
                if (scrollId == CItemId.C_SCROLL_OF_ENCHANT_WEAPON || scrollId == CItemId.ENCHANT_WEAPONA) {
                    ItemReceiptOperations.UseAtomicEnchantSuccess(use.player(), use.item(), target, use.client(), -1, null);
                } else {
                    SC_SystemMessage.send(use.player(), "무기는 +" + rareLimit + "이상 강화할 수 없습니다.");
                }
                return ItemActionResult.STOP;
            }
        }
        return ItemActionResult.COMPLETE;
    }

    private static boolean isAttributeScroll(int scrollId) {
        return scrollId >= 210064 && scrollId <= 210067
                || scrollId >= 310064 && scrollId <= 310068
                || scrollId >= 560030 && scrollId <= 560033;
    }
}
