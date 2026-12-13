// 소환 아이템에 대응하는 외형 정보를 등록하고 조회한다.
package l1j.server.server.model.item.doll;

import java.util.Map;

public final class SpriteDB {
    private static Map<Integer, CDoll> templates;

    private SpriteDB() {}

    static void install(Map<Integer, CDoll> catalog) {
        if (templates != null) throw new IllegalStateException("SpriteDB already initialized");
        templates = catalog;
    }

    public static CDoll getInfo(int itemClassId) {
        DollRegistry.initialize();
        return templates.get(itemClassId);
    }

    public static int size() {
        DollRegistry.initialize();
        return templates.size();
    }
}
