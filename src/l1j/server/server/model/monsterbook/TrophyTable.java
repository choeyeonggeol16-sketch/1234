// 도감의 단계별 달성에 필요한 몬스터 처치 수를 조회한다.
package l1j.server.server.model.monsterbook;

import java.sql.SQLException;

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

    public int GetKillCount(int level) {
        return switch (level) {
            case 0 -> first;
            case 1 -> second;
            case 2 -> third;
            default -> -1;
        };
    }
}
