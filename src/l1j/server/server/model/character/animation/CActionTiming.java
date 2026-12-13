package l1j.server.server.model.character.animation;

import l1j.server.server.model.item.CDefinitionScript;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;

import l1j.server.server.shared.frame.FrameElement;

/** Precomputed, unmodified SPR timing in milliseconds for one action. */
public final class CActionTiming {
    private static final CActionTiming[] DEFAULTS = defaultTimings();

    private final int actionId;
    private final double frameCount;
    private final double baseMillis;
    private final double[] levelMillis;

    private CActionTiming(int actionId, double frameCount, double baseMillis, double[] levelMillis) {
        this.actionId = actionId;
        this.frameCount = frameCount;
        this.baseMillis = baseMillis;
        this.levelMillis = levelMillis;
    }

    private static CActionTiming[] defaultTimings() {
        EActionCodes[] codes = EActionCodes.values();
        CActionTiming[] timings = new CActionTiming[codes.length];
        for (EActionCodes code : codes) {
            timings[code.ordinal()] = fromRate(code.toInt(), code.getAmount(), 24.0);
        }
        return timings;
    }

    static CActionTiming defaultFor(EActionCodes code) {
        return DEFAULTS[code.ordinal()];
    }

    public static CActionTiming read(ResultSet row) throws SQLException {
        return readDefinition(CDefinitionScript.Row.jdbc(row));
    }

    public static CActionTiming read(CDefinitionScript.Rows row) throws SQLException {
        return readDefinition(row);
    }

    private static CActionTiming readDefinition(CDefinitionScript.Row row) throws SQLException {
        return fromRate(row.getInt("act_id"), row.getDouble("framecount"), row.getDouble("framerate"));
    }

    static CActionTiming fromRate(int actionId, double frames, double fps) {
        return new CActionTiming(actionId, frames, frames * FrameElement.calcRps(fps), null);
    }

    CActionTiming withLevelRates(Double[] rates) {
        double[] times = new double[rates.length];
        for (int i = 0; i < rates.length; i++) {
            times[i] = rates[i] == null ? baseMillis : frameCount * rates[i];
        }
        return new CActionTiming(actionId, frameCount, baseMillis, times);
    }

    /**
     * A loader-local interner, discarded before the generation is published.
     * Action ID, raw frame count, base time and every level time must match.
     * No equality override or shared mutable state on the runtime timing object.
     */
    public static final class LoadInterner {
        private final HashMap<TimingKey, CActionTiming> timings = new HashMap<>();
        private final HashMap<LevelKey, double[]> levels = new HashMap<>();

        private final HashMap<List<CActionTiming>, CActionTiming[]> tables = new HashMap<>();

        CActionTiming[] shareTable(CActionTiming[] actions) {
            if (actions.length == 0) return actions;
            // Canonical entries use identity equality. The list view includes null slots and
            // their positions. Published tables are never edited, even on a later override.
            CActionTiming[] previous = tables.putIfAbsent(Arrays.asList(actions), actions);
            return previous == null ? actions : previous;
        }

        CActionTiming share(CActionTiming timing) {
            double[] sharedLevels = timing.levelMillis;
            if (sharedLevels != null) {
                double[] previous = levels.putIfAbsent(new LevelKey(sharedLevels), sharedLevels);
                if (previous != null) sharedLevels = previous;
            }
            // Array identity in the record key is sufficient after exact level interning.
            TimingKey key = new TimingKey(timing.actionId, Double.doubleToRawLongBits(timing.frameCount),
                    Double.doubleToRawLongBits(timing.baseMillis), sharedLevels);
            CActionTiming previous = timings.get(key);
            if (previous != null) return previous;
            CActionTiming shared = sharedLevels == timing.levelMillis ? timing
                    : new CActionTiming(timing.actionId, timing.frameCount, timing.baseMillis, sharedLevels);
            timings.put(key, shared);
            return shared;
        }

        private record TimingKey(int action, long frames, long millis, double[] levels) {}

        private static final class LevelKey {
            private final double[] values;
            private final int hash;

            LevelKey(double[] values) {
                this.values = values;
                int h = 1;
                for (double value : values) h = 31 * h + Long.hashCode(Double.doubleToRawLongBits(value));
                hash = h;
            }

            @Override public int hashCode() { return hash; }

            @Override public boolean equals(Object other) {
                if (this == other) return true;
                if (!(other instanceof LevelKey key) || hash != key.hash || values.length != key.values.length)
                    return false;
                for (int i = 0; i < values.length; i++) {
                    if (Double.doubleToRawLongBits(values[i]) != Double.doubleToRawLongBits(key.values[i]))
                        return false;
                }
                return true;
            }
        }
    }

    int actionId() {
        return actionId;
    }

    double baseMillis() {
        return baseMillis;
    }

    boolean usesLevelRates() {
        return levelMillis != null;
    }

    double baseMillis(int levelIndex) {
        return levelMillis == null || levelIndex < 0 || levelIndex >= levelMillis.length
                ? baseMillis : levelMillis[levelIndex];
    }
}
