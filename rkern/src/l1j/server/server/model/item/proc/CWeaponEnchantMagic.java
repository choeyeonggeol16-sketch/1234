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
    private static final Set<String> LEGACY_KEYS = Set.of("name", "min_enchant", "effect", "effect_target",
            "base_chance", "chance_per_enchant", "chance_stat", "chance_stat_weight", "min_damage", "max_damage",
            "damage_stat", "damage_stat_weight", "element", "magic", "legacy_physical_mr");
    private static final Set<String> KEYS = Set.of("name", "kind", "formula", "source", "min_enchant",
            "effect", "effect_target", "effect_type", "base_chance", "chance_per_enchant", "chance_origin",
            "chance_stat", "chance_stat_weight", "chance_stat_before_enchant", "min_damage", "max_damage",
            "damage_stat", "damage_stat_weight", "element", "magic", "legacy_physical_mr", "critical",
            "counter_magic", "erase_mode", "damage_enchant_floor", "damage_enchant_weight", "damage_per_enchant",
            "sp_weight", "clamp_damage", "dice_count", "dice_sides", "fixed_damage", "status_skill", "status_ms",
            "status_chance",
            "delay_ms", "hits", "interval_ms", "radius", "drain_min", "drain_max", "drain_divisor",
            "drain_enhance_from", "drain_enhance_base", "drain_cap", "drain_mr_limit", "doll", "earring");
    private CWeaponEnchantMagic() {}

    public enum Kind {
        RANGE, SP_SCALE, MP_DRAIN, MP_DRAIN_DAMAGE, HP_DRAIN, HP_DRAIN_DAMAGE, STATUS, AREA, MULTI_HIT,
        DICE, FIXED, SPECIAL
    }

    public enum Formula { LEGACY_RANGE, RAW_RANGE, INT_ADDER, LEGENDARY_SP, STAT_SP, DICE, MIND_BREAK }
    public enum EffectTarget { ATTACKER, TARGET }
    public enum EffectType { SKILL_SOUND, ATTACK_SKILL }
    public enum Stat { NONE, STR, DEX, CON, WIS, INT, CHA }
    public enum EraseMode { NONE, MR, CONSUME_ON_EFFECT }
    public enum Source { EXISTING, SUPPLIED_DB, BALANCE_ESTIMATE, HISTORICAL_MEASUREMENT }

    public record Definition(int itemId, String name, Kind kind, Formula formula, Source source, int minimumEnchant,
            int effectId, EffectTarget effectTarget, EffectType effectType, int baseChancePercent,
            int chancePerEnchantPercent, int chanceEnchantOrigin, Stat chanceStat, int chanceStatWeightPercent,
            boolean chanceStatBeforeEnchant, int minimumDamage, int maximumDamage, Stat damageStat,
            int damageStatWeightPercent, int element, boolean magic, boolean usesLegacyPhysicalMr, boolean critical,
            boolean counterMagic, EraseMode eraseMode, int damageEnchantFloor, int damageEnchantWeightPercent,
            int damagePerEnchant, int spWeightPercent, boolean clampDamage, int diceCount, int diceSides,
            int fixedDamage, int statusSkillId, int statusMillis, int delayMillis, int hitCount, int intervalMillis,
            int areaRadius, int drainMinimum, int drainMaximum, int drainDivisor, int drainEnhanceFrom,
            int drainEnhanceBase, int drainCap, int drainMrLimit, boolean dollEligible, boolean earringEligible,
            int statusBaseChancePercent) implements Serializable {
        @Serial private static final long serialVersionUID = 1L;

        public Definition {
            // Older serialized records lack every field that describes the trigger kind and interactions.
            if (kind == null && formula == null && source == null && effectType == null && eraseMode == null
                    && hitCount == 0) {
                kind = Kind.RANGE;
                formula = Formula.LEGACY_RANGE;
                source = Source.EXISTING;
                effectType = EffectType.SKILL_SOUND;
                chanceEnchantOrigin = defaultChanceOrigin(minimumEnchant);
                counterMagic = magic;
                eraseMode = magic ? EraseMode.MR : EraseMode.NONE;
                clampDamage = true;
                hitCount = 1;
            }
            if (itemId <= 0 || name == null || name.isBlank() || name.chars().anyMatch(Character::isISOControl)
                    || kind == null || formula == null || source == null || effectTarget == null || effectType == null
                    || chanceStat == null || damageStat == null || eraseMode == null) {
                throw new IllegalArgumentException("Invalid weapon trigger identity or missing enum");
            }
            requireRange("min_enchant", minimumEnchant, 0, Byte.MAX_VALUE);
            requireRange("effect", effectId, 0, 0xffff);
            requireRange("base_chance", baseChancePercent, 0, 100);
            requireRange("chance_per_enchant", chancePerEnchantPercent, 0, 100);
            requireRange("chance_origin", chanceEnchantOrigin, 0, minimumEnchant);
            requireRange("chance_stat_weight", chanceStatWeightPercent, 0, 100);
            requireRange("min_damage", minimumDamage, 0, 1_000_000);
            requireRange("max_damage", maximumDamage, minimumDamage, 1_000_000);
            requireRange("damage_stat_weight", damageStatWeightPercent, 0, 100);
            requireRange("damage_enchant_floor", damageEnchantFloor, 0, Byte.MAX_VALUE);
            requireRange("damage_enchant_weight", damageEnchantWeightPercent, 0, 100);
            requireRange("damage_per_enchant", damagePerEnchant, 0, 10_000);
            requireRange("sp_weight", spWeightPercent, 0, 1_000);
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
            requireRange("drain_enhance_from", drainEnhanceFrom, 0, Byte.MAX_VALUE);
            requireRange("drain_enhance_base", drainEnhanceBase, 0, 1_000);
            requireRange("drain_cap", drainCap, 0, 10_000);
            requireRange("drain_mr_limit", drainMrLimit, 0, 10_000);
            switch (element) {
                case L1Skills.ATTR_NONE, L1Skills.ATTR_EARTH, L1Skills.ATTR_FIRE, L1Skills.ATTR_WATER,
                     L1Skills.ATTR_WIND -> { }
                default -> throw new IllegalArgumentException("Unsupported weapon trigger element " + element);
            }
            if (baseChancePercent == 0 && chancePerEnchantPercent == 0) {
                throw new IllegalArgumentException("An enabled weapon trigger needs a nonzero chance");
            }
            if ((!magic && requiresMagic(kind, critical, counterMagic, eraseMode, dollEligible, earringEligible))
                    || (magic && usesLegacyPhysicalMr)) {
                throw new IllegalArgumentException("Incompatible weapon attack flags");
            }
            if (kind == Kind.FIXED && (formula != Formula.RAW_RANGE || magic || usesLegacyPhysicalMr
                    || element != L1Skills.ATTR_NONE || diceCount != 0 || fixedDamage != 0
                    || damagePerEnchant != 0 || damageEnchantWeightPercent != 0 || damageStatWeightPercent != 0)) {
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
            if (formula == Formula.MIND_BREAK && (kind != Kind.MP_DRAIN_DAMAGE || !magic
                    || element != L1Skills.ATTR_NONE || drainMrLimit != 0 || clampDamage
                    || minimumDamage != 0 || maximumDamage != 0 || damageStat != Stat.NONE
                    || damageStatWeightPercent != 0 || damagePerEnchant != 0 || damageEnchantFloor != 0
                    || damageEnchantWeightPercent != 0 || spWeightPercent != 0
                    || diceCount != 0 || diceSides != 0 || fixedDamage != 0)) {
                throw new IllegalArgumentException("Mind Break uses displayed SP only and ignores MR and element");
            }
            if (kind == Kind.HP_DRAIN && drainDivisor > 0
                    && (magic || delayMillis != 0 || drainMinimum != 0 || drainMaximum != 0)) {
                throw new IllegalArgumentException("Weapon damage based recovery needs an immediate physical hit");
            }
            if ((kind == Kind.DICE || formula == Formula.DICE) && (diceCount == 0 || diceSides == 0)) {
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
        }

        public Definition(int itemId, String name, Kind kind, Formula formula, Source source, int minimumEnchant,
                int effectId, EffectTarget effectTarget, EffectType effectType, int baseChancePercent,
                int chancePerEnchantPercent, int chanceEnchantOrigin, Stat chanceStat, int chanceStatWeightPercent,
                boolean chanceStatBeforeEnchant, int minimumDamage, int maximumDamage, Stat damageStat,
                int damageStatWeightPercent, int element, boolean magic, boolean usesLegacyPhysicalMr, boolean critical,
                boolean counterMagic, EraseMode eraseMode, int damageEnchantFloor, int damageEnchantWeightPercent,
                int damagePerEnchant, int spWeightPercent, boolean clampDamage, int diceCount, int diceSides,
                int fixedDamage, int statusSkillId, int statusMillis, int delayMillis, int hitCount, int intervalMillis,
                int areaRadius, int drainMinimum, int drainMaximum, int drainDivisor, int drainEnhanceFrom,
                int drainEnhanceBase, int drainCap, int drainMrLimit, boolean dollEligible, boolean earringEligible) {
            this(itemId, name, kind, formula, source, minimumEnchant, effectId, effectTarget, effectType,
                    baseChancePercent, chancePerEnchantPercent, chanceEnchantOrigin, chanceStat, chanceStatWeightPercent,
                    chanceStatBeforeEnchant, minimumDamage, maximumDamage, damageStat, damageStatWeightPercent,
                    element, magic, usesLegacyPhysicalMr, critical, counterMagic, eraseMode, damageEnchantFloor,
                    damageEnchantWeightPercent, damagePerEnchant, spWeightPercent, clampDamage, diceCount, diceSides,
                    fixedDamage, statusSkillId, statusMillis, delayMillis, hitCount, intervalMillis, areaRadius,
                    drainMinimum, drainMaximum, drainDivisor, drainEnhanceFrom, drainEnhanceBase, drainCap, drainMrLimit,
                    dollEligible, earringEligible, 0);
        }

        public boolean allows(int enchant) {
            return minimumEnchant == 0 || enchant >= minimumEnchant;
        }

        public int chancePercent(int enchant, int actorStat) {
            if (!allows(enchant)) return 0;
            final long enchantChance = Math.max(0L, (long) enchant - chanceEnchantOrigin) * chancePerEnchantPercent;
            final int stat = chanceStat == Stat.NONE || statusBaseChancePercent > 0 ? 0 : actorStat;
            if (chanceStatBeforeEnchant) {
                final long weightedBase = baseChancePercent + (long) baseChancePercent * stat * chanceStatWeightPercent / 100;
                return (int) Math.clamp(weightedBase + enchantChance, 0L, 100L);
            }
            final long chance = baseChancePercent + enchantChance;
            final double weight = stat * (chanceStatWeightPercent * 0.01D);
            return (int) Math.clamp(chance + chance * weight, 0D, 100D);
        }

        public int statusChancePercent(int enchant, int actorStat) {
            if (!allows(enchant) || statusBaseChancePercent == 0) return 0;
            final double weight = chanceStat == Stat.NONE ? 0D : actorStat * (chanceStatWeightPercent * 0.01D);
            return (int) Math.clamp(statusBaseChancePercent + statusBaseChancePercent * weight, 0D, 100D);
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
            final boolean legacy = values.keySet().equals(LEGACY_KEYS);
            final Definition definition = new Definition(id, values.get("name"),
                    Kind.valueOf(values.getOrDefault("kind", "RANGE")),
                    Formula.valueOf(values.getOrDefault("formula", "LEGACY_RANGE")),
                    Source.valueOf(values.getOrDefault("source", "EXISTING")), minimumEnchant,
                    number(values, "effect"), EffectTarget.valueOf(values.getOrDefault("effect_target", "TARGET")),
                    EffectType.valueOf(values.getOrDefault("effect_type", "SKILL_SOUND")), number(values, "base_chance"),
                    number(values, "chance_per_enchant"), number(values, "chance_origin", defaultChanceOrigin(minimumEnchant)),
                    Stat.valueOf(values.getOrDefault("chance_stat", "NONE")), number(values, "chance_stat_weight"),
                    flag(values, "chance_stat_before_enchant"), number(values, "min_damage"), number(values, "max_damage"),
                    Stat.valueOf(values.getOrDefault("damage_stat", "NONE")), number(values, "damage_stat_weight"),
                    element(values.getOrDefault("element", "NONE")), magic,
                    flag(values, "legacy_physical_mr"), flag(values, "critical"),
                    legacy ? magic : flag(values, "counter_magic"),
                    legacy && magic ? EraseMode.MR : EraseMode.valueOf(values.getOrDefault("erase_mode", "NONE")),
                    number(values, "damage_enchant_floor"),
                    number(values, "damage_enchant_weight"), number(values, "damage_per_enchant"), number(values, "sp_weight"),
                    legacy || flag(values, "clamp_damage"), number(values, "dice_count"), number(values, "dice_sides"),
                    number(values, "fixed_damage"), number(values, "status_skill"), number(values, "status_ms"),
                    number(values, "delay_ms"), number(values, "hits", 1), number(values, "interval_ms"), number(values, "radius"),
                    number(values, "drain_min"), number(values, "drain_max"), number(values, "drain_divisor"),
                    number(values, "drain_enhance_from"), number(values, "drain_enhance_base"), number(values, "drain_cap"),
                    number(values, "drain_mr_limit"), flag(values, "doll"), flag(values, "earring"),
                    number(values, "status_chance"));
            if (definitions.putIfAbsent(id, definition) != null) {
                throw new IllegalArgumentException("Duplicate trigger for weapon " + id);
            }
        });
        if (definitions.isEmpty()) throw new IllegalStateException(source + ": no weapon trigger definitions");
        return definitions;
    }

    private static int defaultChanceOrigin(int minimumEnchant) {
        return Math.max(0, minimumEnchant - 1);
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
