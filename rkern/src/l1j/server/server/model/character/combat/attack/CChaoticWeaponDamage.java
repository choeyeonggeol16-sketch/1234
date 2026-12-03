package l1j.server.server.model.character.combat.attack;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.item.ItemScript;

/** Alignment-based physical damage from the equipped weapon definition. */
public final class CChaoticWeaponDamage {
    private static final String FILE_NAME = "chaotic-weapon-damage.txt";
    private static final String PATH_PROPERTY = "rkern.equipment.chaoticDamage";
    private static volatile TIntObjectHashMap<Profile> profiles = load();

    private record Profile(boolean playerOnly, int[] thresholds, int[] damage) {
        int bonus(int lawful, boolean playerTarget) {
            if (playerOnly && !playerTarget) return 0;
            for (int i = thresholds.length - 1; i >= 0; i--) {
                if (lawful <= thresholds[i]) return damage[i];
            }
            return 0;
        }
    }

    private CChaoticWeaponDamage() {}

    public static void initialize() {
        // Class initialization loads the script before combat.
    }

    public static void reload() {
        profiles = load();
    }

    public static int bonus(int weaponId, int lawful, boolean playerTarget) {
        if (lawful >= 0) return 0;
        final Profile profile = profiles.get(weaponId);
        return profile == null ? 0 : profile.bonus(lawful, playerTarget);
    }

    private static TIntObjectHashMap<Profile> load() {
        return ItemScript.load(FILE_NAME, PATH_PROPERTY, (source, reader) -> {
            final var definitions = new TIntObjectHashMap<Profile>();
            ItemScript.readRows(source, reader, row -> addProfile(definitions, row));
            return definitions;
        });
    }

    private static void addProfile(TIntObjectHashMap<Profile> definitions, String[] row) {
        ItemScript.requireFields(row, 4);
        if (!"weapon".equals(row[0])) throw new IllegalArgumentException("Expected weapon definition");
        final boolean playerOnly = switch (row[2]) {
            case "PLAYER" -> true;
            case "BOTH" -> false;
            default -> throw new IllegalArgumentException("Expected PLAYER or BOTH, got " + row[2]);
        };
        final String[] steps = row[3].split(",", -1);
        final int[] thresholds = new int[steps.length];
        final int[] damage = new int[steps.length];
        int previousThreshold = 0;
        int previousDamage = 0;
        for (int i = 0; i < steps.length; i++) {
            final String[] step = steps[i].split(":", -1);
            if (step.length != 2) throw new IllegalArgumentException("Expected lawful:damage, got " + steps[i]);
            final int threshold = Integer.parseInt(step[0]);
            final int value = Integer.parseInt(step[1]);
            if (threshold < Short.MIN_VALUE || threshold >= previousThreshold
                    || value <= previousDamage || value > Short.MAX_VALUE) {
                throw new IllegalArgumentException("Expected lower lawful and larger damage at " + steps[i]);
            }
            thresholds[i] = previousThreshold = threshold;
            damage[i] = previousDamage = value;
        }
        final Profile profile = new Profile(playerOnly, thresholds, damage);
        for (String itemId : row[1].split(",", -1)) {
            final int id = Integer.parseInt(itemId);
            if (id <= 0 || definitions.putIfAbsent(id, profile) != null)
                throw new IllegalArgumentException("Invalid or duplicate weapon ID " + itemId);
        }
    }
}
