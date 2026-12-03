package l1j.server.server.model.character.skill;

import java.io.BufferedReader;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.util.Arrays;

import l1j.server.server.model.item.ItemScript;

/** General attack magic and healing settings loaded with the skill definitions. */
public final class MagicBalance {
    private static final String FILENAME = "MagicBalance.properties";
    private static final String PATH_PROPERTY = "rkern.magic.balance";
    private static final String[] DEFENDERS = {
        "Prince", "Knight", "Elf", "Wizard", "DarkElf", "DragonKnight", "Illusionist", "Warrior", "Npc"
    };
    private static final int NPC = DEFENDERS.length - 1;

    private final int[] defenderCoefficients;
    private final double healingMultiplier;
    private final int npcElementResistance;

    private MagicBalance(int[] defenderCoefficients, double healingMultiplier, int npcElementResistance) {
        this.defenderCoefficients = defenderCoefficients;
        this.healingMultiplier = healingMultiplier;
        this.npcElementResistance = npcElementResistance;
    }

    static MagicBalance load() {
        final Path path = Path.of("config", FILENAME);
        if (System.getProperty(PATH_PROPERTY) == null) {
            try (BufferedReader reader = Files.newBufferedReader(path, StandardCharsets.UTF_8)) {
                return read(path.toString(), reader);
            } catch (NoSuchFileException missing) {
                // The SRC distribution also includes a default script resource.
            } catch (IOException failure) {
                throw new IllegalStateException("Cannot read " + path, failure);
            }
        }
        return ItemScript.load(FILENAME, PATH_PROPERTY, MagicBalance::read);
    }

    private static MagicBalance read(String source, BufferedReader reader) throws IOException {
        final int[] coefficients = new int[DEFENDERS.length];
        double healing = Double.NaN;
        int resistance = Integer.MIN_VALUE;
        String line;
        int lineNumber = 0;
        while ((line = reader.readLine()) != null) {
            ++lineNumber;
            if (lineNumber == 1 && line.startsWith("\uFEFF")) line = line.substring(1);
            line = line.strip();
            if (line.isEmpty() || line.startsWith("#") || line.startsWith("!")) continue;

            try {
                int split = line.indexOf('=');
                if (split < 1) throw new IllegalArgumentException("Expected Key=Value");
                final String key = line.substring(0, split).strip();
                final String value = line.substring(split + 1).strip();
                switch (key) {
                    case "HealingMultiplier" -> {
                        if (!Double.isNaN(healing)) throw new IllegalArgumentException("Duplicate " + key);
                        healing = Double.parseDouble(value);
                        if (!Double.isFinite(healing) || healing <= 0 || healing > 10)
                            throw new IllegalArgumentException(key + " must be greater than 0 and at most 10");
                    }
                    case "NPCElementResistance" -> {
                        if (resistance != Integer.MIN_VALUE) throw new IllegalArgumentException("Duplicate " + key);
                        resistance = Integer.parseInt(value);
                        if (resistance < -100 || resistance > 100)
                            throw new IllegalArgumentException(key + " must be between -100 and 100");
                    }
                    default -> {
                        int type = Arrays.asList(DEFENDERS).indexOf(key);
                        if (type < 0) throw new IllegalArgumentException("Unknown key " + key);
                        if (coefficients[type] != 0) throw new IllegalArgumentException("Duplicate " + key);
                        final int hundredths = new BigDecimal(value).movePointRight(2).intValueExact();
                        if (hundredths <= 0 || hundredths > 1000)
                            throw new IllegalArgumentException(key + " must be between 0.01 and 10.00");
                        coefficients[type] = hundredths;
                    }
                }
            } catch (IllegalArgumentException | ArithmeticException invalid) {
                throw new IllegalStateException(source + ":" + lineNumber + " " + invalid.getMessage(), invalid);
            }
        }
        for (int type = 0; type < coefficients.length; ++type) {
            if (coefficients[type] == 0) throw new IllegalStateException(source + " missing " + DEFENDERS[type]);
        }
        if (Double.isNaN(healing)) throw new IllegalStateException(source + " missing HealingMultiplier");
        if (resistance == Integer.MIN_VALUE) throw new IllegalStateException(source + " missing NPCElementResistance");
        return new MagicBalance(coefficients, healing, resistance);
    }

    public double healingMultiplier() {
        return healingMultiplier;
    }

    public int defenderCoefficient100(int type) {
        return defenderCoefficients[type >= 0 && type < NPC ? type : NPC];
    }

    public int npcElementResistance() {
        return npcElementResistance;
    }
}
