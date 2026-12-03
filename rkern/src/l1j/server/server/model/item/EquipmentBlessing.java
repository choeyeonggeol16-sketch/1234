package l1j.server.server.model.item;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;

/** Blessing and quality values used by equipment effects and item tooltips. */
public final class EquipmentBlessing {
    private static final int QUALITY_UNITS_PER_WHOLE = 1_000;

    private record ArmorOption(ItemStat stat, int amount) {}

    private static final TIntObjectHashMap<ArmorOption> ARMOR_OPTIONS = ItemScript.load(
            "equipment-blessing.txt", "rkern.equipment.blessing", (source, reader) -> {
                final TIntObjectHashMap<ArmorOption> result = new TIntObjectHashMap<>();
                ItemScript.readRows(source, reader, row -> {
                    ItemScript.requireFields(row, 4);
                    final int level = Integer.parseInt(row[0]);
                    final int amount = Integer.parseInt(row[2]);
                    if (level <= 0 || amount == Integer.MIN_VALUE || row[3].isBlank()) {
                        throw new IllegalArgumentException("Invalid armor blessing level " + level);
                    }
                    final ArmorOption option = new ArmorOption(ItemStat.valueOf(row[1]), amount);
                    if (result.putIfAbsent(level, option) != null) {
                        throw new IllegalArgumentException("Duplicate armor blessing level " + level);
                    }
                });
                return result;
            });

    public static void initialize() {
        // Compile the blessing options at startup.
    }

    private EquipmentBlessing() {}

    private static ArmorOption armorOption(int level) {
        return ARMOR_OPTIONS.get(level);
    }

    public static boolean applyArmor(L1PcInstance pc, L1ItemInstance item, int sign) {
        final int quality = item.get_bless_level2();
        if (quality > 0) ItemStat.MAX_HP.apply(pc, sign * quality);
        final ArmorOption option = armorOption(item.get_bless_level());
        if (option == null) return false;
        final ItemStat stat = option.stat();
        stat.apply(pc, sign * option.amount());
        return stat == ItemStat.SP || stat == ItemStat.MR;
    }

    public static void collectArmorTooltipModifiers(L1ItemInstance item, int[] modifiers) {
        modifiers[ItemStat.MAX_HP.ordinal()] += Math.max(0, item.get_bless_level2());
        final ArmorOption option = armorOption(item.get_bless_level());
        if (option != null) modifiers[option.stat().ordinal()] += option.amount();
    }

    private static boolean grantsWeaponSp(int type) {
        return type == 7 || type == 16 || type == 17;
    }

    public static int weaponSp(L1ItemInstance weapon) {
        return grantsWeaponSp(weapon.getItem().getType()) ? weapon.get_bless_level() : 0;
    }

    public static int weaponDamage(L1ItemInstance weapon) {
        return grantsWeaponSp(weapon.getItem().getType()) ? 0 : weapon.get_bless_level();
    }

    public static int applyWeaponQuality(int damage, int quality) {
        if (quality <= 0 || damage <= 0) return damage;
        final long bonus = (long) damage * quality / QUALITY_UNITS_PER_WHOLE;
        return (int) Math.min(Integer.MAX_VALUE, damage + bonus);
    }

}
