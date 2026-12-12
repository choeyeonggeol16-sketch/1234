package l1j.server.server.model.monsterbook;

import java.sql.SQLException;

/** Cumulative kill thresholds for the three ordinary achievement levels in this pack. */
public record TrophyTable(int first, int second, int third) {
    static final int LEVEL_COUNT = 3;
    static final TrophyTable EMPTY = new TrophyTable(0, 0, 0);

    @FunctionalInterface
    interface Columns {
        int getInt(String column) throws SQLException;
    }

    static TrophyTable read(Columns row) throws SQLException {
        return new TrophyTable(row.getInt("book_step_first"), row.getInt("book_step_second"),
                row.getInt("book_step_third"));
    }

    static boolean hasLevel(int level) {
        return level >= 0 && level < LEVEL_COUNT;
    }

    /** Levels are zero-based. A completed card has no next threshold. */
    public int GetKillCount(int level) {
        return switch (level) {
            case 0 -> first;
            case 1 -> second;
            case 2 -> third;
            default -> -1;
        };
    }
}
