package l1j.server.server.model.item.proc;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.Serial;
import java.io.Serializable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.templates.L1Skills;

/** Shared weapon trigger definitions, keyed by the actual item template ID. */
public final class CWeaponEnchantMagic {
    private static final String FILE_NAME = "weapon-trigger-skills.txt";
    private static final String PATH_PROPERTY = "rkern.weapon.enchantMagic";
    private static final Set<String> KEYS = Set.of("name", "kind", "formula", "source", "min_enchant",
            "effect", "effect_target", "effect_type", "base_chance", "chance_per_enchant",
            "min_damage", "max_damage", "element", "magic", "critical",
            "counter_magic", "erase_mode", "damage_per_enchant",
            "dice_count", "dice_sides", "fixed_damage", "status_skill", "status_ms",
            "status_chance",
            "delay_ms", "hits", "interval_ms", "radius", "drain_min", "drain_max", "drain_divisor",
            "drain_staff_formula", "drain_mr_chance", "doll", "earring");
    private CWeaponEnchantMagic() {}

    public enum Kind {
        RANGE, MP_DRAIN, MP_DRAIN_DAMAGE, HP_DRAIN, HP_DRAIN_DAMAGE, STATUS, AREA, MULTI_HIT,
        DICE, FIXED, SPECIAL
    }

    public enum Formula { RAW_RANGE, STAT_SP, MIND_BREAK }
    public enum EffectTarget { ATTACKER, TARGET }
    public enum EffectType { SKILL_SOUND, ATTACK_SKILL }
    public enum EraseMode { NONE, MR, CONSUME_ON_EFFECT }
    public enum Source { EXISTING, SUPPLIED_DB, BALANCE_ESTIMATE, HISTORICAL_MEASUREMENT }

    public record Definition(int itemId, String name, Kind kind, Formula formula, Source source, int minimumEnchant,
            int effectId, EffectTarget effectTarget, EffectType effectType, int baseChancePercent,
            int chancePerEnchantPercent, int minimumDamage, int maximumDamage,
            int element, boolean magic, boolean critical, boolean counterMagic, EraseMode eraseMode,
            int damagePerEnchant, int diceCount, int diceSides,
            int fixedDamage, int statusSkillId, int statusMillis, int delayMillis, int hitCount, int intervalMillis,
            int areaRadius, int drainMinimum, int drainMaximum, int drainDivisor,
            boolean drainStaffFormula, boolean drainMrChance, boolean dollEligible, boolean earringEligible,
            int statusBaseChancePercent) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;

        public Definition {
            // Older serialized records lack every field that describes the trigger kind and interactions.
            if (kind == null && formula == null && source == null && effectType == null && eraseMode == null
                    && hitCount == 0) {
                kind = Kind.RANGE;
                formula = magic ? Formula.STAT_SP : Formula.RAW_RANGE;
                source = Source.EXISTING;
                effectType = EffectType.SKILL_SOUND;
                counterMagic = magic;
                eraseMode = magic ? EraseMode.MR : EraseMode.NONE;
                hitCount = 1;
            }
            if (itemId <= 0 || name == null || name.isBlank() || name.chars().anyMatch(Character::isISOControl)
                    || kind == null || formula == null || source == null || effectTarget == null || effectType == null
                    || eraseMode == null) {
                throw new IllegalArgumentException("Invalid weapon trigger identity or missing enum");
            }
            requireRange("min_enchant", minimumEnchant, 0, Byte.MAX_VALUE);
            requireRange("effect", effectId, 0, 0xffff);
            requireRange("base_chance", baseChancePercent, 0, 100);
            requireRange("chance_per_enchant", chancePerEnchantPercent, 0, 100);
            requireRange("min_damage", minimumDamage, 0, 1_000_000);
            requireRange("max_damage", maximumDamage, minimumDamage, 1_000_000);
            requireRange("damage_per_enchant", damagePerEnchant, 0, 10_000);
            requireRange("dice_count", diceCount, 0, 100);
            requireRange("dice_sides", diceSides, 0, 10_000);
            requireRange("fixed_damage", fixedDamage, 0, 1_000_000);
            requireRange("status_skill", statusSkillId, 0, Integer.MAX_VALUE);
            requireRange("status_ms", statusMillis, 0, 300_000);
            requireRange("status_chance", statusBaseChancePercent, 0, 100);
            requireRange("delay_ms", delayMillis, 0, 30_000);
            requireRange("hits", hitCount, 1, 10);
            requireRange("interval_ms", intervalMillis, 0, 30_000);
            requireRange("radius", areaRadius, 0, 12);
            requireRange("drain_min", drainMinimum, 0, 10_000);
            requireRange("drain_max", drainMaximum, drainMinimum, 10_000);
            requireRange("drain_divisor", drainDivisor, 0, 1_000);
            switch (element) {
                case L1Skills.ATTR_NONE, L1Skills.ATTR_EARTH, L1Skills.ATTR_FIRE, L1Skills.ATTR_WATER,
                     L1Skills.ATTR_WIND -> { }
                default -> throw new IllegalArgumentException("Unsupported weapon trigger element " + element);
            }
            if (baseChancePercent == 0 && chancePerEnchantPercent == 0) {
                throw new IllegalArgumentException("An enabled weapon trigger needs a nonzero chance");
            }
            if (!magic && requiresMagic(kind, critical, counterMagic, eraseMode, dollEligible, earringEligible)) {
                throw new IllegalArgumentException("Incompatible weapon attack flags");
            }
            if (kind != Kind.STATUS && kind != Kind.MP_DRAIN && kind != Kind.HP_DRAIN
                    && kind != Kind.SPECIAL && kind != Kind.FIXED
                    && formula != Formula.STAT_SP && formula != Formula.MIND_BREAK) {
                throw new IllegalArgumentException("Variable weapon proc damage requires STAT_SP or MIND_BREAK");
            }
            if (kind == Kind.FIXED && (formula != Formula.RAW_RANGE || magic
                    || element != L1Skills.ATTR_NONE || diceCount != 0 || fixedDamage != 0
                    || damagePerEnchant != 0)) {
                throw new IllegalArgumentException("Fixed weapon damage uses only the configured min/max range");
            }
            if ((kind == Kind.MP_DRAIN || kind == Kind.MP_DRAIN_DAMAGE) && eraseMode != EraseMode.CONSUME_ON_EFFECT) {
                throw new IllegalArgumentException("MP drain must consume Erase Magic on a valid effect");
            }
            if (kind == Kind.MP_DRAIN && (delayMillis != 0 || hitCount > 1)
                    && (hitCount < 2 || delayMillis == 0 || !magic || formula != Formula.RAW_RANGE
                    || statusBaseChancePercent != 0 || statusSkillId != 0 || statusMillis != 0
                    || areaRadius != 0 || critical || dollEligible || earringEligible)) {
                throw new IllegalArgumentException("Repeated MP drain must be a pure delayed mana effect");
            }
            // Mana-staff absorption rolls an enchant-based range and then applies a target MR half-resist.
            if (drainStaffFormula && (kind != Kind.MP_DRAIN || formula != Formula.RAW_RANGE || magic
                    || element != L1Skills.ATTR_NONE || baseChancePercent != 100 || chancePerEnchantPercent != 0
                    || delayMillis != 0 || hitCount != 1 || drainMinimum != 0 || drainMaximum != 0
                    || drainDivisor != 0 || drainMrChance || statusBaseChancePercent != 0)) {
                throw new IllegalArgumentException("Mana-staff absorption requires an immediate pure MP drain");
            }
            // MR-sensitive mana absorption has exactly one target-side roll and one MP per success.
            if (drainMrChance && (kind != Kind.MP_DRAIN || formula != Formula.RAW_RANGE || magic
                    || element != L1Skills.ATTR_NONE || baseChancePercent != 100 || chancePerEnchantPercent != 0
                    || delayMillis != 0 || hitCount != 1 || drainMinimum != 1 || drainMaximum != 1
                    || drainDivisor != 0 || drainStaffFormula || statusBaseChancePercent != 0)) {
                throw new IllegalArgumentException("MR-sensitive MP drain requires an immediate one-MP absorption");
            }
            if (formula == Formula.MIND_BREAK && (kind != Kind.MP_DRAIN_DAMAGE || !magic
                    || element != L1Skills.ATTR_NONE || drainStaffFormula || drainMrChance
                    || minimumDamage != 0 || maximumDamage != 0 || damagePerEnchant != 0
                    || diceCount != 0 || diceSides != 0 || fixedDamage != 0)) {
                throw new IllegalArgumentException("Mind Break uses displayed SP only and ignores MR and element");
            }
            if (kind == Kind.HP_DRAIN && (magic || formula != Formula.RAW_RANGE
                    || element != L1Skills.ATTR_NONE || drainDivisor <= 0 || delayMillis != 0
                    || drainMinimum != 0 || drainMaximum != 0 || drainStaffFormula || drainMrChance)) {
                throw new IllegalArgumentException("Heal-only HP drain requires immediate physical weapon damage");
            }
            if (kind == Kind.DICE && (diceCount == 0 || diceSides == 0)) {
                throw new IllegalArgumentException("Dice require a positive count and sides");
            }
            if ((hitCount > 1) != (intervalMillis > 0) || (kind == Kind.AREA && areaRadius == 0)) {
                throw new IllegalArgumentException("Incomplete repeat or area configuration");
            }
            if (hitCount > 1 && (delayMillis == 0 || (kind != Kind.MULTI_HIT
                    && kind != Kind.MP_DRAIN && kind != Kind.MP_DRAIN_DAMAGE && kind != Kind.HP_DRAIN_DAMAGE))) {
                throw new IllegalArgumentException("Repeated hits need a delay and a supported damage kind");
            }
            if (kind == Kind.MULTI_HIT && hitCount < 2) {
                throw new IllegalArgumentException("MULTI_HIT needs at least two hits");
            }
            if (statusBaseChancePercent > 0 && (kind != Kind.MP_DRAIN || statusSkillId != L1SkillId.DISEASE
                    || statusMillis == 0)) {
                throw new IllegalArgumentException("Independent Disease needs an MP drain and a fixed duration");
            }
            if (kind != Kind.STATUS && statusBaseChancePercent == 0 && (statusSkillId != 0 || statusMillis != 0)) {
                throw new IllegalArgumentException("An independent status needs an activation chance");
            }
            if (kind == Kind.STATUS) {
                final boolean validDuration = switch (statusSkillId) {
                    case L1SkillId.TURN_UNDEAD -> statusMillis == 0 && maximumDamage == 0;
                    case L1SkillId.STATUS_POISON -> statusMillis > 0 && minimumDamage > 0 && fixedDamage > 0;
                    case 0 -> false;
                    default -> statusMillis > 0 ? maximumDamage == 0 : minimumDamage > 0;
                };
                if (!validDuration) throw new IllegalArgumentException("Invalid duration for status " + statusSkillId);
            }
            // Validate immutable execution contracts once, including reconstructed records.
            // Combat only needs the enchant gate and dynamic target/lifetime checks.
            if (kind == Kind.SPECIAL && ((itemId != 2 && itemId != 200002)
                    || formula != Formula.RAW_RANGE || !magic || !counterMagic
                    || eraseMode != EraseMode.NONE || critical || dollEligible || earringEligible
                    || delayMillis != 0 || hitCount != 1 || areaRadius != 0
                    || statusSkillId != 0 || statusBaseChancePercent != 0)) {
                throw new IllegalArgumentException("Unsupported special weapon trigger " + itemId);
            }
            if (kind == Kind.AREA) {
                final boolean validAnchor = switch (itemId) {
                    case 202, 203, 546 -> effectTarget == EffectTarget.TARGET;
                    case 203003 -> effectTarget == EffectTarget.ATTACKER;
                    default -> false;
                };
                if (!validAnchor || areaRadius <= 0 || effectType != EffectType.SKILL_SOUND || effectId <= 0
                        || delayMillis != 0 || hitCount != 1 || statusSkillId != 0 || statusMillis != 0) {
                    throw new IllegalArgumentException("Unsupported area weapon trigger " + itemId);
                }
            } else if (areaRadius != 0) {
                throw new IllegalArgumentException("Area radius requires an area weapon trigger");
            }
            if (kind == Kind.STATUS || statusBaseChancePercent > 0) {
                final boolean secondary = itemId == 1012 && kind == Kind.MP_DRAIN && statusBaseChancePercent > 0;
                if ((kind != Kind.STATUS && !secondary) || formula != Formula.RAW_RANGE
                        || effectType != EffectType.SKILL_SOUND || delayMillis != 0 || hitCount != 1
                        || areaRadius != 0 || critical || dollEligible || earringEligible
                        || (effectId == 0 && statusSkillId != L1SkillId.STATUS_POISON)) {
                    throw new IllegalArgumentException("Unsupported weapon status trigger " + itemId);
                }
                final boolean hasInterval = minimumDamage > 0 && maximumDamage <= 300_000;
                final boolean fixedDuration = statusMillis > 0 && maximumDamage == 0;
                final boolean rangedDuration = statusMillis == 0 && hasInterval;
                final boolean supportedStatus = switch (itemId) {
                    case 13, 44 -> statusSkillId == L1SkillId.STATUS_POISON && hasInterval
                            && statusMillis > 0 && fixedDamage > 0;
                    case 47 -> statusSkillId == L1SkillId.SILENCE && (fixedDuration || rangedDuration);
                    case 204, 544 -> statusSkillId == L1SkillId.STATUS_FREEZE && (fixedDuration || rangedDuration);
                    case 603 -> statusSkillId == L1SkillId.TURN_UNDEAD && statusMillis == 0 && maximumDamage == 0;
                    case 105, 147, 1010, 1011, 1013, 1014, 505013, 70002319, 70002320, 70002321 ->
                            statusSkillId == L1SkillId.DISEASE && fixedDuration;
                    case 1012 -> secondary && statusSkillId == L1SkillId.DISEASE && fixedDuration;
                    default -> false;
                };
                if (!supportedStatus) throw new IllegalArgumentException("Unsupported weapon status trigger " + itemId);
            }
            if (hitCount == 1 && delayMillis > 0 && kind != Kind.RANGE && kind != Kind.DICE
                    && kind != Kind.HP_DRAIN_DAMAGE) {
                throw new IllegalArgumentException("Unsupported delayed weapon trigger " + itemId);
            }
        }

        public boolean allows(int enchant) {
            return minimumEnchant == 0 || enchant >= minimumEnchant;
        }

        public int chancePercent(int enchant) {
            if (!allows(enchant)) return 0;
            if (chancePerEnchantPercent == 0) return baseChancePercent;
            final long enchantChance = Math.max(0L, (long) enchant - Math.max(0, minimumEnchant - 1))
                    * chancePerEnchantPercent;
            return (int) Math.clamp(baseChancePercent + enchantChance, 0L, 100L);
        }

        public int statusChancePercent(int enchant) {
            return allows(enchant) ? statusBaseChancePercent : 0;
        }
    }

    public static final class Catalog {
        private final TIntObjectHashMap<Definition> definitions;

        private Catalog(TIntObjectHashMap<Definition> definitions) {
            this.definitions = definitions;
        }

        public Definition forItem(int itemId) {
            return definitions.get(itemId);
        }
    }

    public static Catalog loadCatalog() {
        return new Catalog(ItemScript.load(FILE_NAME, PATH_PROPERTY, CWeaponEnchantMagic::load));
    }

    private static TIntObjectHashMap<Definition> load(String source, BufferedReader reader) throws IOException {
        final TIntObjectHashMap<Definition> definitions = new TIntObjectHashMap<>(32);
        ItemScript.readRows(source, reader, row -> {
            if (row.length < 3 || !"weapon".equals(row[0])) {
                throw new IllegalArgumentException("Expected weapon, item ID and key=value properties");
            }
            final int id = Integer.parseInt(row[1]);
            final Map<String, String> values = new HashMap<>();
            for (int i = 2; i < row.length; i++) {
                final int equals = row[i].indexOf('=');
                if (equals <= 0 || equals == row[i].length() - 1) {
                    throw new IllegalArgumentException("Expected a key=value weapon property");
                }
                final String key = row[i].substring(0, equals);
                if (!KEYS.contains(key)) throw new IllegalArgumentException("Unknown weapon trigger property " + key);
                if (values.putIfAbsent(key, row[i].substring(equals + 1)) != null) {
                    throw new IllegalArgumentException("Repeated weapon trigger property " + key);
                }
            }
            final int minimumEnchant = number(values, "min_enchant");
            final boolean magic = flag(values, "magic");
            final String formulaName = values.get("formula");
            if (formulaName == null)
                throw new IllegalArgumentException("Missing explicit weapon trigger formula");
            final Definition definition = new Definition(id, values.get("name"),
                    Kind.valueOf(values.getOrDefault("kind", "RANGE")),
                    Formula.valueOf(formulaName),
                    Source.valueOf(values.getOrDefault("source", "EXISTING")), minimumEnchant,
                    number(values, "effect"), EffectTarget.valueOf(values.getOrDefault("effect_target", "TARGET")),
                    EffectType.valueOf(values.getOrDefault("effect_type", "SKILL_SOUND")), number(values, "base_chance"),
                    number(values, "chance_per_enchant"),
                    number(values, "min_damage"), number(values, "max_damage"),
                    element(values.getOrDefault("element", "NONE")), magic, flag(values, "critical"),
                    flag(values, "counter_magic"),
                    EraseMode.valueOf(values.getOrDefault("erase_mode", "NONE")),
                    number(values, "damage_per_enchant"),
                    number(values, "dice_count"), number(values, "dice_sides"),
                    number(values, "fixed_damage"), number(values, "status_skill"), number(values, "status_ms"),
                    number(values, "delay_ms"), number(values, "hits", 1), number(values, "interval_ms"), number(values, "radius"),
                    number(values, "drain_min"), number(values, "drain_max"), number(values, "drain_divisor"),
                    flag(values, "drain_staff_formula"), flag(values, "drain_mr_chance"), flag(values, "doll"), flag(values, "earring"),
                    number(values, "status_chance"));
            if (definitions.putIfAbsent(id, definition) != null) {
                throw new IllegalArgumentException("Duplicate trigger for weapon " + id);
            }
        });
        if (definitions.isEmpty()) throw new IllegalStateException(source + ": no weapon trigger definitions");
        return definitions;
    }

    private static boolean requiresMagic(Kind kind, boolean critical, boolean counterMagic, EraseMode erase,
            boolean doll, boolean earring) {
        return critical || counterMagic || erase == EraseMode.MR || doll || earring
                || (erase == EraseMode.CONSUME_ON_EFFECT && kind != Kind.MP_DRAIN && kind != Kind.MP_DRAIN_DAMAGE);
    }

    private static int number(Map<String, String> values, String key) {
        return number(values, key, 0);
    }

    private static int number(Map<String, String> values, String key, int defaultValue) {
        final String value = values.get(key);
        if (value == null) return defaultValue;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException invalid) {
            throw new IllegalArgumentException("Invalid integer for " + key + ": " + value, invalid);
        }
    }

    private static void requireRange(String key, int value, int minimum, int maximum) {
        if (value < minimum || value > maximum) {
            throw new IllegalArgumentException(key + " must be between " + minimum + " and " + maximum);
        }
    }

    private static int element(String value) {
        return switch (value) {
            case "NONE" -> L1Skills.ATTR_NONE;
            case "EARTH" -> L1Skills.ATTR_EARTH;
            case "FIRE" -> L1Skills.ATTR_FIRE;
            case "WATER" -> L1Skills.ATTR_WATER;
            case "WIND" -> L1Skills.ATTR_WIND;
            default -> throw new IllegalArgumentException("Invalid weapon trigger element " + value);
        };
    }

    private static boolean flag(Map<String, String> values, String key) {
        final String value = values.getOrDefault(key, "false");
        return switch (value) {
            case "true" -> true;
            case "false" -> false;
            default -> throw new IllegalArgumentException(key + " must be true or false, found " + value);
        };
    }
}
