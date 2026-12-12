package l1j.server.server.model.item.assembly;

import java.util.Arrays;

import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.combat.titan.TitanProcEngine;
import l1j.server.server.model.character.effect.poison.PoisonEffect;
import l1j.server.server.model.character.scheduler.CRegenController;
import l1j.server.server.model.inventory.CSetItem;
import l1j.server.server.model.inventory.EquipmentEnchantOptions;
import l1j.server.server.model.inventory.EquipmentTraits;
import l1j.server.server.model.inventory.CUserEquipment;
import l1j.server.server.model.item.EquipmentBlessing;
import l1j.server.server.model.item.ItemEffectRegistry;
import l1j.server.server.model.item.ItemStat;
import l1j.server.server.model.item.function.ItemBonusHooks;
import l1j.server.server.model.item.proc.CItemTriggerSkill;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Definition;
import l1j.server.server.model.item.proc.CItemTriggerSkill.Kind;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic;
import l1j.server.server.templates.L1Item;
import l1j.server.server.utils.ItemPresentOutStream;
import l1j.server.server.utils.eKind;

/** Builds weapon, armor and accessory tooltips from the equipped stat definitions. */
final class EquipmentOptionPresentation {
    private static final int WINDBLADE_DAGGER_ID = 12;
    private static final int LIFE_DAGGER_ID = 203020;
    private static final int NO_MAX_LEVEL_MARKER = 99;

    private enum Line {
        STR(8),
        DEX(9),
        CON(10),
        WIS(11),
        INT(12),
        CHARISMA(13, ItemStat.CHARISMA),
        HP(14, ItemStat.MAX_HP),
        MR(15, ItemStat.MR),
        SP(17, ItemStat.SP),
        BOW_HIT(24, ItemStat.BOW_HIT),
        FIRE(27),
        WATER(28),
        WIND(29),
        EARTH(30),
        MP(32, ItemStat.MAX_MP),
        BOW_DAMAGE(35, ItemStat.BOW_DMG, ItemStat.BOW_DAMAGE_UP),
        EXP(36),
        HPR(37),
        MPR(38, ItemStat.MPR),
        MAGIC_HIT(40, ItemStat.MAGIC_HIT),
        MELEE_DAMAGE(47, ItemStat.DMG_RATE, ItemStat.MELEE_DAMAGE_UP),
        HIT(48, ItemStat.HIT),
        MAGIC_CRITICAL(50, ItemStat.BASE_MAGIC_CRITICAL, ItemStat.MAGIC_CRITICAL_RATE),
        PVP_DAMAGE(59, ItemStat.PVP_DMG),
        PVP_REDUCTION(60, ItemStat.PVP_DMG_RED),
        REDUCTION(63, ItemStat.DMG_RED),
        ABSOLUTE_MP_RECOVERY(88),
        MAGIC_DODGE(89, ItemStat.MAGIC_DODGE),
        WEIGHT(90, ItemStat.WEIGHT),
        EVASION(93, ItemStat.EVASION),
        REDUCTION_IGNORE(97, ItemStat.DMG_RED_IGNORE, ItemStat.PVP_ARMOR_DR_IGNORE),
        BOW_CRITICAL(99, ItemStat.BOW_CRITICAL_RATE),
        MELEE_CRITICAL(100, ItemStat.MELEE_CRITICAL_RATE),
        TITAN_HP_THRESHOLD(102),
        BLESS_EFFICIENCY(116, ItemStat.BLESS_CONSUMO),
        ABILITY_RESIST(117, ItemStat.ABILITY_RESIS),
        SPIRIT_RESIST(118, ItemStat.SPIRIT_RESIS),
        DRAGON_RESIST(119, ItemStat.DRAGON_SPELL_RESIS),
        FEAR_RESIST(120, ItemStat.FEAR_RESIS),
        ALL_RESIST(121, ItemStat.ALL_RESIS),
        ABILITY_PIERCE(122, ItemStat.ABILITY_PLERCE),
        SPIRIT_PIERCE(123, ItemStat.SPIRIT_PLERCE),
        DRAGON_PIERCE(124, ItemStat.DRAGON_SPELL_PLERCE),
        FEAR_PIERCE(125, ItemStat.FEAR_PLERCE),
        ALL_PIERCE(126, ItemStat.ALL_PLERCE);

        final int opcode;
        final ItemStat[] bonuses;

        Line(int opcode, ItemStat... bonuses) {
            this.opcode = opcode;
            this.bonuses = bonuses;
        }

        long base(L1ItemInstance item, L1PcInstance owner, boolean weapon, boolean ranged) {
            final L1Item template = item.getItem();
            return switch (this) {
                case STR -> template.get_addstr();
                case DEX -> template.get_adddex();
                case CON -> template.get_addcon();
                case WIS -> template.get_addwis();
                case INT -> template.get_addint();
                case CHARISMA -> template.get_addcha();
                case HP -> template.get_addhp();
                case MP -> template.get_addmp();
                case MR -> (long) item.getMr() + (owner != null && owner.isElf()
                        ? EquipmentTraits.forItem(item.getItemId()).elfMr() : 0);
                case SP -> template.get_addsp();
                case HPR -> template.get_addhpr();
                case MPR -> template.get_addmpr();
                case HIT -> (long) template.getHitRate() + (weapon && !ranged ? template.getHitModifier() : 0);
                case BOW_HIT -> (long) template.getBowHitRate() + (ranged ? template.getHitModifier() : 0);
                case MELEE_DAMAGE -> (long) template.getDmgRate() + (weapon && !ranged ? template.getDmgModifier() : 0);
                case BOW_DAMAGE -> (long) template.getBowDmgRate() + (ranged ? template.getDmgModifier() : 0);
                case FIRE -> template.get_defense_fire();
                case WATER -> template.get_defense_water();
                case WIND -> template.get_defense_wind();
                case EARTH -> template.get_defense_earth();
                case EXP -> ItemBonusHooks.equipmentExperiencePercent(item);
                case REDUCTION -> template.get_damage_reduction();
                case ABSOLUTE_MP_RECOVERY -> CItemTriggerSkills.isValakasArmorItem(item.getItemId())
                        ? CRegenController.VALAKAS_MP_REGEN_AMOUNT : 0;
                case WEIGHT -> template.getWeightReduction();
                case MAGIC_HIT -> template.getMagicHitup();
                case MAGIC_DODGE, EVASION, REDUCTION_IGNORE, MAGIC_CRITICAL -> 0;
                case TITAN_HP_THRESHOLD -> item.getItemId() == TitanProcEngine.TITAN_WEAPON_ID
                        ? TitanProcEngine.TITAN_WEAPON_HP_THRESHOLD_BONUS : 0;
                case MELEE_CRITICAL -> template.get_melee_critical_probability();
                case BOW_CRITICAL -> template.get_missile_critical_probability();
                case PVP_DAMAGE -> template.get_regist_PVPweaponTotalDamage();
                case PVP_REDUCTION -> template.get_regist_calcPcDefense();
                case BLESS_EFFICIENCY -> template.get_addeinhasadper();
                case ABILITY_RESIST -> template.getSpecialStats().getResist(eKind.ABILITY);
                case SPIRIT_RESIST -> template.getSpecialStats().getResist(eKind.SPIRIT);
                case DRAGON_RESIST -> template.getSpecialStats().getResist(eKind.DRAGON_SPELL);
                case FEAR_RESIST -> template.getSpecialStats().getResist(eKind.FEAR);
                case ALL_RESIST -> template.getSpecialStats().getResist(eKind.ALL);
                case ABILITY_PIERCE -> template.getSpecialStats().getPierce(eKind.ABILITY);
                case SPIRIT_PIERCE -> template.getSpecialStats().getPierce(eKind.SPIRIT);
                case DRAGON_PIERCE -> template.getSpecialStats().getPierce(eKind.DRAGON_SPELL);
                case FEAR_PIERCE -> template.getSpecialStats().getPierce(eKind.FEAR);
                case ALL_PIERCE -> template.getSpecialStats().getPierce(eKind.ALL);
            };
        }

    }

    private static final Line[] LINES = Line.values();
    private static final int STAT_COUNT = ItemStat.values().length;
    private static final ThreadLocal<Scratch> SCRATCH = ThreadLocal.withInitial(Scratch::new);

    private static final class Scratch {
        final int[] bonuses = new int[STAT_COUNT];
        boolean inUse;
    }

    private EquipmentOptionPresentation() {}

    static void write(L1ItemInstance item, L1PcInstance owner, ItemPresentOutStream out, boolean compact) {
        final Scratch cached = SCRATCH.get();
        final Scratch scratch = cached.inUse ? new Scratch() : cached;
        scratch.inUse = true;
        try {
            Arrays.fill(scratch.bonuses, 0);
            writeEquipment(item, owner, out, compact, scratch.bonuses);
        } finally {
            scratch.inUse = false;
        }
    }

    private static void writeEquipment(L1ItemInstance item, L1PcInstance owner, ItemPresentOutStream out,
            boolean compact, int[] bonuses) {
        final L1Item template = item.getItem();
        final int itemId = template.getItemId();
        final boolean weapon = template.getType2() == 1;
        final int enchant = item.getEnchantLevel();
        final int acIndex = ItemStat.AC.ordinal();
        int enchantAc = EquipmentEnchantOptions.collectTooltipModifiers(item, owner, bonuses);
        final ItemEffectRegistry.Def registered = ItemEffectRegistry.get(itemId);
        if (registered != null) {
            final int classType = owner == null ? -1 : owner.getType();
            final int previousAc = bonuses[acIndex];
            registered.collectModifiers(classType, enchant, bonuses);
            if (!weapon && enchant != 0) {
                enchantAc += bonuses[acIndex] - previousAc - registered.statValue(ItemStat.AC, classType, 0);
            }
        }

        final boolean ranged = weapon && (template.getType1() == 20 || template.getType1() == 62);
        if (weapon) {
            bonuses[ItemStat.SP.ordinal()] += EquipmentBlessing.weaponSp(item);
            bonuses[(ranged ? ItemStat.BOW_DMG : ItemStat.DMG_RATE).ordinal()] +=
                    EquipmentBlessing.weaponDamage(item);
        } else {
            EquipmentBlessing.collectArmorTooltipModifiers(item, bonuses);
        }
        final int weaponEnchantDamage = weapon ? template.getWeaponEnchantDamage(enchant) : 0;
        final boolean extraEnchantDamage = weapon && enchant > 0 && weaponEnchantDamage != enchant;
        writeHeader(item, out, weapon, enchant, enchantAc, bonuses[acIndex] - enchantAc,
                extraEnchantDamage ? weaponEnchantDamage : 0);
        final Line weaponDamageLine = ranged ? Line.BOW_DAMAGE : Line.MELEE_DAMAGE;
        for (Line line : LINES) {
            long value = line.base(item, owner, weapon, ranged);
            for (ItemStat stat : line.bonuses) value += bonuses[stat.ordinal()];
            if (extraEnchantDamage && line == weaponDamageLine && value == 0) {
                out.writeNumericOption(line.opcode, 0, 1);
            } else {
                out.writeNativeOption(line.opcode, value);
            }
        }
        final int sharedPotionBonus = bonuses[ItemStat.POTION_AMT.ordinal()];
        out.writeNativePair(65, sharedPotionBonus + bonuses[ItemStat.POTION_RECOVERY_AMOUNT.ordinal()],
                sharedPotionBonus + bonuses[ItemStat.POTION_RECOVERY_RATE.ordinal()]);
        final boolean describedTrigger = !weapon
                && (writeDragonArmorEffects(template, out) || writeTriggeredEffects(item, enchant, out));
        final var hpDrainProc = (itemId == WINDBLADE_DAGGER_ID || itemId == LIFE_DAGGER_ID)
                ? template.getEnchantMagic() : null;
        final boolean nativeHpDrain = hpDrainProc != null
                && hpDrainProc.kind() == CWeaponEnchantMagic.Kind.HP_DRAIN && hpDrainProc.allows(enchant);
        if (nativeHpDrain) out.writeHpDrain();
        out.writeNativeOption(96, bonuses[ItemStat.HEAL_DEF.ordinal()]);
        if (template.isHasteItem()) out.writeHaste();
        final int minLevel = template.getMinLevel();
        final int maxLevel = template.getMaxLevel();
        if (minLevel != 0 || maxLevel != 0) {
            out.writeLimitLevel(minLevel, maxLevel == 0 ? NO_MAX_LEVEL_MARKER : maxLevel);
        }
        if (!compact) {
            writeDetails(item, out, registered, describedTrigger, nativeHpDrain);
            CSetItem.writeTooltip(item, out);
        }
        out.writeNativeOption(ItemStat.PVP_MAGIC_DMG_RED.opcode, bonuses[ItemStat.PVP_MAGIC_DMG_RED.ordinal()]);
    }

    private static boolean writeDragonArmorEffects(L1Item template, ItemPresentOutStream out) {
        final int itemId = template.getItemId();
        if (itemId >= 22196 && itemId <= 22199 && PoisonEffect.grantsItemPoisonImmunity(itemId)) {
            out.writePoisonImmunity();
            return true;
        }
        if (itemId < 22200 || itemId > 22211) return false;
        out.writeMagic2(template.getMagicName());
        return true;
    }

    private static boolean writeTriggeredEffects(L1ItemInstance item, int enchant, ItemPresentOutStream out) {
        final int itemId = item.getItemId();
        final var definitions = CItemTriggerSkill.current().definitionsFor(itemId);
        if (definitions.isEmpty()) return false;
        // Betrayer and both Holy Elven Shield variants keep their combat procs private.
        final boolean showReduction = itemId != 22263 && itemId != 900046 && itemId != 900071;
        final String name = item.getItem().getMagicName();
        boolean useEffectName = false;
        for (int i = 0; i < definitions.size(); i++) {
            final Definition definition = definitions.get(i);
            if (!definition.enabled()) continue;
            final int basisPoints = definition.chanceBasisPoints(enchant);
            if (basisPoints == 0) continue;
            final Kind kind = definition.kind();
            switch (kind) {
                case DAMAGE_REDUCTION -> {
                    if (showReduction) writeDamageTrigger(out, definition, enchant, basisPoints);
                }
                case BONUS_PHYSICAL_DAMAGE -> writeDamageTrigger(out, definition, enchant, basisPoints);
                case HP_RECOVERY, MP_RECOVERY, MELEE_CRITICAL, RANGED_CRITICAL, MAGIC_CRITICAL ->
                        useEffectName = true;
                default -> { }
            }
        }
        if (useEffectName) out.writeMagic2(name);
        return useEffectName;
    }

    private static void writeDamageTrigger(ItemPresentOutStream out, Definition definition, int enchant, int basisPoints) {
        if (basisPoints % 100 != 0) return;
        final var amount = definition.amount(enchant);
        if (amount.min() <= 0 || amount.min() != amount.max()) return;
        final int percent = basisPoints / 100;
        if (definition.kind() == Kind.BONUS_PHYSICAL_DAMAGE) {
            out.writeNativePair(95, amount.min(), percent);
        } else {
            out.writeNativePair(64, percent, amount.min());
        }
    }

    private static void writeHeader(L1ItemInstance item, ItemPresentOutStream out, boolean weapon,
            int enchant, int enchantAc, int bonusAc, int weaponEnchantDamage) {
        final L1Item template = item.getItem();
        final long displayedEnchant;
        final int baseDefense;
        if (weapon) {
            out.writeDMG(template.getDmgSmall(), template.getDmgLarge());
            displayedEnchant = enchant;
            baseDefense = 0;
        } else {
            baseDefense = CUserEquipment.armorDefense(item, 0);
            out.writeC(19);
            out.writeC(-baseDefense);
            displayedEnchant = (long) baseDefense - CUserEquipment.armorDefense(item, enchant) - enchantAc;
        }
        out.writeC(template.getMaterial());
        if (!weapon) out.writeH(-1);
        out.writeD(item.getWeight());

        // Record 2 is signed-byte enchant/armor AC, not an unsigned byte.
        // Legacy or GM test gear can exceed that range. Preserve the exact value
        // using a required text record instead of wrapping or dropping it.
        if (ItemPresentOutStream.isNativeOptionValue(2, displayedEnchant)) {
            out.writeNativeOption(2, displayedEnchant);
            // Keep the separate weapon damage pair directly after the raw enchant.
            if (weaponEnchantDamage != 0) out.writeWeaponDmg(weaponEnchantDamage, weaponEnchantDamage);
        } else if (weapon) {
            final long damage = weaponEnchantDamage != 0 ? weaponEnchantDamage : displayedEnchant;
            out.writeRequiredText("강화 단계 " + signedValue(displayedEnchant)
                    + " (강화 대미지 " + signedValue(damage) + ")");
        } else {
            final long totalAc = (long) baseDefense - displayedEnchant + bonusAc;
            out.writeRequiredText("강화 AC " + signedValue(-displayedEnchant)
                    + " (총 AC " + signedValue(totalAc) + ")");
        }
        out.writeNativeOption(56, -(long) bonusAc);
        if (template.isTwohandedWeapon()) out.writeTwoHand();
        if (item.get_durability() != 0) out.writeDurability(item.get_durability());
        out.writeClass(classMask(template));
        out.writeC(130);
        out.writeD(template.isTradable() ? 7 : 6);
        if (item.isCanbeDmg()) {
            out.writeC(131);
            out.writeD(1);
        }
        out.writeC(132);
        out.writeD(3);
        if (weapon && item.isUndeadDmg()) {
            out.writeC(114);
            out.writeD(1);
        }
    }

    private static String signedValue(long value) {
        return value > 0 ? "+" + value : Long.toString(value);
    }

    private static int classMask(L1Item item) {
        return (item.isUseRoyal() ? 1 : 0)
                | (item.isUseKnight() ? 2 : 0)
                | (item.isUseElf() ? 4 : 0)
                | (item.isUseMage() ? 8 : 0)
                | (item.isUseDarkelf() ? 16 : 0)
                | (item.isUseDragonKnight() ? 32 : 0)
                | (item.isUseBlackwizard() ? 64 : 0)
                | (item.isUse전사() ? 128 : 0);
    }

    private static void writeDetails(L1ItemInstance item, ItemPresentOutStream out,
            ItemEffectRegistry.Def registered, boolean describedTrigger, boolean nativeHpDrain) {
        final L1Item template = item.getItem();
        final var enchantMagic = template.getEnchantMagic();
        final String magicName = enchantMagic == null ? template.getMagicName()
                : enchantMagic.allows(item.getEnchantLevel()) ? enchantMagic.name() : null;
        if (!nativeHpDrain && (!describedTrigger || enchantMagic != null)) out.writeMagic2(magicName);
        if (registered != null) {
            out.writeText(registered.getTooltipText());
            final String magic = registered.getMagicname();
            if (magic != null && !magic.equals(magicName)
                    && (enchantMagic == null || !magic.equals(enchantMagic.name()))) {
                out.writeMagic2(magic);
            }
        }
    }

}
