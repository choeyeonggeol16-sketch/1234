// 지정한 경주용 버그베어를 막대로 넘어뜨린다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.event.bugrace.CBugRace;

final class BugRaceControlWandItems {
    private BugRaceControlWandItems() {}

static void use_bug_down_wand(User pc, int target_id, CItem item){
    if(!pc.isGm())
        return;

    pc.sendPackets(CBugRace.getInstance().down_bug(target_id) ? "선택한 버그베어를 넘어뜨렸습니다." : "넘어뜨릴 버그베어를 찾을 수 없습니다.");
}
    static void useNumberedDownWand(User pc, int itemId) {
        if (!pc.isGm()) return;
        int idx = itemId - 4100255;
        if (CBugRace.getInstance().TumbleLane(idx))
            pc.sendPackets(String.format("%d번 버그베어를 넘어뜨렸습니다.", idx + 1));
    }

}
