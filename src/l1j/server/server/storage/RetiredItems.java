// 폐지한 아이템의 저장 기록은 보존하고 게임 내 조회에서 제외한다.
package l1j.server.server.storage;

import java.util.Arrays;
import java.util.stream.Collectors;

public final class RetiredItems {
    private static final int[] ITEM_IDS = {
        10888, 50512, 70701, 70702, 70703, 70712, 70713, 70714,
        70715, 70716, 70717, 70718, 70719, 70732, 80805, 80888,
        300001, 400001, 500001, 600001, 700001, 700701, 700703, 700712,
        700713, 700715, 700716, 700717, 700732, 700808, 770701, 770712,
        770713, 770715, 770716, 770717, 770732, 770808, 800805, 800889,
        880800, 880805, 880889, 900001, 4100108, 5922210
    };

    public static final String VISIBLE_SQL;

    static {
        Arrays.sort(ITEM_IDS);
        VISIBLE_SQL = Arrays.stream(ITEM_IDS).mapToObj(Integer::toString)
                .collect(Collectors.joining(",", "item_id NOT IN (", ")"));
    }

    private RetiredItems() {}

    public static boolean contains(int itemId) {
        return Arrays.binarySearch(ITEM_IDS, itemId) >= 0;
    }
}
