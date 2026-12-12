package l1j.server.server.model.character.combat.attack;

import java.io.IOException;
import java.nio.file.Path;
import java.util.logging.Level;
import java.util.logging.Logger;
import l1j.server.server.model.item.ItemScript;

public final class KeylinkBalanceConfig {
    private static final Logger LOG = Logger.getLogger(KeylinkBalanceConfig.class.getName());

    // Defender factors: PC class type (0..7), NPC (8).
    // Reload publishes all nine primitive values together; combat only reads
    // this volatile reference, with no file IO or allocations per attack.
    public static final int NPC_TYPE = 8;
    private static volatile double[] keylinkClassFactors = {
            2.30, 2.40, 2.20, 2.00, 2.20, 2.40, 2.20, 2.40, 2.05
    };
    private static final String KEYLINK_BALANCE_FILE = "KeylinkBalance.properties";

    static {
        try {
            reload();
        } catch (IOException | IllegalArgumentException ex) {
            LOG.log(Level.WARNING, "script/KeylinkBalance.properties not loaded; using previous/default class factors", ex);
        }
    }

    /** Reload only defender class factors, retaining the last valid snapshot on failure. */
    public static synchronized void reload() throws IOException {
        final double[] next = new double[NPC_TYPE + 1];
        final boolean[] seen = new boolean[NPC_TYPE + 1];
        try {
            ItemScript.load(KEYLINK_BALANCE_FILE, "rkern.keylink.balance.path", (source, reader) -> {
                String line;
                int lineNumber = 0;
                while ((line = reader.readLine()) != null) {
                    ++lineNumber;
                    final String entry = (lineNumber == 1 && line.startsWith("\uFEFF") ? line.substring(1) : line).trim();
                    if (entry.isEmpty() || entry.charAt(0) == '#' || entry.charAt(0) == '!') continue;
                    final int separator = entry.indexOf('=');
                    if (separator <= 0) {
                        throw new IllegalArgumentException("KeylinkBalance line " + lineNumber + " must be Key=Value");
                    }
                    final String key = entry.substring(0, separator).trim();
                    final int type = switch (key) {
                        case "Prince" -> 0;
                        case "Knight" -> 1;
                        case "Elf" -> 2;
                        case "Wizard" -> 3;
                        case "DarkElf" -> 4;
                        case "DragonKnight" -> 5;
                        case "Illusionist" -> 6;
                        case "Warrior" -> 7;
                        case "Npc" -> NPC_TYPE;
                        default -> throw new IllegalArgumentException(
                                "Unknown KeylinkBalance key on line " + lineNumber + ": " + key);
                    };
                    if (seen[type]) {
                        throw new IllegalArgumentException("Duplicate KeylinkBalance key: " + key);
                    }
                    final String raw = entry.substring(separator + 1).trim();
                    final double value;
                    try {
                        value = Double.parseDouble(raw);
                    } catch (NumberFormatException ex) {
                        throw new IllegalArgumentException("Invalid KeylinkBalance " + key + ": " + raw, ex);
                    }
                    if (!Double.isFinite(value) || value < 0.0 || value > 10.0) {
                        throw new IllegalArgumentException(key + " must be between 0.0 and 10.0: " + raw);
                    }
                    next[type] = value;
                    seen[type] = true;
                }
                return Boolean.TRUE;
            });
        } catch (IllegalStateException ex) {
            throw new IOException("Cannot load " + Path.of("script", KEYLINK_BALANCE_FILE).toAbsolutePath().normalize()
                    + ": " + ex.getMessage(), ex);
        }
        for (int i = 0; i < seen.length; ++i) {
            if (!seen[i]) throw new IllegalArgumentException(i == NPC_TYPE
                    ? "KeylinkBalance missing Npc" : "KeylinkBalance missing class type " + i);
        }
        keylinkClassFactors = next;
    }

    private KeylinkBalanceConfig() {}

    public static double classFactor(int type) {
        return keylinkClassFactors[type];
    }
}
