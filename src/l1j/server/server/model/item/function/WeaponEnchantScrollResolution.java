package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.item.enchant.CEnchantOptionDB.Kind;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

import static l1j.server.server.model.item.function.EnchantmentItems.AttrEnchant;
import static l1j.server.server.model.item.function.RandomEnchantLevelEffects.RandomELevel;

final class WeaponEnchantScrollResolution {
    private WeaponEnchantScrollResolution() {}

    static ItemActionResult apply(ItemActionContext use, CEnchantOptionDB options) {
        int scrollId = use.itemId();
        L1ItemInstance target = use.targetItem();
        int weaponId = target.getItem().getItemId();
        int safe = target.getItem().get_safeenchant();
        int level = target.getEnchantLevel();

        if (scrollId == L1ItemId.C_SCROLL_OF_ENCHANT_WEAPON || scrollId == L1ItemId.ENCHANT_WEAPONA) {
            int roll = GameRandom.nextInt(100) + 1;
            if ((safe == 0 && roll <= options.setting("weaponCurseDestroyChance"))
                    || level < options.setting("weaponCurseMinimumLevel")) {
                ItemReceiptOperations.useAtomicEnchantFailure(use.player(), use.item(), target, null);
            } else {
                ItemReceiptOperations.UseAtomicEnchantSuccess(use.player(), use.item(), target, use.client(), -1, null);
            }
            return ItemActionResult.STOP;
        }
        if (scrollId >= 210064 && scrollId <= 210067) {
            AttrEnchant(use.player(), use.item(), target, options);
            return ItemActionResult.STOP;
        }
        if (scrollId >= 310064 && scrollId <= 310068 || scrollId >= 560030 && scrollId <= 560033) {
            AttributeEnchantScrolls.apply(use.player(), use.item(), target);
            return ItemActionResult.STOP;
        }

        return switch (scrollId) {
            case 68076 -> useAncientScroll(use, options, safe, level);
            case 724 -> useHeroScroll(use, options, weaponId, level);
            case 810003 -> useArtisanScroll(use, options, weaponId, safe, level);
            case 4100148 -> useExecutionScroll(use, options, level);
            default -> useStandardScroll(use, options, weaponId, safe, level);
        };
    }

    private static ItemActionResult useAncientScroll(ItemActionContext use, CEnchantOptionDB options,
                                                    int safe, int level) {
        L1PcInstance pc = use.player();
        L1ItemInstance scroll = use.item();
        L1ItemInstance target = use.targetItem();
        if (level >= options.setting(safe == 0 ? "rareweaponLevel" : "weaponLevel")) {
            SC_SystemMessage.send(pc, "더 이상 인챈이 불가능합니다.");
            return ItemActionResult.STOP;
        }

        int displayLevel = Math.max(0, level);
        int chance = options.legacyRate(safe == 0 ? "rareweapon" : "weapon", level);
        int roll = GameRandom.nextInt(100) + 1;
        boolean succeeded = roll <= chance;
        Runnable notice = () -> {
            resultNotice(pc, succeeded ? "순간 강렬하게 빛을내어 인챈트에 성공 하였습니다."
                    : "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다.");
            if (pc.isGm()) {
                resultNotice(pc, "\\fY[안전인챈: " + (safe == 0 ? 0 : 6) + "] [확률: " + roll
                        + "] [+" + displayLevel + " 무기 확률범위: 1~" + chance + "] "
                        + (succeeded ? "\\f2[성공]" : "[실패]"));
            }
        };
        if (succeeded) {
            ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, use.client(), notice);
        } else {
            ItemReceiptOperations.useEnchantScrollOnly(pc, scroll, notice);
        }
        return ItemActionResult.STOP;
    }

    private static ItemActionResult useHeroScroll(ItemActionContext use, CEnchantOptionDB options,
                                                  int weaponId, int level) {
        boolean eligible = switch (weaponId) {
            case 259, 260, 261, 262, 263, 264, 265, 266, 267,
                    315, 316, 317, 318, 319, 320, 1104, 7000136, 7000213 -> true;
            default -> false;
        };
        if (!eligible) return ItemActionResult.COMPLETE;

        L1PcInstance pc = use.player();
        if (level > options.setting("heroWeaponScrollMaximumLevel")) {
            SC_SystemMessage.send(pc, "더 이상 주 인챈트가 불가능 합니다.");
            return ItemActionResult.STOP;
        }
        if (GameRandom.nextInt(100) <= options.setting("Hero_weapon")) {
            ItemReceiptOperations.UseAtomicEnchantSuccess(pc, use.item(), use.targetItem(), use.client(),
                    () -> resultNotice(pc, "강렬하게 빛을 내어 인챈트 성공 하였습니다."));
        } else {
            ItemReceiptOperations.useAtomicEnchantFailure(pc, use.item(), use.targetItem(),
                    () -> resultNotice(pc, "강렬하게 빛났지만 인챈트에 실패 하였습니다."));
        }
        return ItemActionResult.STOP;
    }

    private static ItemActionResult useArtisanScroll(ItemActionContext use, CEnchantOptionDB options,
                                                     int weaponId, int safe, int level) {
        L1PcInstance pc = use.player();
        L1ItemInstance scroll = use.item();
        L1ItemInstance target = use.targetItem();
        if (isExcludedMaterial(target)) {
            SC_ServerMessage.send(pc, 1294);
            return ItemActionResult.COMPLETE;
        }

        int required = options.setting("artisanWeaponScrollLevel");
        if (level != required) {
            SC_SystemMessage.send(pc, "무기인챈트 +" + required + " 이하에서만 사용이 가능합니다.");
            return ItemActionResult.COMPLETE;
        }
        if (!SpecialEnchantScrolls.isOwnedScrollTarget(pc, scroll, target)) return ItemActionResult.STOP;

        int outcome = options.roll(Kind.WEAPON, use.itemId(), weaponId, safe, level);
        if (outcome == CEnchantOptionDB.MISSING_LEVEL) return missingLevel(pc);
        if (outcome != CEnchantOptionDB.UNDEFINED) {
            applyScripted(use, outcome);
        } else if (GameRandom.nextInt(100) + 1 <= options.setting("Master_Enchant")) {
            ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, use.client(), null);
        } else {
            ItemReceiptOperations.useEnchantScrollOnly(pc, scroll, () -> resultNotice(pc, 1310));
        }
        return ItemActionResult.STOP;
    }

    private static ItemActionResult useExecutionScroll(ItemActionContext use, CEnchantOptionDB options, int level) {
        L1PcInstance pc = use.player();
        L1ItemInstance scroll = use.item();
        L1ItemInstance target = use.targetItem();
        if (isExcludedMaterial(target)) {
            SC_ServerMessage.send(pc, 1294);
            return ItemActionResult.COMPLETE;
        }

        int minimum = options.setting("executionWeaponScrollMinimumLevel");
        if (level < minimum) {
            SC_SystemMessage.send(pc, "무기인챈트 +" + minimum + " 이상에서만 사용이 가능합니다.");
            return ItemActionResult.COMPLETE;
        }
        int roll = GameRandom.nextInt(100) + 1;
        if (!SpecialEnchantScrolls.isOwnedScrollTarget(pc, scroll, target)) return ItemActionResult.STOP;
        if (roll <= options.setting("executionWeaponScrollChance")) {
            ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, use.client(), null);
        }
        return ItemActionResult.STOP;
    }

    private static boolean isExcludedMaterial(L1ItemInstance target) {
        int material = target.getItem().getMaterial();
        return material == 9 || material == 18;
    }

    private static ItemActionResult useStandardScroll(ItemActionContext use, CEnchantOptionDB options,
                                                      int weaponId, int safe, int level) {
        L1PcInstance pc = use.player();
        L1ItemInstance scroll = use.item();
        L1ItemInstance target = use.targetItem();
        if ((!pc._EnchantWeaponSuccess || level < safe) && !options.hasBonus(Kind.WEAPON, weaponId, level)) {
            int outcome = options.roll(Kind.WEAPON, use.itemId(), weaponId, safe, level);
            if (outcome == CEnchantOptionDB.MISSING_LEVEL) {
                if (level >= 0) return missingLevel(pc);
            } else if (outcome != CEnchantOptionDB.UNDEFINED) {
                applyScripted(use, outcome);
                return ItemActionResult.STOP;
            }
        }

        if (level < safe) {
            ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, use.client(),
                    RandomELevel(target, use.itemId(), options), null);
        } else {
            int roll = GameRandom.nextInt(100) + 1;
            int chance = WeaponEnchantChanceCalculation.calculate(options, pc, weaponId, safe, level, roll);
            boolean forced = pc._EnchantWeaponSuccess;
            if (forced || roll < chance) {
                ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, use.client(),
                        RandomELevel(target, use.itemId(), options), forced ? () -> pc._EnchantWeaponSuccess = false : null);
            } else {
                ItemReceiptOperations.useAtomicEnchantFailure(pc, scroll, target, null);
            }
        }
        return ItemActionResult.STOP;
    }

    private static ItemActionResult missingLevel(L1PcInstance pc) {
        SC_SystemMessage.send(pc, "이 강화 단계의 확률이 설정되지 않았습니다.");
        return ItemActionResult.STOP;
    }

    private static void applyScripted(ItemActionContext use, int outcome) {
        L1PcInstance pc = use.player();
        L1ItemInstance scroll = use.item();
        L1ItemInstance target = use.targetItem();
        if (outcome == CEnchantOptionDB.DESTROY || outcome == CEnchantOptionDB.RESET) {
            ItemReceiptOperations.useAtomicEnchantFailure(pc, scroll, target,
                    outcome == CEnchantOptionDB.RESET, null);
        } else if (outcome == CEnchantOptionDB.KEEP) {
            ItemReceiptOperations.useEnchantScrollOnly(pc, scroll, () -> resultNotice(pc, 1310));
        } else {
            ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, use.client(), outcome, null);
        }
    }

    private static void resultNotice(L1PcInstance pc, String message) {
        try { SC_SystemMessage.send(pc, message); }
        catch (RuntimeException e) {
            CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING, "Weapon enchant result notification failed", e);
        }
    }

    private static void resultNotice(L1PcInstance pc, int messageId) {
        try { SC_ServerMessage.send(pc, messageId); }
        catch (RuntimeException e) {
            CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING, "Weapon enchant result notification failed", e);
        }
    }
}
