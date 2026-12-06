package l1j.server.server.model.item.doll;

import java.util.Map;

/** Owns the single item-class-ID index of immutable sprite definitions. */
public final class SpriteDB {
    private static Map<Integer, CDoll> templates;

    private SpriteDB() {}

    // Called once during DollRegistry's class initialization, after validation.
    static void install(Map<Integer, CDoll> catalog) {
        if (templates != null) throw new IllegalStateException("SpriteDB already initialized");
        templates = catalog;
    }

    public static CDoll getInfo(int itemClassId) {
        DollRegistry.initialize(); // class-init barrier also publishes the catalog
        return templates.get(itemClassId);
    }

    public static int size() {
        DollRegistry.initialize();
        return templates.size();
    }
}
