package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;

/** Existing public fishing item API; routing is allocation-free. */
public final class FishitemService {
    private FishitemService() {}

    public static void clickItem(User pc, int itemId, int fishX, int fishY,
            CItem item, int itemObjectId) {
        FishingIslandRodUse.clickItem(pc, itemId, fishX, fishY, item, itemObjectId);
    }

    public static void clickItem1(User pc, int itemId, int fishX, int fishY,
            CItem item, int itemObjectId) {
        FishingPondRodUse.clickItem1(pc, itemId, fishX, fishY, item, itemObjectId);
    }
}
