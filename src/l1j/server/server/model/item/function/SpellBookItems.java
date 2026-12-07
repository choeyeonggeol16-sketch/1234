package l1j.server.server.model.item.function;

import l1j.server.server.model.character.skill.acquire.CSkillBook;
import l1j.server.server.model.character.skill.acquire.CSkillAcquireDB.Book;
import l1j.server.server.model.character.skill.L1SkillId;

import l1j.server.server.model.network.core.sc.packet.SC_AddSkill;

import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.passive.PassiveLoader;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

import l1j.server.server.model.network.core.connection.CUserSocket;


import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.templates.L1Item;
import l1j.server.server.templates.L1Skills;
import l1j.server.server.utils.ItemPresentOutStream;




import static l1j.server.server.model.item.function.EnchantmentItems.*;
import static l1j.server.server.model.item.function.PotionEffects.*;
import static l1j.server.server.model.item.function.TransformationItems.*;
import static l1j.server.server.model.item.function.TowerTeleportAmulets.*;
import static l1j.server.server.model.item.function.FurniturePlacementItems.*;
import static l1j.server.server.model.item.function.SpecialEnchantScrolls.*;
import static l1j.server.server.model.item.function.WandInspectionItems.*;
import static l1j.server.server.model.item.function.CombatSkillItemEffects.*;
import static l1j.server.server.model.item.function.DogFightEnhancementItems.*;
import static l1j.server.server.model.item.function.NpcWandAndSpawnItems.*;
import static l1j.server.server.model.item.function.WarriorSkillBookItems.*;
import static l1j.server.server.model.item.function.PcRoomPassTransactions.*;
import static l1j.server.server.model.item.function.CashBuffTransactions.*;
import static l1j.server.server.model.item.function.EquipmentItemActions.*;
import static l1j.server.server.model.item.function.ChargedRewardBoxItems.*;
import static l1j.server.server.model.item.function.DurabilityRepairItems.*;
import static l1j.server.server.model.item.function.ItemReceiptOperations.*;
import static l1j.server.server.model.item.function.EnchantedBagTransactions.*;
import static l1j.server.server.model.item.function.LawfulPotionTransactions.*;
import static l1j.server.server.model.item.function.InventorySlotExpansionItems.*;
import static l1j.server.server.model.item.function.ReceiptCraftingItems.*;
import static l1j.server.server.model.item.function.RevivalScrollCraftingItems.*;
import static l1j.server.server.model.item.function.TowerCharmCraftingItems.*;
import static l1j.server.server.model.item.function.ImmuneBladeSkillItems.*;
import static l1j.server.server.model.item.function.BossSummonWandItems.*;
import static l1j.server.server.model.item.function.PetVoucherTransactions.*;
import static l1j.server.server.model.item.function.ElixirStatTransactions.*;
import static l1j.server.server.model.item.function.CombatAbilityItems.*;
import static l1j.server.server.model.item.function.DollEffectItems.*;

import static l1j.server.server.model.item.function.CreatureItemActions.*;

public final class SpellBookItems {
    private SpellBookItems() {}

    public static boolean writeRestoredTooltip(int itemId, int templateMinLevel,
            ItemPresentOutStream out) {
        return writeRestoredTooltip(itemId, templateMinLevel, 0, out);
    }

    private static boolean writeRestoredTooltip(int itemId, int templateMinLevel, int scripted,
            ItemPresentOutStream out) {
        final int skillId = AdvancedAbilityItems.restoredSpellBookSkill(itemId);
        if (skillId == 0) return false;
        final int classType = L1SkillId.restoredActiveSkillClass(skillId);
        final int minimumLevel = Math.max(templateMinLevel, CSkillBook.minimumLearningLevel(skillId));
        writeRequirements(1 << classType, minimumLevel > 1 ? minimumLevel : 0, scripted, out);
        return true;
    }

    public static final int DISPLAY_CLASS = 1;
    public static final int DISPLAY_STEP = 2;
    public static final int DISPLAY_USE_LEVEL = 4;

    /** Adds the missing native metadata using the rules for this item's ordinary use path. */
    public static boolean writeLearningTooltip(L1Item template, int scripted, ItemPresentOutStream out) {
        final int itemId = template.getItemId();
        // ExtendedItemActions checks mapped passive books before it enters general item dispatch.
        final var passive = PassiveLoader.findLoadedBook(itemId);
        if (passive != null) {
            writeRequirements(1 << passive.getClassType(), PassiveLoader.requiredLearningLevel(passive), scripted, out);
            return true;
        }

        if (writeRestoredTooltip(itemId, template.getMinLevel(), scripted, out)) return true;

        ItemLearningRule special = PassiveSkillLearningRules.ruleFor(itemId);
        if (special == null) special = SkillLearningItems.ruleFor(itemId);
        if (special != null) {
            // Supplemental items dispatch before the generic ETC template level checks.
            writeRequirements(special.tooltipClassMask(), special.tooltipMinimumLevel(), scripted, out);
            return true;
        }

        if (template.getType() != 10) return false;
        final Book family = UnlistedItemRouter.spellbookFamily(itemId);
        if (family == null && !UnlistedItemRouter.isWarriorBook(itemId)) return false;
        final var catalog = CSkillDB.getInstance().acquireDB();
        if (family == null) {
            final L1Skills skill = catalog.findWarriorBook(itemId);
            if (skill == null || skill.getSkillLevel() < 1 || skill.getSkillLevel() > 29) return false;
            writeRequirements(1 << 7, Math.max(template.getMinLevel(),
                    CSkillBook.minimumLearningLevel(skill.getSkillId())), scripted, out);
            out.writeSkillNumber(skill.getSkillNumber());
            return true;
        }

        final var matches = catalog.findBook(family, template);
        if (matches.isEmpty()) return false;
        final L1Skills skill = matches.getLast();
        final int minimum = Math.max(template.getMinLevel(), CSkillBook.minimumLearningLevel(skill.getSkillId()));
        final int level = skill.getSkillLevel();
        final boolean spiritCrystal = family == Book.ELF;

        if ((scripted & DISPLAY_STEP) == 0) {
            if (family == Book.GENERAL && level >= 1 && level <= 10) out.writeStep(level - 1);
            if (spiritCrystal && level >= 17 && level <= 23) out.writeStep(level - 17);
        }
        writeRequirements(classMask(family, level), spiritCrystal ? 0 : minimum, scripted, out);
        if (spiritCrystal) {
            final int attribute = switch (skill.getAttr()) {
                case L1Skills.ATTR_FIRE -> 1;
                case L1Skills.ATTR_WATER -> 2;
                case L1Skills.ATTR_WIND -> 3;
                case L1Skills.ATTR_EARTH -> 4;
                default -> 0;
            };
            if (attribute != 0) out.writeAttr(attribute);
        }
        out.writeSkillNumber(skill.getSkillNumber());
        if (spiritCrystal) writeRequirements(0, minimum, scripted, out);
        return true;
    }

    private static int classMask(Book family, int level) {
        return switch (family) {
            case GENERAL -> switch (level) {
                case 1 -> 159;
                case 2 -> 29;
                case 3, 4, 5, 6 -> 12;
                default -> 8;
            };
            case PRINCE -> 1;
            case KNIGHT -> 2;
            case ELF -> 4;
            case DARK_ELF -> 16;
            case DRAGON_KNIGHT -> 32;
            case ILLUSIONIST -> 64;
        };
    }

    private static void writeRequirements(int classes, int minimum, int scripted, ItemPresentOutStream out) {
        if (classes != 0 && (scripted & DISPLAY_CLASS) == 0) out.writeClass(classes);
        if (minimum > 0 && (scripted & DISPLAY_USE_LEVEL) == 0) {
            if (minimum <= 255) out.writeUseLevel(minimum);
            else out.writeRequiredText("사용 레벨 " + minimum);
        }
    }

    static void learnRestored(L1PcInstance pc, L1ItemInstance item, int skillId) {
        if (pc.HaveSkill(skillId)) {
            SC_SystemMessage.send(pc, "이미 배운 마법입니다.");
            return;
        }
        if (pc.getType() != L1SkillId.restoredActiveSkillClass(skillId) || pc.getLevel() < 1) {
            SC_SystemMessage.send(pc, "이 스킬을 배울 수 없는 직업 또는 레벨입니다.");
            return;
        }
        final L1Skills skill = CSkillDB.getInstance().getTemplate(skillId);
        if (skill == null || skill.getSkillLevel() < 1 || skill.getSkillLevel() > 29) {
            SC_SystemMessage.send(pc, "습득할 수 있는 스킬을 찾지 못했습니다.");
            return;
        }
        final int[] levels = new int[30];
        levels[skill.getSkillLevel() - 1] = skill.getId();
        CSkillBook.commitLearning(pc, item, skill, levels, 224);
    }

	public static void useSpellBook(L1PcInstance pc, L1ItemInstance item, int itemId) {
        GeneralSpellbookConsumable.useSpellBook(pc, item, itemId);
    }

	public static void useElfSpellBook(L1PcInstance pc, L1ItemInstance item, int itemId) {
        ElfSpellbookConsumable.useElfSpellBook(pc, item, itemId);
    }
	

	public static void SpellBook(L1PcInstance pc, L1ItemInstance item, boolean isLawful) {
        GeneralSpellbookLearning.SpellBook(pc, item, isLawful);
    }

	public static void SpellBook1(L1PcInstance pc, L1ItemInstance l1iteminstance, CUserSocket clientthread) {
        CSkillBook.learn(pc, l1iteminstance, Book.DARK_ELF);
    }

	public static void SpellBook2(L1PcInstance pc, L1ItemInstance l1iteminstance) {
        CSkillBook.learn(pc, l1iteminstance, Book.ELF);
    }

	public static void SpellBook3(L1PcInstance pc, L1ItemInstance l1iteminstance, CUserSocket clientthread) {
        CSkillBook.learn(pc, l1iteminstance, Book.KNIGHT);
    }

	public static void SpellBook4(L1PcInstance pc, L1ItemInstance l1iteminstance, CUserSocket clientthread) {
        CSkillBook.learn(pc, l1iteminstance, Book.PRINCE);
    }

	public static void SpellBook5(L1PcInstance pc, L1ItemInstance l1iteminstance, CUserSocket clientthread) {
        CSkillBook.learn(pc, l1iteminstance, Book.DRAGON_KNIGHT);
    }

	public static void SpellBook6(L1PcInstance pc, L1ItemInstance l1iteminstance, CUserSocket clientthread) {
        CSkillBook.learn(pc, l1iteminstance, Book.ILLUSIONIST);
    }

    /** Dispatch only; leave learning, receipts, and tooltip metadata to existing handlers. */
    static ItemActionResult useClassBook(ItemActionContext use, Book family) {
        final L1PcInstance pc = use.player();
        final L1ItemInstance item = use.item();
        final int itemId = use.itemId();
        if (family == Book.GENERAL) {
            useSpellBook(pc, item, itemId);
        } else if (family == Book.ELF) {
            useElfSpellBook(pc, item, itemId);
        } else {
            final boolean rightClass = switch (family) {
                case PRINCE -> pc.isCrown();
                case DARK_ELF -> pc.isDarkelf();
                case KNIGHT -> pc.isKnight();
                case DRAGON_KNIGHT -> pc.isDragonknight();
                case ILLUSIONIST -> pc.isBlackwizard();
                default -> false;
            };
            if (!rightClass && !pc.isGm()) {
                SC_ServerMessage.send(pc, 79);
                return ItemActionResult.COMPLETE;
            }
            final boolean allowed = switch (family) {
                case PRINCE -> (itemId == 40226 && pc.getLevel() >= 1)
                        || (itemId == 40227 && pc.getLevel() >= 1)
                        || ((itemId == 40232) && pc.getLevel() >= 1)
                        || (itemId == 40230 && pc.getLevel() >= 1)
                        || (itemId == 40229 && pc.getLevel() >= 1)
                        || (itemId == 5560 ||itemId == 3000090 || itemId == 3000089 && pc.getLevel() >= 1);
                case DARK_ELF -> (itemId >= 40265 && itemId <= 40269 && pc.getLevel() >= 1)
                        || (((itemId == 40270) || (itemId >= 40272 && itemId <= 40274) && pc.getLevel() >= 1))
                        || (itemId >= 40275 && itemId <= 40278 && pc.getLevel() >= 1)
                        || (itemId == 5559 && pc.getLevel() >= 1)
                        || ((itemId == 4100103 || itemId == 4100104) && pc.getLevel() >= 1)
                        || ((itemId == 4100105) && pc.getLevel() >= 1);
                case KNIGHT -> (itemId == 40165 && pc.getLevel() >= 1)
                        || (itemId == 40164 && pc.getLevel() >= 1)
                        || ((itemId == 40166) && pc.getLevel() >= 1)
                        || (itemId == 4100101 && pc.getLevel() >= 1)
                        || (itemId == 41148 && pc.getLevel() >= 1)
                        || (itemId == 4100102 || itemId == 3000092 && pc.getLevel() >= 1);
                case DRAGON_KNIGHT -> (itemId >= 210020 && itemId <= 210023 && pc.getLevel() >= 1)
                        || (itemId >= 210024 && itemId <= 210031 && pc.getLevel() >= 1)
                        || (itemId >= 210032 && itemId <= 210034 && pc.getLevel() >= 1)
                        || (itemId == 4100106 && pc.getLevel() >= 1);
                case ILLUSIONIST -> (itemId >= 210000 && itemId <= 210004 && pc.getLevel() >= 1)
                        || (((itemId >= 210005 && itemId <= 210007) || (itemId == 210009)) && pc.getLevel() >= 1)
                        || (((itemId >= 210010 && itemId <= 210012) || (itemId == 210014))&& pc.getLevel() >= 1)
                        || (itemId >= 210015 && itemId <= 210019 && pc.getLevel() >= 1)
                        || (itemId == 4100109 && pc.getLevel() >= 1)
                        || (itemId == 3000096 && pc.getLevel() >= 1)
                        || (itemId == 5618 && pc.getLevel() >= 1)
                        || (itemId == 5617 && pc.getLevel() >= 1);
                default -> false;
            };
            if (allowed) {
                CSkillBook.learn(pc, item, family);
            } else {
                SC_ServerMessage.send(pc, 312);
            }
        }
        return ItemActionResult.COMPLETE;
    }

    static ItemActionResult useWarriorBook(ItemActionContext use) {
        final L1PcInstance pc = use.player();
        final L1ItemInstance item = use.item();
        final int itemId = use.itemId();
        if (pc.isWarrior()) {
            final boolean active = (itemId == 210121 && pc.getLevel() >= 1)
                    || (itemId == 210129 && pc.getLevel() >= 1)
                    || (itemId == 210130 || itemId == 210123 && pc.getLevel() >= 1)
                    || (itemId == 210131 || itemId == 210125 && pc.getLevel() >= 1)
                    || (itemId == 3000094 && pc.getLevel() >= 1);
            전사스킬(pc, item, !active);
        }
        return ItemActionResult.COMPLETE;
    }

}
