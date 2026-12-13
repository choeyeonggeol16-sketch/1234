// 오만의 탑 부적을 무작위로 교환한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

public class OmanRandomAmulet {

    public static void clickItem(User pc, int itemId, CItem item) {
        if (pc == null || item == null || item.getItemId() != itemId
                || pc.getInventory().GetByServerID(item.getId()) != item) return;

        final int floor = itemId >= 830052 ? itemId - 830052 : itemId - 830042;
        if (floor < 0 || floor >= 10) return;
        final int successRate = floor < 6 ? 40 : 30;
        final int rewardId = (GameRandom.nextInt(100) < successRate
                ? 830022 : 830012) + floor;

        try (CInventoryTransaction tx = CInventoryTransaction.begin(pc, item.getId())) {
            if (!tx.debit(item, 1)) return;
            final CItem reward = tx.grant(rewardId, 1);
            if (reward == null) {
                SC_ServerMessage.send(pc, 82);
                return;
            }
            final String rewardName = reward.getLogName();
            tx.onFailure(() -> SC_SystemMessage.send(pc, "오만의 탑 부적 교환이 확정되지 않았습니다."));
            tx.commitAfterInventoryRelease(() -> SC_ServerMessage.send(pc, 403, rewardName));
        } catch (RuntimeException failure) {
            SC_SystemMessage.send(pc, "아이템 처리가 진행 중이거나 부적을 소지할 수 없습니다.");
        }
    }
}
