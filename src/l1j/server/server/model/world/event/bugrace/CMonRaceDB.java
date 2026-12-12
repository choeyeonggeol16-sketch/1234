package l1j.server.server.model.world.event.bugrace;

import java.util.Arrays;
import java.util.List;

import l1j.server.server.shared.PropertyReader;

/** Race definitions. Live runners, tickets and deadlines belong to CBugRace. */
final class CMonRaceDB {
    private CMonRaceDB() {}

    static final List<CMonRaceData> RUNNERS = List.of(
            new CMonRaceData(1, 3478, "배크두"),
            new CMonRaceData(2, 3479, "투투"),
            new CMonRaceData(3, 3480, "버기"),
            new CMonRaceData(4, 3481, "얼루"),
            new CMonRaceData(5, 3497, "제프리"),
            new CMonRaceData(6, 3498, "카이"),
            new CMonRaceData(7, 3499, "아돌프"),
            new CMonRaceData(8, 3500, "오버풋"),
            new CMonRaceData(9, 3501, "럼프스"),
            new CMonRaceData(10, 3502, "부카"),
            new CMonRaceData(11, 3503, "그룩"),
            new CMonRaceData(12, 3504, "쿤드라"),
            new CMonRaceData(13, 3505, "쿠마토"),
            new CMonRaceData(14, 3506, "두렉"),
            new CMonRaceData(15, 3507, "그로돈"),
            new CMonRaceData(16, 3508, "퀘니버"),
            new CMonRaceData(17, 3509, "플루토"),
            new CMonRaceData(18, 3510, "두리바"),
            new CMonRaceData(19, 3511, "버루얼"),
            new CMonRaceData(20, 3512, "일레자"));

    // Each lane turns after four measured sections, then runs east to the finish line.
    record Track(int startX, int startY, List<Integer> steps) {
        Track {
            steps = List.copyOf(steps);
        }
    }

    private static final List<Track> TRACKS = List.of(
            new Track(33522, 32861, List.of(45, 4, 5, 6)),
            new Track(33520, 32863, List.of(42, 6, 5, 7)),
            new Track(33518, 32865, List.of(39, 8, 5, 8)),
            new Track(33516, 32867, List.of(36, 10, 5, 9)),
            new Track(33514, 32869, List.of(33, 12, 5, 10)));
    static final int LANES = TRACKS.size();
    private static final int[] HEADINGS = {6, 7, 0, 1, 2};
    static final int FINAL_SECTION = HEADINGS.length - 1;
    static final int NO_TUMBLE_X = 33522;
    static final int FINISH_X = 33527;

    static Track track(int lane) { return TRACKS.get(lane); }
    static int heading(int section) { return HEADINGS[section]; }

    record Settings(int speed, double minRate, List<Double> maxRates,
            boolean autoTumble, int tumbleProbability) {
        Settings {
            maxRates = List.copyOf(maxRates);
            if (speed < 5 || !Double.isFinite(minRate) || minRate < 0 || minRate >= 10
                    || maxRates.size() != LANES || tumbleProbability < 1)
                throw new IllegalArgumentException("Invalid BugRace settings");
            for (double rate : maxRates) {
                if (!Double.isFinite(rate) || rate < 1 || rate > 10)
                    throw new IllegalArgumentException("Invalid BugRace maximum odds");
            }
        }
    }

    private static volatile Settings current =
            new Settings(250, 1.2, List.of(10d, 9d, 8d, 7d, 6d), true, 100);

    static Settings settings() { return current; }

    /** A failed read or validation leaves the previous settings in effect. */
    static void reload() {
        final var reader = new PropertyReader("./config/bug_race.properties");
        try {
            final int speed = reader.readInt("BugBasicSpeed", "250");
            final double minRate = reader.readDouble("BugMinRate", "1.2");
            final double[] maxRates = reader.readDoubleArray("BugMaxRates", "10,9,8,7,6", "\\,");
            final boolean autoTumble = reader.readBoolean("IsAutoTumble", "true");
            final int probability = reader.readInt("MaxTumbleProbability", "100");
            current = new Settings(speed, minRate, Arrays.stream(maxRates).boxed().toList(), autoTumble, probability);
        } finally {
            reader.dispose();
        }
    }
}
