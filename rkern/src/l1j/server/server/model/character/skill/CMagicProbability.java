package l1j.server.server.model.character.skill;

import gnu.trove.map.hash.TIntObjectHashMap;
import java.io.BufferedReader;
import java.io.IOException;
import l1j.server.server.model.item.ItemScript;

/** Operator coefficients for ordinary MR-based probability spells. */
public final class CMagicProbability {
    private static final String FILE = "magic-probability.txt";
    private static final int[] REQUIRED_SKILLS = {
        44, 67, 29, 33, 71, 64, 66, 40, 20, 47, 39, 73, 707073, 27, 11, 18, 70704, 70705
    };

    private CMagicProbability() {}

    public record Definition(int coefficientA, int constantB, int maximum, int minimum, boolean enabled) {
        public Definition {
            if (coefficientA < 0) throw new IllegalArgumentException("Coefficient a must be nonnegative");
            if (minimum < 0 || maximum > 100 || minimum > maximum) {
                throw new IllegalArgumentException("Expected 0 <= minimum <= maximum <= 100");
            }
        }

        /** The spell's own adjustment is applied inside the configured final chance bounds. */
        public int basisPoints(int spellPower, int magicHit, int casterLevel, int targetLevel, int mr, int ruleBonus) {
            final long chance = (long) coefficientA * spellPower + constantB + magicHit
                    + (long) casterLevel - targetLevel - mr + ruleBonus;
            return Math.clamp(chance, minimum, maximum) * 100;
        }
    }

    public static final class Catalog {
        private final TIntObjectHashMap<Definition> rows;

        private Catalog(TIntObjectHashMap<Definition> rows) { this.rows = rows; }

        public Definition forSkill(int id) { return rows.get(id); }
    }

    /** Build an unshared catalog. CSkillDB publishes it with the other numeric scripts. */
    public static Catalog loadCatalog() {
        return ItemScript.load(FILE, "rkern.magic.probability", CMagicProbability::parse);
    }

    private static Catalog parse(String source, BufferedReader reader) throws IOException {
        final var rows = new TIntObjectHashMap<Definition>(32);
        int line = 0;
        String raw;
        while ((raw = reader.readLine()) != null) {
            ++line;
            if (line == 1 && raw.startsWith("\uFEFF")) raw = raw.substring(1);
            final int comment = raw.indexOf('#');
            final String row = (comment < 0 ? raw : raw.substring(0, comment)).strip();
            if (row.isEmpty()) continue;
            try {
                final int separator = row.indexOf('=');
                if (separator <= 0) throw new IllegalArgumentException("Expected skill ID = a,b,max,min,enabled");
                final int id = Integer.parseInt(row.substring(0, separator).strip());
                if (id <= 0) throw new IllegalArgumentException("Skill ID must be positive");
                final String[] fields = row.substring(separator + 1).split(",", -1);
                if (fields.length != 5) throw new IllegalArgumentException("Expected five probability fields");
                final int enabled = number(fields[4]);
                if (enabled != 0 && enabled != 1) throw new IllegalArgumentException("Enabled must be 0 or 1");
                final var definition = new Definition(number(fields[0]), number(fields[1]), number(fields[2]),
                        number(fields[3]), enabled == 1);
                if (rows.putIfAbsent(id, definition) != null) {
                    throw new IllegalArgumentException("Duplicate probability skill " + id);
                }
            } catch (IllegalArgumentException invalid) {
                throw new IllegalStateException(source + ":" + line + " " + invalid.getMessage(), invalid);
            }
        }
        for (int id : REQUIRED_SKILLS) {
            if (!rows.containsKey(id)) throw new IllegalStateException(source + ": missing probability skill " + id);
        }
        return new Catalog(rows);
    }

    private static int number(String field) { return Integer.parseInt(field.strip()); }
}
