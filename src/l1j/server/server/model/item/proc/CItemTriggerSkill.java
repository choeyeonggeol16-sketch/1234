package l1j.server.server.model.item.proc;

import java.io.BufferedReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.item.EquipmentBaseOptions;
import l1j.server.server.model.item.ItemScript;

/** Shared immutable armor and accessory trigger definitions. */
public final class CItemTriggerSkill {
    private static final String FILE_NAME = "item-trigger-skill.txt";
    private static final String PATH_PROPERTY = "rkern.item.triggerSkill";
    private static final int FULL_CHANCE = 10_000;
    private static volatile Snapshot active;

    private CItemTriggerSkill() {}

    public enum Event { ON_ATTACK, ON_SKILL, ON_TAKING_DAMAGE, BEFORE_LOW_HP }
    public enum Target { SELF, ATTACK_RESULT, DAMAGE_RESULT }

    public enum Kind {
        MELEE_CRITICAL(Event.ON_ATTACK, Target.ATTACK_RESULT),
        RANGED_CRITICAL(Event.ON_ATTACK, Target.ATTACK_RESULT),
        MAGIC_CRITICAL(Event.ON_SKILL, Target.ATTACK_RESULT),
        HP_RECOVERY(Event.ON_TAKING_DAMAGE, Target.SELF),
        MP_RECOVERY(Event.ON_TAKING_DAMAGE, Target.SELF),
        DAMAGE_REDUCTION(Event.ON_TAKING_DAMAGE, Target.DAMAGE_RESULT),
        BONUS_PHYSICAL_DAMAGE(Event.ON_ATTACK, Target.ATTACK_RESULT),
        HALPHAS_BLESSING(Event.ON_TAKING_DAMAGE, Target.SELF),
        HALPHAS_DIVINITY(Event.BEFORE_LOW_HP, Target.SELF),
        SPELL_DAMAGE_REDUCTION(Event.ON_TAKING_DAMAGE, Target.DAMAGE_RESULT);

        private final Event event;
        private final Target target;

        Kind(Event event, Target target) {
            this.event = event;
            this.target = target;
        }
    }

    public enum Profile { STANDARD, PUMPKIN_LEGACY, HALPHAS_UNVERIFIED, HALPHAS_DIVINE, HALPHAS_BLESSING }
    public enum Visibility { NONE, SELF, BROADCAST, SELF_AND_BROADCAST, SELF_AND_PARTY }

    public record AmountRange(int min, int max, boolean maximumInclusive) {}

    public record Divine(int hpThreshold, int durationMillis, long baseReuseMillis,
            long reusePerEnchantMillis, long minimumReuseMillis, int basePvpReduction,
            int pvpReductionPerEnchant) {
        public long reuseMillis(int enchant) {
            return Math.max(minimumReuseMillis, baseReuseMillis - reusePerEnchantMillis * Math.max(0L, enchant));
        }

        public int pvpReduction(int enchant) {
            return (int) Math.min(Integer.MAX_VALUE,
                    basePvpReduction + (long) pvpReductionPerEnchant * Math.max(0, enchant));
        }
    }

    private record BlessingAmount(int min, int max, int perEnchant) {
        private int at(int base, int enchant) {
            return (int) Math.min(0xFFFF, base + (long) perEnchant * Math.max(0, enchant));
        }
    }

    /** Inclusive healing ranges and one chance roll for the paired recovery. */
    public static final class Blessing {
        private final int baseChance;
        private final int chancePerEnchant;
        private final int maximumChance;
        private final BlessingAmount hp;
        private final BlessingAmount mp;
        private final long reuseMillis;
        private final int lowEffect;
        private final int middleEffect;
        private final int highEffect;
        private final Visibility visibility;

        private Blessing(int[] chance, BlessingAmount hp, BlessingAmount mp,
                long reuseMillis, int[] effects, Visibility visibility) {
            baseChance = chance[0];
            chancePerEnchant = chance[1];
            maximumChance = chance[2];
            this.hp = hp;
            this.mp = mp;
            this.reuseMillis = reuseMillis;
            lowEffect = effects[0];
            middleEffect = effects[1];
            highEffect = effects[2];
            this.visibility = visibility;
        }

        public int chanceBasisPoints(int enchant) {
            return (int) Math.min(maximumChance, baseChance + (long) chancePerEnchant * Math.max(0, enchant));
        }

        public int minHp(int enchant) { return hp.at(hp.min(), enchant); }
        public int maxHp(int enchant) { return hp.at(hp.max(), enchant); }
        public int minMp(int enchant) { return mp.at(mp.min(), enchant); }
        public int maxMp(int enchant) { return mp.at(mp.max(), enchant); }
        public long reuseMillis() { return reuseMillis; }
        public Visibility visibility() { return visibility; }

        public int effectId(int enchant) {
            if (enchant < 3) return lowEffect;
            return enchant < 5 ? middleEffect : highEffect;
        }
    }

    private record AmountTier(int fromEnchant, AmountRange range) {}
    private record Chance(int base, int aboveEnchant, int perLevel, int maximum) {}
    private record Scale(int aboveEnchant, int basisPoints) {}
    private record SpellReduction(int percent, int[] skillIds) {}

    private static final Chance NEVER = new Chance(0, 0, 0, FULL_CHANCE);
    private static final Chance ALWAYS = new Chance(FULL_CHANCE, 0, 0, FULL_CHANCE);
    private static final Scale NO_SCALE = new Scale(0, 0);
    private static final AmountTier ZERO_AMOUNT = new AmountTier(
            Integer.MIN_VALUE, new AmountRange(0, 0, true));
    private static final List<AmountTier> NO_AMOUNT = List.of(ZERO_AMOUNT);

    public static final class Definition {
        private final int itemId;
        private final Kind kind;
        private final Profile profile;
        private final int minimumEnchant;
        private final Chance chance;
        private final List<AmountTier> amounts;
        private final Scale scale;
        private final long reuseMillis;
        private final int effectId;
        private final Visibility visibility;
        private final int priority;
        private final String disabledReason;
        private final Divine divine;
        private final Blessing blessing;
        private final SpellReduction spellReduction;

        private Definition(int itemId, Kind kind, Profile profile, int minimumEnchant,
                Chance chance, List<AmountTier> amounts, Scale scale, long reuseMillis,
                int effectId, Visibility visibility, int priority, String disabledReason, Divine divine,
                Blessing blessing, SpellReduction spellReduction) {
            this.itemId = itemId;
            this.kind = kind;
            this.profile = profile;
            this.minimumEnchant = minimumEnchant;
            this.chance = chance;
            this.amounts = amounts;
            this.scale = scale;
            this.reuseMillis = reuseMillis;
            this.effectId = effectId;
            this.visibility = visibility;
            this.priority = priority;
            this.disabledReason = disabledReason;
            this.divine = divine;
            this.blessing = blessing;
            this.spellReduction = spellReduction;
        }

        public int itemId() { return itemId; }
        public Kind kind() { return kind; }
        public Event event() { return kind.event; }
        public Target target() { return kind.target; }
        public Profile profile() { return profile; }
        public boolean enabled() { return disabledReason == null; }
        public String disabledReason() { return disabledReason; }
        public long reuseMillis() { return reuseMillis; }
        public int effectId() { return effectId; }
        public Visibility visibility() { return visibility; }
        public int priority() { return priority; }
        public Divine divine() { return divine; }
        public Blessing blessing() { return blessing; }

        public int chanceBasisPoints(int enchant) {
            if (blessing != null) return blessing.chanceBasisPoints(enchant);
            if (enchant < minimumEnchant) return 0;
            final long extra = Math.max(0L, (long) enchant - chance.aboveEnchant());
            return (int) Math.min(chance.maximum(), chance.base() + extra * chance.perLevel());
        }

        public int spellReductionPercent(int skillId) {
            return spellReduction != null && Arrays.binarySearch(spellReduction.skillIds(), skillId) >= 0
                    ? spellReduction.percent() : 0;
        }

        public AmountRange amount(int enchant) {
            for (int i = amounts.size() - 1; i > 0; i--) {
                final AmountTier tier = amounts.get(i);
                if (enchant >= tier.fromEnchant()) return tier.range();
            }
            return amounts.getFirst().range();
        }

        public double scaleAmount(int raw, int enchant) {
            if (scale.basisPoints() == 0) return raw;
            final AmountRange range = amount(enchant);
            if (range.min() == range.max()) return raw;
            final long levels = Math.max(0L, (long) enchant - scale.aboveEnchant());
            return raw + raw * (levels * (scale.basisPoints() / (double) FULL_CHANCE));
        }
    }

    public static final class Snapshot {
        private final String source;
        private final long generation;
        private final TIntObjectHashMap<List<Definition>> byItem;

        private Snapshot(String source, long generation, TIntObjectHashMap<List<Definition>> byItem) {
            this.source = source;
            this.generation = generation;
            this.byItem = byItem;
        }

        public String source() { return source; }
        public long generation() { return generation; }
        public boolean hasItem(int itemId) { return byItem.containsKey(itemId); }

        public List<Definition> definitionsFor(int itemId) {
            final List<Definition> definitions = byItem.get(itemId);
            return definitions == null ? List.of() : definitions;
        }

        private void requireSameTopology(Snapshot next) {
            if (byItem.size() != next.byItem.size()) throw changedTopology(next.source);
            byItem.forEachEntry((id, definitions) -> {
                final List<Definition> updated = next.definitionsFor(id);
                if (definitions.size() != updated.size()) throw changedTopology(next.source);
                for (int i = 0; i < definitions.size(); i++) {
                    final Definition old = definitions.get(i);
                    final Definition replacement = updated.get(i);
                    if (old.kind() != replacement.kind() || old.priority() != replacement.priority()) {
                        throw changedTopology(next.source);
                    }
                }
                return true;
            });
        }
    }

    public static Snapshot current() {
        final Snapshot current = active;
        return current == null ? initialize() : current;
    }

    public static synchronized Snapshot initialize() {
        if (active == null) active = load(1L);
        return active;
    }

    public static synchronized Snapshot reload() {
        final Snapshot previous = active;
        final Snapshot next = load(previous == null ? 1L : previous.generation + 1L);
        if (previous != null) previous.requireSameTopology(next);
        active = next;
        return next;
    }

    private static IllegalStateException changedTopology(String source) {
        return new IllegalStateException(source + " changes item IDs, trigger order or reduction priority; restart required");
    }

    private static Snapshot load(long generation) {
        final EquipmentBaseOptions equipment = EquipmentBaseOptions.load();
        return ItemScript.load(FILE_NAME, PATH_PROPERTY,
                (source, reader) -> parse(source, reader, equipment, generation));
    }

    private static Snapshot parse(String source, BufferedReader reader,
            EquipmentBaseOptions equipment, long generation) throws IOException {
        final var parsed = new TIntObjectHashMap<ArrayList<Definition>>();
        ItemScript.readRows(source, reader, row -> {
            final Definition definition = parseDefinition(row);
            equipment.requireRow(false, definition.itemId());
            // Ignore the obsolete melee entry in older external Valakas magic-armor scripts.
            if (definition.itemId() == 22211 && definition.kind() == Kind.MELEE_CRITICAL) return;
            var existing = parsed.get(definition.itemId());
            if (existing == null) {
                existing = new ArrayList<>(2);
                parsed.put(definition.itemId(), existing);
            }
            for (Definition old : existing) {
                if (definition.kind() == old.kind()) {
                    throw new IllegalArgumentException("Duplicate " + definition.kind()
                            + " for item " + definition.itemId());
                }
            }
            existing.add(definition);
        });
        requireActive(source, parsed, Kind.HP_RECOVERY, 22200, 22201, 22202, 22203, 900029, 900045, 900070);
        requireActive(source, parsed, Kind.MP_RECOVERY, 22204, 22205, 22206, 22207);
        requireActive(source, parsed, Kind.DAMAGE_REDUCTION,
                22226, 22229, 22263, 222332, 222337, 900046, 900071, 900090);
        requireActive(source, parsed, Kind.MELEE_CRITICAL, 22208, 22209);
        requireActive(source, parsed, Kind.RANGED_CRITICAL, 22210);
        requireActive(source, parsed, Kind.MAGIC_CRITICAL, 22211);
        requireActive(source, parsed, Kind.BONUS_PHYSICAL_DAMAGE, 222340, 222341);
        for (int id = 123111; id <= 123113; id++) {
            if (parsed.get(id) == null || parsed.get(id).size() != 2) {
                throw new IllegalStateException(source + " requires both Halphas triggers for item " + id);
            }
        }
        final var definitions = new TIntObjectHashMap<List<Definition>>(parsed.size());
        parsed.forEachEntry((id, list) -> {
            definitions.put(id, List.copyOf(list));
            return true;
        });
        return new Snapshot(source, generation, definitions);
    }

    private static void requireActive(String source, TIntObjectHashMap<ArrayList<Definition>> definitions,
            Kind kind, int... itemIds) {
        for (int itemId : itemIds) {
            final List<Definition> item = definitions.get(itemId);
            if (item == null || item.stream().noneMatch(definition -> definition.kind() == kind && definition.enabled())) {
                throw new IllegalStateException(source + " is missing active " + kind + " for item " + itemId);
            }
        }
    }

    private enum Option {
        PROFILE, MINIMUM_ENCHANT, CHANCE, AMOUNTS, AMOUNT_SCALE, MAXIMUM,
        REUSE, FX, VISIBILITY, PRIORITY, REASON,
        HP_THRESHOLD, DURATION, REUSE_PER_ENCHANT, MINIMUM_REUSE, PVP_REDUCTION, PVP_PER_ENCHANT,
        HP, MP, SPELLS, REDUCTION
    }

    private static final EnumSet<Option> DIVINE_FIELDS = EnumSet.of(Option.HP_THRESHOLD, Option.DURATION,
            Option.REUSE_PER_ENCHANT, Option.MINIMUM_REUSE, Option.PVP_REDUCTION, Option.PVP_PER_ENCHANT);
    private static final EnumSet<Option> DIVINE_OPTIONS = divineOptions();
    private static final EnumSet<Option> BLESSING_OPTIONS = EnumSet.of(Option.CHANCE,
            Option.HP, Option.MP, Option.REUSE, Option.FX, Option.VISIBILITY);
    private static final EnumSet<Option> SPELL_REDUCTION_OPTIONS = EnumSet.of(
            Option.CHANCE, Option.SPELLS, Option.REDUCTION);

    private static EnumSet<Option> divineOptions() {
        final EnumSet<Option> options = EnumSet.copyOf(DIVINE_FIELDS);
        options.addAll(EnumSet.of(Option.REUSE, Option.FX, Option.VISIBILITY));
        return options;
    }

    private static Definition parseDefinition(String[] row) {
        if (row.length < 4) throw new IllegalArgumentException("Expected status, item ID, kind and options");
        final boolean enabled = switch (row[0]) {
            case "active" -> true;
            case "disabled" -> false;
            default -> throw new IllegalArgumentException("Expected active or disabled");
        };
        final int itemId = Integer.parseInt(row[1]);
        if (itemId <= 0) throw new IllegalArgumentException("Invalid item ID " + itemId);
        final Kind kind = Kind.valueOf(row[2]);
        final var options = new EnumMap<Option, String>(Option.class);
        for (int i = 3; i < row.length; i++) {
            final int equal = row[i].indexOf('=');
            if (equal <= 0 || equal == row[i].length() - 1) {
                throw new IllegalArgumentException("Expected option=value in " + row[i]);
            }
            final Option option = Option.valueOf(row[i].substring(0, equal).toUpperCase(Locale.ROOT));
            if (options.putIfAbsent(option, row[i].substring(equal + 1)) != null) {
                throw new IllegalArgumentException("Duplicate option " + option);
            }
        }

        final boolean halphas = itemId >= 123111 && itemId <= 123113;
        final boolean halphasKind = kind == Kind.HALPHAS_BLESSING || kind == Kind.HALPHAS_DIVINITY;
        if (halphas != halphasKind) throw new IllegalArgumentException("Invalid Halphas item or trigger kind");
        if (kind == Kind.HALPHAS_DIVINITY) return parseDivine(itemId, enabled, options);
        if (kind == Kind.HALPHAS_BLESSING) return parseBlessing(itemId, enabled, options);
        if (options.containsKey(Option.HP) || options.containsKey(Option.MP)) {
            throw new IllegalArgumentException("hp and mp require Halphas Blessing");
        }
        if (!enabled || options.containsKey(Option.REASON)) {
            throw new IllegalArgumentException("Only Halphas Blessing may be disabled");
        }
        if (kind == Kind.SPELL_DAMAGE_REDUCTION) return parseSpellReduction(itemId, options);
        if (options.containsKey(Option.SPELLS) || options.containsKey(Option.REDUCTION)) {
            throw new IllegalArgumentException("spells and reduction require SPELL_DAMAGE_REDUCTION");
        }
        for (Option option : DIVINE_FIELDS) {
            if (options.containsKey(option)) throw new IllegalArgumentException(option + " requires Halphas Divine");
        }

        final Profile profile = Profile.valueOf(options.getOrDefault(Option.PROFILE, "STANDARD"));
        if (profile != (itemId == 900029 && kind == Kind.HP_RECOVERY
                ? Profile.PUMPKIN_LEGACY : Profile.STANDARD)) {
            throw new IllegalArgumentException("Invalid profile for item " + itemId + " and kind " + kind);
        }

        final int minimumEnchant = integer(options, Option.MINIMUM_ENCHANT, Integer.MIN_VALUE);
        final Chance chance = parseChance(require(options, Option.CHANCE));
        final boolean maximumInclusive = switch (options.getOrDefault(Option.MAXIMUM, "inclusive")) {
            case "inclusive" -> true;
            case "exclusive" -> false;
            default -> throw new IllegalArgumentException("maximum must be inclusive or exclusive");
        };
        final List<AmountTier> amounts = parseAmounts(kind, options.get(Option.AMOUNTS), maximumInclusive);
        final Scale scale = parseScale(options.get(Option.AMOUNT_SCALE));
        if (scale.basisPoints() != 0 && profile != Profile.PUMPKIN_LEGACY) {
            throw new IllegalArgumentException("amount_scale is only supported by PUMPKIN_LEGACY");
        }

        final long reuse = Long.parseLong(options.getOrDefault(Option.REUSE, "0"));
        if (reuse < 0L || reuse > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid reuse milliseconds");
        if (profile == Profile.PUMPKIN_LEGACY) {
            if (reuse == 0L) throw new IllegalArgumentException("Pumpkin requires a positive reuse");
        } else if (reuse != 0L && kind != Kind.MP_RECOVERY) {
            throw new IllegalArgumentException("Reuse is not supported for " + kind);
        }
        final int effectId = integer(options, Option.FX, 0);
        final Visibility visibility = Visibility.valueOf(options.getOrDefault(Option.VISIBILITY, "NONE"));
        if (effectId < 0 || effectId > 0xFFFF || visibility == Visibility.SELF_AND_PARTY
                || (effectId == 0) != (visibility == Visibility.NONE)) {
            throw new IllegalArgumentException("Invalid effect ID or visibility");
        }
        final int priority = integer(options, Option.PRIORITY, 0);
        if (kind == Kind.DAMAGE_REDUCTION ? priority <= 0 : priority != 0) {
            throw new IllegalArgumentException("Only reduction triggers have a positive priority");
        }
        return new Definition(itemId, kind, profile, minimumEnchant, chance, amounts,
                scale, reuse, effectId, visibility, priority, null, null, null, null);
    }

    private static Definition parseSpellReduction(int itemId, EnumMap<Option, String> options) {
        if (!options.keySet().equals(SPELL_REDUCTION_OPTIONS)) {
            throw new IllegalArgumentException("Spell damage reduction requires chance, spells and reduction");
        }
        final Chance chance = parseChance(require(options, Option.CHANCE));
        final int percent = Integer.parseInt(require(options, Option.REDUCTION));
        if (percent <= 0 || percent > 100) {
            throw new IllegalArgumentException("reduction must be a percentage from 1 to 100");
        }
        final String[] values = require(options, Option.SPELLS).split(",", -1);
        final int[] skillIds = new int[values.length];
        for (int i = 0; i < values.length; i++) skillIds[i] = Integer.parseInt(values[i].strip());
        Arrays.sort(skillIds);
        if (skillIds[0] <= 0) throw new IllegalArgumentException("spells requires positive skill IDs");
        for (int i = 1; i < skillIds.length; i++) {
            if (skillIds[i - 1] == skillIds[i]) throw new IllegalArgumentException("Duplicate spell ID " + skillIds[i]);
        }
        return new Definition(itemId, Kind.SPELL_DAMAGE_REDUCTION, Profile.STANDARD, Integer.MIN_VALUE,
                chance, NO_AMOUNT, NO_SCALE, 0L, 0, Visibility.NONE, 0, null, null, null,
                new SpellReduction(percent, skillIds));
    }

    private static Definition parseBlessing(int itemId, boolean enabled, EnumMap<Option, String> options) {
        if (!enabled) {
            final String reason = options.get(Option.REASON);
            if (options.size() != 1 || reason == null || reason.isBlank()) {
                throw new IllegalArgumentException("Disabled Halphas Blessing requires only a reason");
            }
            return new Definition(itemId, Kind.HALPHAS_BLESSING, Profile.HALPHAS_UNVERIFIED, Integer.MIN_VALUE,
                    NEVER, NO_AMOUNT, NO_SCALE, 0L, 0, Visibility.NONE, 0, reason, null, null, null);
        }
        if (!options.keySet().equals(BLESSING_OPTIONS)) {
            throw new IllegalArgumentException("Active Halphas Blessing requires all Blessing options");
        }
        final int[] chance = blessingValues(require(options, Option.CHANCE), "chance", FULL_CHANCE);
        if (chance[0] > chance[2]) throw new IllegalArgumentException("Blessing chance exceeds its maximum");
        final BlessingAmount hp = parseBlessingAmount(require(options, Option.HP), "hp");
        final BlessingAmount mp = parseBlessingAmount(require(options, Option.MP), "mp");
        final long reuse = Long.parseLong(require(options, Option.REUSE));
        if (reuse < 0L || reuse > Integer.MAX_VALUE) throw new IllegalArgumentException("Invalid Blessing reuse milliseconds");
        final int[] effects = blessingValues(require(options, Option.FX), "fx", 0xFFFF);
        final Visibility visibility = Visibility.valueOf(require(options, Option.VISIBILITY));
        final boolean audible = effects[0] != 0 || effects[1] != 0 || effects[2] != 0;
        if (visibility == Visibility.SELF_AND_PARTY || (audible && visibility == Visibility.NONE)) {
            throw new IllegalArgumentException("Invalid Blessing effect visibility");
        }
        final var blessing = new Blessing(chance, hp, mp, reuse, effects, visibility);
        return new Definition(itemId, Kind.HALPHAS_BLESSING, Profile.HALPHAS_BLESSING, Integer.MIN_VALUE,
                NEVER, NO_AMOUNT, NO_SCALE, reuse, effects[0], visibility, 0, null, null, blessing, null);
    }

    private static BlessingAmount parseBlessingAmount(String raw, String option) {
        final int[] values = blessingValues(raw, option, 0xFFFF);
        if (values[0] == 0 || values[0] > values[1]) {
            throw new IllegalArgumentException("Invalid Blessing " + option + " recovery range");
        }
        return new BlessingAmount(values[0], values[1], values[2]);
    }

    private static int[] blessingValues(String raw, String option, int maximum) {
        final String[] parts = raw.split(":", -1);
        if (parts.length != 3) throw new IllegalArgumentException("Blessing " + option + " needs three values");
        final int[] values = new int[parts.length];
        for (int i = 0; i < parts.length; i++) {
            final int value = Integer.parseInt(parts[i]);
            if (value < 0 || value > maximum) {
                throw new IllegalArgumentException("Invalid Blessing " + option + " value " + value);
            }
            values[i] = value;
        }
        return values;
    }

    private static Definition parseDivine(int itemId, boolean enabled, EnumMap<Option, String> options) {
        if (!enabled || !options.keySet().equals(DIVINE_OPTIONS)) {
            throw new IllegalArgumentException("Halphas Divine requires all Divine options");
        }
        final int threshold = Integer.parseInt(require(options, Option.HP_THRESHOLD));
        final int duration = Integer.parseInt(require(options, Option.DURATION));
        final long baseReuse = Long.parseLong(require(options, Option.REUSE));
        final long reusePerEnchant = Long.parseLong(require(options, Option.REUSE_PER_ENCHANT));
        final long minimumReuse = Long.parseLong(require(options, Option.MINIMUM_REUSE));
        final int pvpReduction = Integer.parseInt(require(options, Option.PVP_REDUCTION));
        final int pvpPerEnchant = Integer.parseInt(require(options, Option.PVP_PER_ENCHANT));
        final int effectId = Integer.parseInt(require(options, Option.FX));
        final Visibility visibility = Visibility.valueOf(require(options, Option.VISIBILITY));
        if (threshold <= 0 || duration <= 0 || baseReuse <= 0L || baseReuse > Integer.MAX_VALUE
                || reusePerEnchant < 0L || reusePerEnchant > baseReuse
                || minimumReuse <= 0L || minimumReuse > baseReuse || duration > minimumReuse
                || pvpReduction <= 0 || pvpReduction > 0xFFFF || pvpPerEnchant < 0 || pvpPerEnchant > 0xFFFF
                || effectId <= 0 || effectId > 0xFFFF || visibility != Visibility.SELF_AND_PARTY) {
            throw new IllegalArgumentException("Invalid Halphas Divine threshold, duration, reuse, reduction or effect");
        }
        final var divine = new Divine(threshold, duration, baseReuse, reusePerEnchant,
                minimumReuse, pvpReduction, pvpPerEnchant);
        return new Definition(itemId, Kind.HALPHAS_DIVINITY, Profile.HALPHAS_DIVINE, Integer.MIN_VALUE,
                ALWAYS, NO_AMOUNT, NO_SCALE, baseReuse, effectId, visibility, 0, null, divine, null, null);
    }

    private static String require(EnumMap<Option, String> options, Option option) {
        final String value = options.get(option);
        if (value == null) throw new IllegalArgumentException("Missing " + option);
        return value;
    }

    private static int integer(EnumMap<Option, String> options, Option option, int fallback) {
        final String value = options.get(option);
        return value == null ? fallback : Integer.parseInt(value);
    }

    private static int basisPoints(String raw) {
        final int value = Integer.parseInt(raw);
        if (value < 0 || value > FULL_CHANCE) throw new IllegalArgumentException("Invalid basis points " + value);
        return value;
    }

    private static Chance parseChance(String raw) {
        final String[] parts = raw.split(":", -1);
        final int base = basisPoints(parts[0]);
        if (parts.length == 1) return new Chance(base, 0, 0, FULL_CHANCE);
        if (parts.length != 3 && parts.length != 4) {
            throw new IllegalArgumentException("chance must be base or base:aboveEnchant:perLevel[:maximum]");
        }
        final int maximum = parts.length == 4 ? basisPoints(parts[3]) : FULL_CHANCE;
        if (base > maximum) throw new IllegalArgumentException("chance base exceeds its maximum");
        return new Chance(base, Integer.parseInt(parts[1]), basisPoints(parts[2]), maximum);
    }

    private static Scale parseScale(String raw) {
        if (raw == null) return NO_SCALE;
        final String[] parts = raw.split(":", -1);
        if (parts.length != 2) throw new IllegalArgumentException("amount_scale must be aboveEnchant:basisPoints");
        return new Scale(Integer.parseInt(parts[0]), basisPoints(parts[1]));
    }

    private static List<AmountTier> parseAmounts(Kind kind, String raw, boolean maximumInclusive) {
        final boolean critical = kind == Kind.MELEE_CRITICAL
                || kind == Kind.RANGED_CRITICAL || kind == Kind.MAGIC_CRITICAL;
        if (critical) {
            if (raw != null || !maximumInclusive) throw new IllegalArgumentException("Critical trigger has no amount");
            return NO_AMOUNT;
        }
        if (raw == null) throw new IllegalArgumentException("Missing amounts");
        final boolean fixed = kind == Kind.DAMAGE_REDUCTION || kind == Kind.BONUS_PHYSICAL_DAMAGE;
        final var tiers = new ArrayList<AmountTier>();
        int previous = Integer.MIN_VALUE;
        for (String entry : raw.split(",", -1)) {
            final String[] parts = entry.split(":", -1);
            if (parts.length != 3) throw new IllegalArgumentException("amounts require fromEnchant:min:max tiers");
            final boolean first = tiers.isEmpty();
            if (first != parts[0].equals("*")) throw new IllegalArgumentException("First amount tier must start at *");
            final int from = first ? Integer.MIN_VALUE : Integer.parseInt(parts[0]);
            if (!first && from <= previous) throw new IllegalArgumentException("Amount tiers must be ascending");
            final int min = Integer.parseInt(parts[1]);
            final int max = Integer.parseInt(parts[2]);
            if (min <= 0 || max < min || max > 0xFFFF || (fixed && min != max)) {
                throw new IllegalArgumentException("Invalid effect amount " + entry);
            }
            tiers.add(new AmountTier(from, new AmountRange(min, max, maximumInclusive)));
            previous = from;
        }
        return List.copyOf(tiers);
    }
}
