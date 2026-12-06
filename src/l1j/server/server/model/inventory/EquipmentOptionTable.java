package l1j.server.server.model.inventory;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.TreeMap;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.ItemStat;
import l1j.server.server.model.inventory.EquipmentOptionScript.Section;
import l1j.server.server.templates.L1Item;

/** Compiles the equipment definitions once and resolves each item by a primitive-key lookup. */
final class EquipmentOptionTable {
    private static final int NOTIFY_SPMR = -1;
    private static final int NOTIFY_ER = -2;
    private static final int NOTIFY_AC = -3;
    private static final int OP_WIDTH = 3;
    private static final ItemStat[] STATS = ItemStat.values();
    private static final Profile EMPTY = new Profile(new int[0], new int[0], new int[0][]);

    private enum AccessoryKind {
        NON_ACCESSORY, NECKLACE, RING, BELT, EARRING, GRADE_3, OTHER_ACCESSORY;

        static AccessoryKind forItem(L1Item item) {
            final int type = item.getType();
            if (type < 8 || type > 12) return NON_ACCESSORY;
            final int grade = item.getGrade();
            if (grade >= 0 && grade <= 2) {
                return switch (type) {
                    case 8 -> NECKLACE;
                    case 9, 11 -> RING;
                    case 10 -> BELT;
                    case 12 -> EARRING;
                    default -> throw new IllegalArgumentException("Invalid accessory type " + type);
                };
            }
            if (grade == 5 && (type == 9 || type == 11)) return RING;
            return grade == 3 ? GRADE_3 : OTHER_ACCESSORY;
        }
    }

    static final EquipmentOptionTable WEAPON = load(Section.WEAPON, false);
    static final EquipmentOptionTable ARMOR_PRIMARY = load(Section.ARMOR_PRIMARY, false);
    static final EquipmentOptionTable ARMOR_SLOT = load(Section.ARMOR_SLOT, false);
    static final EquipmentOptionTable ACCESSORY = load(Section.ACCESSORY, true);
    static final EquipmentOptionTable ARMOR_DODGE = load(Section.ARMOR_DODGE, false);
    static final EquipmentOptionTable ARMOR_CASTING = load(Section.ARMOR_CASTING, false);

    private static final Profile GAIA_OPTIONS = WEAPON.findProfile(202011, 0);
    private static final Profile HYPERION_OPTIONS = WEAPON.findProfile(202012, 0);

    private record Profile(int[] starts, int[] ends, int[][] steps) {
        private int[] forEnchant(int enchant) {
            final int match = Arrays.binarySearch(ends, enchant);
            final int index = match >= 0 ? match : -match - 1;
            return index < steps.length && enchant >= starts[index] ? steps[index] : null;
        }

        int modifier(int enchant, int stat) {
            final int[] ops = forEnchant(enchant);
            if (ops == null) return 0;
            int amount = 0;
            for (int i = 0; i < ops.length; i += OP_WIDTH) {
                if (ops[i] == stat) amount += ops[i + 1] + enchant * ops[i + 2];
            }
            return amount;
        }

        void apply(L1PcInstance pc, int enchant, int sign, int[] changes) {
            final int[] ops = forEnchant(enchant);
            if (ops == null) return;
            for (int i = 0; i < ops.length; i += OP_WIDTH) {
                final int op = ops[i];
                if (op >= 0) {
                    EquipmentEnchantOptions.applyStat(pc, changes, STATS[op],
                            sign * (ops[i + 1] + enchant * ops[i + 2]));
                } else if (changes == null) {
                    switch (op) {
                        case NOTIFY_SPMR -> EquipmentEnchantOptions.sendSpMr(pc);
                        case NOTIFY_ER -> EquipmentEnchantOptions.sendEvasion(pc);
                        case NOTIFY_AC -> EquipmentEnchantOptions.sendArmorClass(pc);
                        default -> throw new IllegalStateException("Invalid equipment opcode " + op);
                    }
                }
            }
        }
    }

    private final int[] itemIds;
    private final Profile[][] byItem;
    private final Profile[] defaults;

    private EquipmentOptionTable(int[] itemIds, Profile[][] byItem, Profile[] defaults) {
        this.itemIds = itemIds;
        this.byItem = byItem;
        this.defaults = defaults;
    }

    void apply(L1PcInstance pc, L1Item item, int enchant, int sign, int[] changes) {
        apply(pc, item.getItemId(), 0, enchant, sign, changes);
    }

    void applyAccessory(L1PcInstance pc, L1Item item, int enchant, int sign, int[] changes) {
        apply(pc, item.getItemId(), accessoryVariant(item), enchant, sign, changes);
    }

    private static int accessoryVariant(L1Item item) {
        return AccessoryKind.forItem(item).ordinal() * 2 + (item.getBless() == 0 ? 0 : 1);
    }

    int baseArmorClass(L1Item item) {
        return baseArmorClass(item.getItemId(), 0);
    }

    int baseAccessoryArmorClass(L1Item item) {
        return baseArmorClass(item.getItemId(), accessoryVariant(item));
    }

    static int legendaryWeaponModifier(int itemId, int enchant, ItemStat stat) {
        final Profile profile = switch (itemId) {
            case 202011 -> GAIA_OPTIONS;
            case 202012 -> HYPERION_OPTIONS;
            default -> null;
        };
        return profile == null ? 0 : profile.modifier(enchant, stat.ordinal());
    }

    int modifier(int itemId, int enchant, ItemStat stat) {
        final Profile profile = findProfile(itemId, 0);
        return profile == null ? 0 : profile.modifier(enchant, stat.ordinal());
    }

    private int baseArmorClass(int itemId, int variant) {
        final Profile profile = findProfile(itemId, variant);
        final int[] ops = profile == null ? null : profile.forEnchant(0);
        if (ops == null) return 0;
        int armorClass = 0;
        for (int i = 0; i < ops.length; i += OP_WIDTH) {
            if (ops[i] == ItemStat.AC.ordinal()) armorClass += ops[i + 1];
        }
        return armorClass;
    }

    private void apply(L1PcInstance pc, int itemId, int variant, int enchant, int sign, int[] changes) {
        final Profile profile = findProfile(itemId, variant);
        if (profile != null) profile.apply(pc, enchant, sign, changes);
    }

    private Profile findProfile(int itemId, int variant) {
        final int index = Arrays.binarySearch(itemIds, itemId);
        final Profile specific = index >= 0 ? byItem[index][variant] : null;
        return specific != null ? specific : defaults[variant];
    }

    static void initialize() {
        // The class initializer compiles all option sections before the server starts.
    }

    private static EquipmentOptionTable load(Section section, boolean accessory) {
        final String definitions = EquipmentOptionScript.read(section);
        try {
            return compile(definitions, accessory);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalStateException("Invalid equipment options in " + EquipmentOptionScript.source()
                    + " [" + section + "]: " + invalid.getMessage(), invalid);
        }
    }

    private static EquipmentOptionTable compile(String definitions, boolean accessory) {
        final int variants = accessory ? AccessoryKind.values().length * 2 : 1;
        final TreeMap<Integer, Profile[]> byId = new TreeMap<>();
        final Profile[] defaults = new Profile[variants];
        String selector = null;
        final ArrayList<String> rows = new ArrayList<>();
        for (String line : definitions.split("\\R")) {
            if (line.isBlank()) continue;
            if (line.startsWith("@ ") || line.startsWith("@\t")) {
                if (selector != null) addProfile(byId, defaults, selector, rows, accessory);
                selector = line.substring(2).strip();
                rows.clear();
            } else {
                if (selector == null) throw new IllegalArgumentException("Option row without item selector");
                rows.add(line);
            }
        }
        if (selector != null) addProfile(byId, defaults, selector, rows, accessory);
        final int[] ids = new int[byId.size()];
        final Profile[][] profiles = new Profile[byId.size()][];
        int index = 0;
        for (var entry : byId.entrySet()) {
            ids[index] = entry.getKey();
            profiles[index++] = entry.getValue();
        }
        return new EquipmentOptionTable(ids, profiles, defaults);
    }

    private static void addProfile(TreeMap<Integer, Profile[]> byId, Profile[] defaults,
            String selector, ArrayList<String> rows, boolean accessory) {
        final String[] fields = selector.split("\\s+");
        final int firstVariant;
        final int lastVariant;
        if (accessory && (fields.length == 2 || fields.length == 3)) {
            final int kind = AccessoryKind.valueOf(fields[1]).ordinal() * 2;
            if (fields.length == 2) {
                firstVariant = kind;
                lastVariant = kind + 1;
            } else {
                final int side = switch (fields[2]) {
                    case "BLESSED" -> 0;
                    case "OTHER" -> 1;
                    default -> throw new IllegalArgumentException("Invalid blessing selector " + selector);
                };
                firstVariant = lastVariant = kind + side;
            }
        } else if (!accessory && fields.length == 1) {
            firstVariant = lastVariant = 0;
        } else {
            throw new IllegalArgumentException("Invalid equipment selector " + selector);
        }

        final Profile profile = buildProfile(rows);
        for (String key : fields[0].split(",")) {
            final Profile[] variants;
            if (key.equals("*")) {
                variants = defaults;
            } else {
                final int id = Integer.parseInt(key);
                if (id <= 0) throw new IllegalArgumentException("Invalid equipment item ID " + key);
                variants = byId.computeIfAbsent(id, unused -> new Profile[defaults.length]);
            }
            for (int i = firstVariant; i <= lastVariant; i++) {
                if (variants[i] != null) throw new IllegalArgumentException("Duplicate equipment selector " + selector);
                variants[i] = profile;
            }
        }
    }

    private static Profile buildProfile(ArrayList<String> rows) {
        if (rows.isEmpty()) return EMPTY;
        final int[] starts = new int[rows.size()];
        final int[] ends = new int[rows.size()];
        final int[][] steps = new int[rows.size()][];
        for (int i = 0; i < rows.size(); i++) {
            final String row = rows.get(i);
            final String[] fields = row.split("\\s+", 2);
            if (fields.length != 2) throw new IllegalArgumentException("Missing equipment effects in " + row);
            final String range = fields[0];
            final int interval = range.indexOf("..");
            if (interval < 0) {
                starts[i] = ends[i] = Integer.parseInt(range);
            } else {
                final String first = range.substring(0, interval);
                final String last = range.substring(interval + 2);
                starts[i] = first.equals("*") ? Integer.MIN_VALUE : Integer.parseInt(first);
                ends[i] = last.equals("*") ? Integer.MAX_VALUE : Integer.parseInt(last);
            }
            if (starts[i] > ends[i] || (i > 0 && starts[i] <= ends[i - 1])) {
                throw new IllegalArgumentException("Overlapping or invalid equipment enchant range " + row);
            }
            steps[i] = parseSteps(fields[1]);
        }
        return new Profile(starts, ends, steps);
    }

    private static int[] parseSteps(String effects) {
        final String[] tokens = effects.split(",\\s*", -1);
        final int[] steps = new int[tokens.length * OP_WIDTH];
        for (int i = 0; i < tokens.length; i++) {
            final String token = tokens[i];
            final int offset = i * OP_WIDTH;
            if (token.startsWith("@")) {
                steps[offset] = switch (token) {
                    case "@SPMR" -> NOTIFY_SPMR;
                    case "@ER" -> NOTIFY_ER;
                    case "@AC" -> NOTIFY_AC;
                    default -> throw new IllegalArgumentException("Unknown equipment notification " + token);
                };
            } else {
                final String[] parts = token.split(":");
                if (parts.length < 2 || parts.length > 3) {
                    throw new IllegalArgumentException("Invalid equipment stat " + token);
                }
                steps[offset] = ItemStat.valueOf(parts[0]).ordinal();
                steps[offset + 1] = Integer.parseInt(parts[1]);
                if (parts.length == 3) steps[offset + 2] = Integer.parseInt(parts[2]);
            }
        }
        return steps;
    }
}
