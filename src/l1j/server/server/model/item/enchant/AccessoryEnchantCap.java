package l1j.server.server.model.item.enchant;

/** Fixed strengthening ceiling for the original Snapper, Roomtis and insignia families. */
public final class AccessoryEnchantCap {
    public static final int MAX_LEVEL = 8;
    public static final String NOTICE = "이 장신구는 +8까지만 강화할 수 있습니다.";

    private AccessoryEnchantCap() {}

    public static boolean isSnapper(int itemId) {
        return itemId >= 22224 && itemId <= 22228
                || itemId >= 222290 && itemId <= 222291
                || itemId >= 222330 && itemId <= 222336;
    }

    public static boolean isRoomtis(int itemId) {
        return itemId >= 22229 && itemId <= 22231
                || itemId >= 222337 && itemId <= 222341;
    }

    public static boolean isInsignia(int itemId) {
        return itemId >= 900081 && itemId <= 900084
                || itemId >= 900152 && itemId <= 900154;
    }

    public static boolean appliesTo(int itemId) {
        return isSnapper(itemId) || isRoomtis(itemId) || isInsignia(itemId);
    }

    public static boolean canStrengthen(int itemId, int currentLevel) {
        return currentLevel < MAX_LEVEL || !appliesTo(itemId);
    }

    public static boolean canCreate(int itemId, long level) {
        return level <= MAX_LEVEL || !appliesTo(itemId);
    }
}
