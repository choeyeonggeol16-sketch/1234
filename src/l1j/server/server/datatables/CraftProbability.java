package l1j.server.server.datatables;

import java.util.HashMap;
import java.util.Map;

import l1j.server.server.model.item.CDefinitionScript;

/** A lookup already in progress can finish on the table it acquired. */
public class CraftProbability {
    private static volatile CraftProbability instance;
    private final Map<Integer, Integer> probabilities;

    public static CraftProbability getInstance() {
        final CraftProbability snapshot = instance;
        if (snapshot != null) return snapshot;
        synchronized (CraftProbability.class) {
            if (instance == null) instance = new CraftProbability();
            return instance;
        }
    }

    public static synchronized void reload() {
        instance = new CraftProbability();
    }

    public static synchronized void release() {
        instance = null;
    }

    private CraftProbability() {
        final var loaded = new HashMap<Integer, Integer>(256);
        try (var rs = CDefinitionScript.open("craft_probability")) {
            while (rs.next()) loaded.put(rs.getInt("craft_id"), rs.getInt("prob_by_million"));
        } catch (Exception failure) {
            throw new IllegalStateException("Cannot load CraftProbability definition", failure);
        }
        probabilities = loaded;
    }

    public Integer get(Integer craftId) {
        return probabilities.get(craftId);
    }

    public void dispose() {
        synchronized (CraftProbability.class) {
            if (instance == this) instance = null;
        }
    }
}
