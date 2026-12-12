package l1j.server.server.model.item.enchant;

import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

import gnu.trove.map.hash.TIntObjectHashMap;
import gnu.trove.map.hash.TLongIntHashMap;
import gnu.trove.map.hash.TLongObjectHashMap;
import gnu.trove.map.hash.TObjectIntHashMap;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.CItemConstInfo;

/** Validated, shared snapshot of the enhancement settings and outcomes. */
public final class CEnchantOptionDB {
    public enum Kind { WEAPON, ARMOR, ACCESSORY, ATTRIBUTE }

    public static final int SCALE = 1_000_000_000;
    public static final int UNDEFINED = Integer.MIN_VALUE;
    public static final int DESTROY = Integer.MIN_VALUE + 1;
    public static final int RESET = Integer.MIN_VALUE + 2;
    public static final int MISSING_LEVEL = Integer.MIN_VALUE + 3;
    public static final int KEEP = 0;
    private static final int ANY_SAFE = Integer.MIN_VALUE;
    private static volatile CEnchantOptionDB active;

    private static final String[] REQUIRED_SETTINGS = {
        "ENCHANT_CHANCE_ACCESSORY", "ENCHANT_CHANCE_ARMOR", "ENCHANT_CHANCE_WEAPON", "Hero_weapon",
        "Insignia_Level", "Master_Enchant", "RoomtisLevel", "SentenceLevel", "Should_Level", "SnapperLevel",
        "accessoryLevel", "accessorytest", "accessorytest1", "armorCurseFailure", "armorLevel",
        "artisanWeaponScrollLevel", "executionWeaponScrollChance", "executionWeaponScrollMinimumLevel",
        "heroWeaponScrollMaximumLevel", "qqq", "rareweaponLevel", "weaponCurseDestroyChance",
        "weaponCurseMinimumLevel", "weaponLevel", "랜덤부여주문서", "룸티스", "무기1", "무기2", "무기3", "무기4", "무기5", "무기6",
        "무기7", "무기8", "무기9", "무기고급인첸트", "무기인첸트", "문장류", "방어구1", "방어구2", "방어구3", "방어구4", "방어구5", "방어구6", "방어구7",
        "방어구8", "방어구9", "방어구고급인첸트", "방어구인첸트", "방어구축복1단", "방어구축복2단", "방어구축복3단", "방어구축복5단", "방어구축복6단", "스냅퍼", "악세사리",
        "악세사리1", "악세사리10", "악세사리11", "악세사리12", "악세사리13", "악세사리14", "악세사리15", "악세사리2", "악세사리3", "악세사리4", "악세사리5",
        "악세사리6", "악세사리7", "악세사리8", "악세사리9", "악세축복1단", "악세축복3단", "안전무기1", "안전무기10", "안전무기11", "안전무기12", "안전무기13",
        "안전무기14", "안전무기15", "안전무기2", "안전무기3", "안전무기4", "안전무기5", "안전무기6", "안전무기7", "안전무기8", "안전무기9", "안전방어구1",
        "안전방어구10", "안전방어구11", "안전방어구12", "안전방어구13", "안전방어구14", "안전방어구15", "안전방어구2", "안전방어구3", "안전방어구4", "안전방어구5",
        "안전방어구6", "안전방어구7", "안전방어구8", "안전방어구9", "축복1단", "축복2단", "축복3단", "축복4단", "축복5단", "할파스갑옷", "휘장류",
    };

    private static final String[] REQUIRED_RATES = {
        "Insignia", "Roomtis", "Sanpper", "Sentence", "Should", "accessory", "ancient", "ancient1", "ancient2",
        "armor", "armor1", "itemQualityBonuses", "itemQualityRollCutoffs",
        "legacyBlessedAccessoryLevelGain", "legacyBlessedLevelGain", "rareweapon", "weapon", "할파스갑옷인챈",
    };

    private final TObjectIntHashMap<String> settings;
    private final Map<String, int[]> rates;
    private final EnumMap<Kind, TLongIntHashMap> bonuses;
    private final EnumMap<Kind, TIntObjectHashMap<TLongObjectHashMap<Profile>>> bindings;
    private final TIntObjectHashMap<ItemEnchanter> enchanters;
    private final TLongObjectHashMap<ItemEnchantee> enchantees;

    private CEnchantOptionDB(Loader loader) {
        settings = loader.settings;
        rates = loader.rates;
        bonuses = loader.bonuses;
        bindings = loader.bindings;
        enchanters = loader.enchanters;
        enchantees = loader.enchantees;
    }

    public static CEnchantOptionDB current() {
        final CEnchantOptionDB snapshot = active;
        if (snapshot == null) throw new IllegalStateException("Enchant options have not been loaded");
        return snapshot;
    }

    /** Publish only after the full file and all template references have been validated. */
    public static synchronized void reload() {
        final CEnchantOptionDB candidate = ItemScript.load("enchantOption.txt", "rkern.enchant.options", CEnchantOptionDB::parse);
        active = candidate;
    }

    public int setting(String name) {
        if (!settings.containsKey(name)) throw new IllegalArgumentException("Unknown enchant setting: " + name);
        return settings.get(name);
    }

    /** Existing rates that repeat their final row for higher levels. */
    public int legacyRate(String name, int level) {
        final int[] values = rates.get(name);
        if (values == null) throw new IllegalArgumentException("Unknown enchant rates: " + name);
        return values[Math.clamp(level, 0, values.length - 1)];
    }

    public int legacyRateIndex(String name, int level) {
        final int[] values = rates.get(name);
        if (values == null) throw new IllegalArgumentException("Unknown enchant rates: " + name);
        return Math.clamp(level, 0, values.length - 1);
    }

    public boolean hasBonus(Kind kind, int itemId, int level) {
        final TLongIntHashMap rules = bonuses.get(kind);
        return rules != null && rules.containsKey(pair(itemId, level));
    }

    /** The old item-and-level modifier or the legacy default when no modifier is defined. */
    public int bonus(Kind kind, int itemId, int level, int fallback) {
        final TLongIntHashMap rules = bonuses.get(kind);
        if (rules == null) return fallback;
        final long key = pair(itemId, level);
        return rules.containsKey(key) ? rules.get(key) : fallback;
    }

    public int roll(Kind kind, int scrollId, int itemId, int safe, int level) {
        final Profile policy = profile(kind, scrollId, itemId, safe);
        if (policy == null) return UNDEFINED;
        final Outcome row = policy.rows.get(level);
        return row == null ? MISSING_LEVEL : row.at(GameRandom.nextInt(SCALE));
    }

    public int outcome(Kind kind, int scrollId, int itemId, int safe, int level, int ticket) {
        if (ticket < 0 || ticket >= SCALE) throw new IllegalArgumentException("Enchant ticket out of range");
        final Profile policy = profile(kind, scrollId, itemId, safe);
        if (policy == null) return UNDEFINED;
        final Outcome row = policy.rows.get(level);
        return row == null ? MISSING_LEVEL : row.at(ticket);
    }

    public ItemEnchanter enchanter(int scrollId) { return enchanters.get(scrollId); }

    public ItemEnchantee enchantee(int enchanterId, int itemId) {
        return enchantees.get(pair(enchanterId, itemId));
    }

    private Profile profile(Kind kind, int scrollId, int itemId, int safe) {
        final var scrolls = bindings.get(kind);
        if (scrolls == null) return null;
        final var policies = scrolls.get(scrollId);
        if (policies == null) return null;
        Profile policy = policies.get(pair(itemId, safe));
        if (policy == null) policy = policies.get(pair(itemId, ANY_SAFE));
        if (policy == null) policy = policies.get(pair(0, safe));
        if (policy == null) policy = policies.get(pair(0, ANY_SAFE));
        return policy;
    }

    private static long pair(int upper, int lower) {
        return (long) upper << 32 | (lower & 0xffff_ffffL);
    }

    private static CEnchantOptionDB parse(String source, BufferedReader reader) throws IOException {
        final Loader loader = new Loader();
        ItemScript.readRows(source, reader, loader::read);
        loader.validate();
        return new CEnchantOptionDB(loader);
    }

    private record Profile(TIntObjectHashMap<Outcome> rows) {
        Profile() { this(new TIntObjectHashMap<>()); }
    }

    private record Coverage(int first, int last) {}

    private record Outcome(int[] ends, int[] results) {
        int at(int ticket) {
            for (int index = 0; index < ends.length; index++) {
                if (ticket < ends[index]) return results[index];
            }
            throw new IllegalStateException("Enchant outcome distribution is incomplete");
        }
    }

    private static final class Loader {
        private final TObjectIntHashMap<String> settings = new TObjectIntHashMap<>();
        private final Map<String, int[]> rates = new HashMap<>();
        private final EnumMap<Kind, TLongIntHashMap> bonuses = new EnumMap<>(Kind.class);
        private final EnumMap<Kind, TIntObjectHashMap<TLongObjectHashMap<Profile>>> bindings = new EnumMap<>(Kind.class);
        private final TIntObjectHashMap<ItemEnchanter> enchanters = new TIntObjectHashMap<>();
        private final TIntObjectHashMap<ItemEnchanter> enchanterIds = new TIntObjectHashMap<>();
        private final TLongObjectHashMap<ItemEnchantee> enchantees = new TLongObjectHashMap<>();
        private final Map<String, Profile> profiles = new HashMap<>();
        private final Map<String, Coverage> coverage = new HashMap<>();
        private final Set<String> mapped = new HashSet<>();
        private final Set<String> parameterNames = new HashSet<>();

        void read(String[] fields) {
            switch (fields[0]) {
                case "setting" -> {
                    ItemScript.requireFields(fields, 3);
                    addParameter(fields[1]);
                    settings.put(fields[1], Integer.parseInt(fields[2]));
                }
                case "rates" -> {
                    ItemScript.requireFields(fields, 3);
                    addParameter(fields[1]);
                    final String[] columns = fields[2].split(",", -1);
                    final int[] values = new int[columns.length];
                    for (int i = 0; i < columns.length; i++) values[i] = Integer.parseInt(columns[i]);
                    rates.put(fields[1], values);
                }
                case "bonus" -> readBonus(fields);
                case "profile" -> readProfile(fields);
                case "coverage" -> readCoverage(fields);
                case "bind" -> readBinding(fields);
                case "enchanter" -> readEnchanter(fields);
                case "enchantee" -> readEnchantee(fields, true);
                case "enchantee_unavailable" -> readEnchantee(fields, false);
                default -> throw new IllegalArgumentException("Unknown enchant row " + fields[0]);
            }
        }

        private void addParameter(String name) {
            if (name.isBlank() || !parameterNames.add(name)) {
                throw new IllegalArgumentException("Duplicate or empty enchant setting " + name);
            }
        }

        private void readBonus(String[] fields) {
            ItemScript.requireFields(fields, 5);
            final Kind kind = Kind.valueOf(fields[1]);
            final int item = positive(fields[2]);
            requireEquipment(item, kind);
            final var rules = bonuses.computeIfAbsent(kind, ignored -> new TLongIntHashMap());
            final long key = pair(item, Integer.parseInt(fields[3]));
            if (rules.containsKey(key)) throw new IllegalArgumentException("Duplicate item enchant bonus " + item);
            rules.put(key, Integer.parseInt(fields[4]));
        }

        private void readProfile(String[] fields) {
            ItemScript.requireFields(fields, 4);
            if (fields[1].isBlank()) throw new IllegalArgumentException("Missing profile name");
            final Profile profile = profiles.computeIfAbsent(fields[1], ignored -> new Profile());
            final int level = Integer.parseInt(fields[2]);
            if (profile.rows.putIfAbsent(level, distribution(fields[3])) != null) {
                throw new IllegalArgumentException("Duplicate level " + level + " of " + fields[1]);
            }
        }

        private void readBinding(String[] fields) {
            ItemScript.requireFields(fields, 6);
            final Kind kind = Kind.valueOf(fields[1]);
            final int scroll = positive(fields[2]);
            if (requireItem(scroll).getType2() != 0) throw new IllegalArgumentException("Not an enchant scroll: " + scroll);
            final int target = Integer.parseInt(fields[3]);
            if (target != 0) requireEquipment(target, kind);
            final int safe = "*".equals(fields[4]) ? ANY_SAFE : Integer.parseInt(fields[4]);
            final Profile profile = profiles.get(fields[5]);
            if (profile == null) throw new IllegalArgumentException("Unknown enchant profile " + fields[5]);
            final var scrolls = bindings.computeIfAbsent(kind, ignored -> new TIntObjectHashMap<>());
            var rules = scrolls.get(scroll);
            if (rules == null) {
                rules = new TLongObjectHashMap<>();
                scrolls.put(scroll, rules);
            }
            if (rules.putIfAbsent(pair(target, safe), profile) != null) {
                throw new IllegalArgumentException("Duplicate enchant binding for scroll " + scroll + ", item " + target);
            }
            mapped.add(fields[5]);
        }

        private void readCoverage(String[] fields) {
            ItemScript.requireFields(fields, 4);
            final int first = Integer.parseInt(fields[2]);
            final int last = Integer.parseInt(fields[3]);
            if (first > last || coverage.putIfAbsent(fields[1], new Coverage(first, last)) != null) {
                throw new IllegalArgumentException("Invalid profile coverage " + fields[1]);
            }
        }

        private void readEnchanter(String[] fields) {
            ItemScript.requireFields(fields, 7);
            final ItemEnchanter recipe = new ItemEnchanter(positive(fields[1]), positive(fields[2]),
                    positive(fields[3]), nonnegative(fields[4]), decode(fields[5]), decode(fields[6]));
            requireItem(recipe.itemId());
            if (enchanters.putIfAbsent(recipe.itemId(), recipe) != null
                    || enchanterIds.putIfAbsent(recipe.enchanterId(), recipe) != null) {
                throw new IllegalArgumentException("Duplicate conversion source " + recipe.enchanterId());
            }
        }

        private void readEnchantee(String[] fields, boolean available) {
            ItemScript.requireFields(fields, 10);
            final ItemEnchantee recipe = new ItemEnchantee(positive(fields[1]), positive(fields[2]),
                    positive(fields[3]), positive(fields[4]), positive(fields[5]),
                    Integer.parseInt(fields[6]), Integer.parseInt(fields[7]), millions(fields[8]),
                    switch (fields[9]) {
                        case "true", "1" -> true;
                        case "false", "0" -> false;
                        default -> throw new IllegalArgumentException("Invalid conversion broadcast " + fields[9]);
                    });
            if (!enchanterIds.containsKey(recipe.enchanterId())) {
                throw new IllegalArgumentException("Unknown conversion source " + recipe.enchanterId());
            }
            requireItem(recipe.itemId());
            if (available) requireItem(recipe.rewardItemId());
            if (enchantees.putIfAbsent(pair(recipe.enchanterId(), recipe.itemId()), recipe) != null) {
                throw new IllegalArgumentException("Duplicate conversion target " + recipe.itemId());
            }
        }

        private void requireRateLength(String name, int expected) {
            if (rates.get(name).length != expected) throw new IllegalArgumentException("Invalid rates length for " + name);
        }

        void validate() {
            for (String name : REQUIRED_SETTINGS) {
                if (!settings.containsKey(name)) throw new IllegalArgumentException("Missing enchant setting " + name);
            }
            for (String name : REQUIRED_RATES) {
                if (!rates.containsKey(name)) throw new IllegalArgumentException("Missing enchant rates " + name);
            }
            requireRateLength("legacyBlessedLevelGain", 3);
            requireRateLength("legacyBlessedAccessoryLevelGain", 4);
            requireRateLength("itemQualityRollCutoffs", 4);
            requireRateLength("itemQualityBonuses", 4);
            if (settings.isEmpty() || profiles.isEmpty() || enchantees.isEmpty()) {
                throw new IllegalArgumentException("Incomplete enchant options");
            }
            if (!mapped.equals(profiles.keySet())) throw new IllegalArgumentException("Enchant profile without a binding");
            if (!coverage.keySet().equals(profiles.keySet())) throw new IllegalArgumentException("Missing enchant profile coverage");
            for (var entry : coverage.entrySet()) {
                final Coverage span = entry.getValue();
                final var rows = profiles.get(entry.getKey()).rows;
                if (rows.size() != 1L + span.last - span.first
                        || !rows.forEachKey(level -> level >= span.first && level <= span.last)) {
                    throw new IllegalArgumentException("Missing or invalid level in profile " + entry.getKey());
                }
            }
        }
    }

    private static Outcome distribution(String text) {
        final String[] tokens = text.split(",", -1);
        final int[] ends = new int[tokens.length];
        final int[] results = new int[tokens.length];
        final Set<Integer> seen = new HashSet<>();
        int total = 0;
        for (int i = 0; i < tokens.length; i++) {
            final String[] token = tokens[i].split("=", -1);
            if (token.length != 2) throw new IllegalArgumentException("Invalid enchant outcome " + tokens[i]);
            final int result = switch (token[0]) {
                case "keep" -> KEEP;
                case "destroy" -> DESTROY;
                case "reset" -> RESET;
                default -> {
                    final int delta = Integer.parseInt(token[0]);
                    if (delta == 0 || delta < -1 || delta > 3) throw new IllegalArgumentException("Invalid enchant delta " + delta);
                    yield delta;
                }
            };
            if (!seen.add(result)) throw new IllegalArgumentException("Duplicate enchant outcome " + token[0]);
            final int weight;
            if ("rest".equals(token[1])) {
                if (i != tokens.length - 1) throw new IllegalArgumentException("Residual outcome must be last");
                weight = SCALE - total;
            } else {
                try {
                    weight = new BigDecimal(token[1]).movePointRight(7).intValueExact();
                } catch (ArithmeticException failure) {
                    throw new IllegalArgumentException("Invalid enchant probability " + token[1], failure);
                }
            }
            if (weight < 0 || weight > SCALE - total) throw new IllegalArgumentException("Invalid enchant probability total");
            total += weight;
            results[i] = result;
            ends[i] = total;
        }
        if (total != SCALE) throw new IllegalArgumentException("Enchant outcomes must sum to 100%");
        return new Outcome(ends, results);
    }

    private static int positive(String value) {
        final int number = Integer.parseInt(value);
        if (number <= 0) throw new IllegalArgumentException("Expected positive enchant ID or count: " + value);
        return number;
    }

    private static int millions(String value) {
        final int chance = Integer.parseInt(value);
        if (chance < 0 || chance > 1_000_000) throw new IllegalArgumentException("Invalid conversion probability " + chance);
        return chance;
    }

    private static int nonnegative(String value) {
        final int number = Integer.parseInt(value);
        if (number < 0) throw new IllegalArgumentException("Expected nonnegative enchant value: " + value);
        return number;
    }

    private static String decode(String encoded) {
        if ("-".equals(encoded)) return null;
        return new String(Base64.getDecoder().decode(encoded), StandardCharsets.UTF_8);
    }

    private static CItemConstInfo requireItem(int id) {
        final CItemConstInfo item = CObjectDB.GetItem(id);
        if (item == null) throw new IllegalArgumentException("Unknown enchant item " + id);
        return item;
    }

    private static void requireEquipment(int id, Kind kind) {
        final int expected = kind == Kind.WEAPON || kind == Kind.ATTRIBUTE ? 1 : 2;
        if (requireItem(id).getType2() != expected) throw new IllegalArgumentException("Invalid " + kind + " item " + id);
    }
}
