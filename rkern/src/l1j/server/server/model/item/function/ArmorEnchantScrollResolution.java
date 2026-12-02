package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.EnchantmentItems.enchant_bless_orim;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_insignia;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_insignia1;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_roomtis;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_roomtis1;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_sentence;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_sentence1;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_should;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_snapper;
import static l1j.server.server.model.item.function.EnchantmentItems.enchant_snapper1;
import static l1j.server.server.model.item.function.RandomEnchantLevelEffects.RandomELevel;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.L1ItemId;
import l1j.server.server.model.item.enchant.CEnchantOptionDB;
import l1j.server.server.model.item.enchant.CEnchantOptionDB.Kind;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Armor;
import l1j.server.server.utils.CommonUtil;

/** Resolves armor and accessory scroll results before submitting the inventory receipt. */
final class ArmorEnchantScrollResolution {
    private ArmorEnchantScrollResolution() {}

    private static void resultNotice(L1PcInstance pc, String message) {
        try { SC_SystemMessage.send(pc, message); }
        catch (RuntimeException e) {
            CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                    "Armor enchant result notification failed", e);
        }
    }

    static ItemActionResult apply(ItemActionContext use, CEnchantOptionDB options) {
        L1PcInstance pc = use.player();
        CUserSocket client = use.client();
        L1ItemInstance item = use.item();
        L1ItemInstance targetItem = use.targetItem();
        int itemId = use.itemId();
        int safe_enchant = ((L1Armor) targetItem.getItem()).get_safeenchant();
        int armorId = targetItem.getItem().getItemId();
        Kind kind = ArmorEnchantChanceCalculation.kindFor(targetItem.getItem().getType());
        int enchant_level = targetItem.getEnchantLevel();
        // BEGIN_ORIGINAL_ARMORENCHANTSCROLLRESOLUTION
            if (itemId == L1ItemId.C_SCROLL_OF_ENCHANT_ARMOR || itemId == L1ItemId.Inadril_T_ScrollC
                    || itemId == L1ItemId.ENCHANT_ARMOR || itemId == L1ItemId.Inadril_T_ScrollB3
                    || itemId == L1ItemId.B_SCROLL_OF_ENCHANT_ARMOR5) {

                final int roll = GameRandom.nextInt(100) + 1;
                if ((safe_enchant == 0 && roll <= options.setting("armorCurseFailure")) || enchant_level < -1) {
                    ItemReceiptOperations.useAtomicEnchantFailure(pc, item, targetItem, null);
                } else {
                    ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client, -1, null);
                }
                return ItemActionResult.STOP;
            } else if (itemId == 810013) {
                int result = options.roll(kind, itemId, armorId, safe_enchant, enchant_level);
                if (result == CEnchantOptionDB.UNDEFINED
                        || (result == CEnchantOptionDB.MISSING_LEVEL && enchant_level < 0)) {
                    enchant_bless_orim(pc, item, targetItem, options);
                } else if (result == CEnchantOptionDB.MISSING_LEVEL) {
                    SC_ServerMessage.send(pc, 79);
                } else {
                    applyScriptedResult(pc, item, targetItem, client, result);
                }
                return ItemActionResult.STOP;
            } else if (itemId == 3000428) {
                enchant_snapper(pc, item, targetItem, options);
                return ItemActionResult.STOP;
            } else if (itemId == 3000430) {
                enchant_roomtis(pc, item, targetItem, options);
                return ItemActionResult.STOP;
            } else if (itemId == 3000546) {
                enchant_insignia(pc, item, targetItem, options);
                return ItemActionResult.STOP;
            } else if (itemId == 3000547) {
                enchant_sentence(pc, item, targetItem, options);
                return ItemActionResult.STOP;

            } else if (itemId == 4000428) {
                enchant_snapper1(pc, item, targetItem, options);
                return ItemActionResult.STOP;
            } else if (itemId == 4000430) {
                enchant_roomtis1(pc, item, targetItem, options);
                return ItemActionResult.STOP;
            } else if (itemId == 4000546) {
                enchant_insignia1(pc, item, targetItem, options);
                return ItemActionResult.STOP;
            } else if (itemId == 4000547) {
                enchant_sentence1(pc, item, targetItem, options);
                return ItemActionResult.STOP;

            } else if (itemId == 4100034) {
                enchant_should(pc, item, targetItem, options);
                return ItemActionResult.STOP;

            } else if (itemId == 98077) {
                if (targetItem != null && targetItem.getItem().getType2() == 2 && ( targetItem.getItem().getItemId() == 123111 ||
                             targetItem.getItem().getItemId() == 123112 ||  targetItem.getItem().getItemId() == 123113) ) {
                    if (enchant_level >= options.setting("할파스갑옷")) {
                        SC_SystemMessage.send(pc, "더 이상 인챈이 불가능합니다.");
                        return ItemActionResult.STOP;
                    }
                    if (GameRandom.isWinning(100, options.legacyRate("할파스갑옷인챈", enchant_level))) {
                        ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client,
                                () -> resultNotice(pc, "순간 강렬하게 빛을 내어 인챈트에 성공 하였습니다."));
                        return ItemActionResult.STOP;
                    } else {
                        ItemReceiptOperations.UseDurableConsume(pc, item, () -> {
                            ItemActionCompletion.finishCommittedConsumable(pc, item);
                            resultNotice(pc, "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다.");
                        });
                        return ItemActionResult.STOP;
                    }
                }
            } else if (itemId == 68077) {
                if (targetItem != null && targetItem.getItem().getType2() == 2) {
                    if (enchant_level >= options.setting("armorLevel")) {
                        SC_SystemMessage.send(pc, "더 이상 인챈이 불가능합니다.");
                        return ItemActionResult.STOP;
                    }
                    if (targetItem.getItem().getType2() == 2 && (targetItem.getItem().getItemId() == 123111 ||
                             targetItem.getItem().getItemId() == 123112 || targetItem.getItem().getItemId() == 123113)) {
                        SC_SystemMessage.send(pc, "할파스 갑옷 종류는 강화 할 수 없습니다.");
                        return ItemActionResult.STOP;
                    }

                    int dice = options.legacyRate(safe_enchant == 0 ? "armor1" : "armor", enchant_level);
                    if (GameRandom.isWinning(100, dice)) {
                        ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client,
                                () -> resultNotice(pc, "순간 강렬하게 빛을내어 인챈트에 성공 하였습니다."));
                        return ItemActionResult.STOP;
                    } else {
                        ItemReceiptOperations.UseDurableConsume(pc, item, () -> {
                            ItemActionCompletion.finishCommittedConsumable(pc, item);
                            resultNotice(pc, "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다.");
                        });
                        return ItemActionResult.STOP;
                    }

                }
            } else if (itemId == 3000380) {
                if (targetItem != null) {
                    if (enchant_level >= options.setting("accessoryLevel")) {
                        SC_SystemMessage.send(pc, "더 이상 인챈이 불가능합니다.");
                        return ItemActionResult.STOP;
                    }
                    CommonUtil.random(100);
                    int enchant = options.legacyRateIndex("accessory", enchant_level);
                    int chance = options.legacyRate("accessory", enchant);
                    int rnd = GameRandom.nextInt(100) + 1;
                    if (rnd <= chance) {
                        ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client, () -> {
                            resultNotice(pc, "순간 강렬하게 빛을내어 인챈트에 성공 하였습니다.");
                            if (pc.isGm()) resultNotice(pc, "\\fY[확률: " + rnd + "] [+" + enchant
                                    + " 악세 확률범위: 1~" + chance + "] \\f2[성공]");
                        });
                    } else {
                        ItemReceiptOperations.UseDurableConsume(pc, item, () -> {
                            ItemActionCompletion.finishCommittedConsumable(pc, item);
                            resultNotice(pc, "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다.");
                            if (pc.isGm()) resultNotice(pc, "\\fY[확률: " + rnd + "] [+" + enchant
                                    + " 악세 확률범위: 1~" + chance + "] [실패]");
                        });
                    }
                    return ItemActionResult.STOP;
                }
            } else if (itemId == 4000518) {
                if (targetItem != null) {

                    if (enchant_level >= options.setting("accessorytest1")) {
                        SC_SystemMessage.send(pc, "해당 인챈 이하의 고대의 룬 에만 사용 가능합니다.");
                        return ItemActionResult.STOP;
                    }

                    if (GameRandom.isWinning(100, options.legacyRate("ancient2", enchant_level))) {
                        ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client,
                                () -> resultNotice(pc, "순간 강렬하게 빛을내어 인챈트에 성공 하였습니다."));
                        return ItemActionResult.STOP;
                    } else {
                        ItemReceiptOperations.UseDurableConsume(pc, item, () -> {
                            ItemActionCompletion.finishCommittedConsumable(pc, item);
                            resultNotice(pc, "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다.");
                        });
                        return ItemActionResult.STOP;
                    }
                }

            } else if (itemId == 3000518) {
                if (targetItem != null) {

                    if (enchant_level >= options.setting("accessorytest")) {
                        SC_SystemMessage.send(pc, "해당 인챈 이하의 할파스의 룬 에만 사용 가능합니다.");
                        return ItemActionResult.STOP;
                    }

                    int enchant = options.legacyRateIndex("ancient", enchant_level);
                    if (GameRandom.isWinning(100, options.legacyRate("ancient", enchant))) {
                        ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client, () -> {
                            resultNotice(pc, "순간 강렬하게 빛을내어 인챈트에 성공 하였습니다.");
                            if (pc.isGm()) resultNotice(pc, targetItem.getName() + " \\f:확률: " + options.legacyRate("ancient1", enchant));
                        });
                    } else {
                        ItemReceiptOperations.UseDurableConsume(pc, item, () -> {
                            ItemActionCompletion.finishCommittedConsumable(pc, item);
                            resultNotice(pc, "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다.");
                            if (pc.isGm()) resultNotice(pc, targetItem.getName() + " \\f:확률: " + options.legacyRate("ancient1", enchant));
                        });
                    }
                    return ItemActionResult.STOP;
                }
            } else if (itemId == 3000517) {
                if (targetItem != null) {

                    if (enchant_level >= options.setting("accessorytest")) {
                        SC_SystemMessage.send(pc, "해당 인챈 이하의 할파스의 룬 에만 사용 가능합니다.");
                        return ItemActionResult.STOP;
                    }

                    if (GameRandom.isWinning(100, options.legacyRate("ancient1", enchant_level))) {
                        ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client, () -> {
                            resultNotice(pc, "순간 강렬하게 빛을내어 인챈트에 성공 하였습니다.");
                            if (pc.isGm()) resultNotice(pc, targetItem.getName() + " \\f:확률: " + options.legacyRate("ancient1", enchant_level));
                        });
                        return ItemActionResult.STOP;
                    } else {
                        // Halpha rune failure destroys the scroll AND the rune.
                        // The old two separate removeItem() calls could commit
                        // only one deletion after a database failure. Debit both
                        // exact objects in one existing CacheD receipt instead.
                        final String destroyedName = targetItem.getName();
                        final boolean gm = pc.isGm();
                        final int chance = options.legacyRate("ancient1", enchant_level);
                        ItemReceiptOperations.UseDurableConsumeTwoInput(pc, item, targetItem, () -> {
                            // The original scroll may no longer have an inventory row.
                            // Start the item delay only after successful commit.
                            ItemActionCompletion.finishCommittedConsumable(pc, item);
                            try {
                                SC_SystemMessage.send(pc, "한 순간 강렬하게 빛났지만 인챈트에 실패 하였습니다.");
                            } catch (RuntimeException notifyFailure) {
                                CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                                        "Halpha rune failure notification failed", notifyFailure);
                            }
                            if (gm) {
                                try {
                                    SC_SystemMessage.send(pc, destroyedName + " \\f:확률: " + chance);
                                } catch (RuntimeException notifyFailure) {
                                    CreatureItemActions.ITEM_USE2_LOG.log(java.util.logging.Level.WARNING,
                                            "Halpha rune GM notification failed", notifyFailure);
                                }
                            }
                        });
                        return ItemActionResult.STOP;
                    }

                }
            } else {
                if ((!pc._EnchantArmorSuccess || enchant_level < safe_enchant)
                        && !options.hasBonus(kind, armorId, enchant_level)) {
                    int result = options.roll(kind, itemId, armorId, safe_enchant, enchant_level);
                    if (result == CEnchantOptionDB.MISSING_LEVEL) {
                        if (enchant_level >= 0) {
                            SC_ServerMessage.send(pc, 79);
                            return ItemActionResult.STOP;
                        }
                    } else if (result != CEnchantOptionDB.UNDEFINED) {
                        applyScriptedResult(pc, item, targetItem, client, result);
                        return ItemActionResult.STOP;
                    }
                }
                if (enchant_level < safe_enchant) {
                    ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client,
                            RandomELevel(targetItem, itemId, options), null);
                    return ItemActionResult.STOP;
                }
                final int roll = GameRandom.nextInt(100) + 1;
                final int chance = ArmorEnchantChanceCalculation.calculate(
                        options, pc, targetItem, armorId, kind, enchant_level, roll);

                if (pc._EnchantArmorSuccess) {
                    ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client,
                            RandomELevel(targetItem, itemId, options), () -> pc._EnchantArmorSuccess = false);
                } else if (roll < chance) {
                    final int randomLevel = RandomELevel(targetItem, itemId, options);
                    final boolean limitedStep = (enchant_level >= 0 && armorId >= 22000 && armorId <= 22003)
                            || (armorId >= 22254 && armorId <= 22256) || armorId == 22252 || armorId == 20190
                            || (enchant_level >= 1 && armorId == 900188) || armorId == 900121
                            || armorId == 900123 || armorId == 900189
                            || (enchant_level >= 6 && ((armorId >= 900025 && armorId <= 900028)
                                    || (armorId >= 900011 && armorId <= 900018)));
                    ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client,
                            limitedStep ? 1 : randomLevel, null);
                } else if (enchant_level >= 9 && roll < chance * 2) {
                    ItemReceiptOperations.useEnchantScrollOnly(pc, item,
                            () -> SC_ServerMessage.send(pc, 160, targetItem.getLogName(), "$245", "$248"));
                } else if (itemId == 810012 && enchant_level != 0) {
                    ItemReceiptOperations.UseAtomicEnchantSuccess(pc, item, targetItem, client, -1, null);
                } else if (itemId == 810012) {
                    ItemReceiptOperations.useEnchantScrollOnly(pc, item, null);
                } else {
                    ItemReceiptOperations.useAtomicEnchantFailure(pc, item, targetItem, null);
                }
                return ItemActionResult.STOP;
            }
        // END_ORIGINAL_ARMORENCHANTSCROLLRESOLUTION
        return ItemActionResult.COMPLETE;
    }

    private static void applyScriptedResult(L1PcInstance pc, L1ItemInstance scroll,
            L1ItemInstance target, CUserSocket client, int result) {
        switch (result) {
            case CEnchantOptionDB.KEEP -> {
                if (scroll.getItemId() == 810013) {
                    ItemReceiptOperations.UseProtectionEnchant(pc, scroll, target, false, true);
                } else if (scroll.getItemId() == 810012 && target.getEnchantLevel() == 0) {
                    ItemReceiptOperations.useEnchantScrollOnly(pc, scroll, null);
                } else {
                    ItemReceiptOperations.useEnchantScrollOnly(pc, scroll, () ->
                            SC_ServerMessage.send(pc, 160, target.getLogName(), "$245", "$248"));
                }
            }
            case CEnchantOptionDB.DESTROY, CEnchantOptionDB.RESET ->
                    ItemReceiptOperations.useAtomicEnchantFailure(pc, scroll, target,
                            result == CEnchantOptionDB.RESET, null);
            default -> {
                if (scroll.getItemId() == 810013 && result == 1) {
                    ItemReceiptOperations.UseProtectionEnchant(pc, scroll, target, true, true);
                } else {
                    ItemReceiptOperations.UseAtomicEnchantSuccess(pc, scroll, target, client, result, null);
                }
            }
        }
    }

}
