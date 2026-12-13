// 대상 장비의 소유 여부를 확인하고 무기나 방어구를 강화한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.item.enchant.CEnchantOptionDB;

final class EnchantScrollActions {
    private EnchantScrollActions() {}

    private static boolean owned(ItemActionContext use) {
        return SpecialEnchantScrolls.isOwnedScrollTarget(
                use.player(), use.item(), use.targetItem());
    }

    static ItemActionResult useWeapon(ItemActionContext use) {
        if (!owned(use)) return ItemActionResult.STOP;
        ItemActionResult result = WeaponEnchantTargetRules.validate(use);
        if (result == ItemActionResult.STOP) return result;
        final CEnchantOptionDB options = CEnchantOptionDB.current();
        result = WeaponEnchantLevelLimits.validate(use, options);
        if (result == ItemActionResult.STOP) return result;
        return WeaponEnchantScrollResolution.apply(use, options);
    }

    static ItemActionResult useArmor(ItemActionContext use) {
        if (!owned(use)) return ItemActionResult.STOP;
        final CEnchantOptionDB options = CEnchantOptionDB.current();
        ItemActionResult result = ArmorEnchantTargetRules.validate(use, options);
        if (result == ItemActionResult.STOP) return result;
        if (OrimProtectionScrolls.isOrimScroll(use.itemId())) return OrimProtectionScrolls.apply(use, options);
        result = ArmorEnchantLevelLimits.validate(use, options);
        if (result == ItemActionResult.STOP) return result;
        return ArmorEnchantScrollResolution.apply(use, options);
    }
}
