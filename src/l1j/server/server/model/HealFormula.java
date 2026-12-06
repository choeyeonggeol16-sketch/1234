package l1j.server.server.model;

import java.io.BufferedReader;
import java.io.IOException;

import gnu.trove.map.hash.TIntObjectHashMap;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.ItemScript;
import l1j.server.server.shared.GameRandom;

/** Heals based on the caster's level, magic bonus, and alignment. */
public final class HealFormula {
    /** The existing Water Life and Death Heal modifiers can each double the result. */
    public static final int MAX_HEAL = Integer.MAX_VALUE / 4;
    private static final int MOB_EXTRA_HEAL = 20032;
    private static final int ALIGNMENT_DENOMINATOR = 65_536;
    private static final int[] REQUIRED_SKILLS = {
        L1SkillId.HEAL, L1SkillId.EXTRA_HEAL, L1SkillId.GREATER_HEAL, L1SkillId.HEAL_ALL,
        L1SkillId.FULL_HEAL, L1SkillId.NATURES_BLESSING, MOB_EXTRA_HEAL
    };

    private HealFormula() {}

    public static int calculate(L1Character caster, int skillId) {
        final CSkillDB definitions = CSkillDB.getInstance();
        return definitions.healing().calculate(caster, skillId, definitions.magicBalance().healingMultiplier());
    }

    public static Catalog loadCatalog() {
        return ItemScript.load("magic-healing.txt", "rkern.magic.healing", HealFormula::readCatalog);
    }

    public static final class Catalog {
        private final TIntObjectHashMap<Parameters> skills;

        private Catalog(TIntObjectHashMap<Parameters> skills) {
            this.skills = skills;
        }

        public boolean supports(int skillId) {
            return skills.containsKey(skillId);
        }

        public int calculate(L1Character caster, int skillId, double healingMultiplier) {
            final Parameters definition = skills.get(skillId);
            if (definition == null)
                throw new IllegalArgumentException("No spell healing definition for skill " + skillId);

            final int lawful = caster.getLawful();
            final int magicBonus = Math.max(0, caster.GetStatMagicBonus());
            final int magicLevel = Math.max(0, caster.GetStatMagicLevel());
            final int count = definition.diceCount + magicBonus;
            final int sides = definition.diceSides;
            long diceSum = 0;
            for (int i = 0; i < count; i++) diceSum += 1 + GameRandom.nextInt(sides);

            return calculateAmount(definition, lawful, magicLevel, diceSum, healingMultiplier);
        }
    }

    private record Parameters(int diceCount, int diceSides, int fixedBase, int magicLevelCap) {}

    private static int calculateAmount(Parameters parameters, int lawful, int magicLevel,
            long diceSum, double healingMultiplier) {
        final int alignment = Math.clamp(lawful, Short.MIN_VALUE, Short.MAX_VALUE);
        final long alignmentNumerator = 98_304L + alignment + 1L;
        final long levelFactor = Math.min(2L * magicLevel, parameters.magicLevelCap);
        final long base = parameters.fixedBase + diceSum * levelFactor / 12L;
        final long unscaled = alignmentNumerator * base / ALIGNMENT_DENOMINATOR;
        return (int) Math.min(MAX_HEAL, unscaled * healingMultiplier);
    }

    private static Catalog readCatalog(String source, BufferedReader reader) throws IOException {
        final var definitions = new TIntObjectHashMap<Parameters>();
        ItemScript.readRows(source, reader, fields -> {
            // Rows are skill ID = X,Y,Z,magic level cap, with an optional trailing comment.
            final String raw = String.join(" ", fields);
            final int comment = raw.indexOf('#');
            final String row = comment < 0 ? raw : raw.substring(0, comment);
            final String[] parts = row.split("=", -1);
            if (parts.length != 2) throw new IllegalArgumentException("Expected skill ID = X,Y,Z,capMax");
            final int skillId = Integer.parseInt(parts[0].strip());
            if (skillId <= 0) throw new IllegalArgumentException("Invalid healing skill ID " + skillId);

            final String[] values = parts[1].split(",", -1);
            if (values.length != 4) throw new IllegalArgumentException("Healing skill requires X,Y,Z,capMax");
            final var definition = new Parameters(
                    readBounded(values[0], "X", 0, 256),
                    readBounded(values[1], "Y", 1, 1_024),
                    readBounded(values[2], "Z", 0, 1_000_000),
                    readBounded(values[3], "capMax", 0, 512));
            if (definitions.putIfAbsent(skillId, definition) != null)
                throw new IllegalArgumentException("Duplicate healing skill ID " + skillId);
        });
        for (int skillId : REQUIRED_SKILLS) {
            if (!definitions.containsKey(skillId))
                throw new IllegalStateException(source + " missing required healing skill ID " + skillId);
        }
        return new Catalog(definitions);
    }

    private static int readBounded(String text, String field, int minimum, int maximum) {
        final int value = Integer.parseInt(text.strip());
        if (value < minimum || value > maximum)
            throw new IllegalArgumentException(field + " must be in [" + minimum + ", " + maximum + "]");
        return value;
    }
}
