package l1j.server.server.model.character.skill;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.item.ItemScript;

/** Script-owned raw numeric values also used by the surviving legacy formulas. */
public record MagicSkillNumbers(int damageValue, int damageDice, int damageDiceCount, int probabilityValue,
        int probabilityDice, int element) {

    static TIntObjectHashMap<MagicSkillNumbers> loadCatalog() {
        return ItemScript.load("magic-damage.txt", "rkern.skill.damage.path", (source, reader) -> {
            final var result = new TIntObjectHashMap<MagicSkillNumbers>(1024);
            ItemScript.readRows(source, reader, row -> {
                ItemScript.requireFields(row, 7);
                final int id = Integer.parseInt(row[0]);
                final int value = Integer.parseInt(row[1]);
                final int sides = Integer.parseInt(row[2]);
                final int count = Integer.parseInt(row[3]);
                final int probabilityValue = Integer.parseInt(row[4]);
                final int probabilityDice = Integer.parseInt(row[5]);
                final int element = Integer.parseInt(row[6]);
                if (id <= 0 || value < 0 || value > 1_000_000 || sides < 0 || sides > 10_000
                        || count < 0 || count > 1_000 || probabilityValue < 0 || probabilityValue > 10_000
                        || probabilityDice < 0 || probabilityDice > 10_000 || (element & ~31) != 0) {
                    throw new IllegalArgumentException("Invalid numeric values for skill " + id);
                }
                if (result.putIfAbsent(id, new MagicSkillNumbers(value, sides, count, probabilityValue,
                        probabilityDice, element)) != null) {
                    throw new IllegalArgumentException("Duplicate numeric definition for skill " + id);
                }
            });
            if (result.isEmpty()) throw new IllegalStateException(source + ": no numeric skill definitions");
            return result;
        });
    }
}
