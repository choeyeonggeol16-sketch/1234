// 직업별 선물 꾸러미의 소지 가능 여부를 확인하고 보상을 지급한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.ClassGiftBundleTable.CLASS_GIFT_COMMON;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class ClassGiftRewardTransactions {
    private ClassGiftRewardTransactions() {}

    static void useClassGiftBundle(User pc, CItem voucher) {
        if (pc == null || voucher == null || voucher.getItemId() != 5922794
                || pc.getInventory().GetByServerID(voucher.getId()) != voucher) return;
        final int classType = pc.getType();
        final int classReward;
        switch (classType) {
        case 0: case 1: case 4: case 5: case 7:
            classReward = 600209;
            break;
        case 2:
            classReward = pc.GetStatStr() < 40 ? 600210 : 600209;
            break;
        case 3: case 6:
            classReward = 600211;
            break;
        default:
            return;
        }
        try (CInventoryTransaction tx = CInventoryTransaction.begin(pc, voucher.getId())) {
            if (!tx.debit(voucher, 1)) return;
            if (tx.grant(classReward, 1) == null) {
                SC_SystemMessage.send(pc, "보상 아이템을 소지할 수 없습니다.");
                return;
            }
            for (int reward : CLASS_GIFT_COMMON) {
                if (tx.grant(reward, 1) == null) {
                    SC_SystemMessage.send(pc, "보상 아이템을 소지할 수 없습니다.");
                    return;
                }
            }
            tx.onFailure(() -> SC_SystemMessage.send(pc, "클래스 보상이 확정되지 않았습니다."));
            tx.commitAfterInventoryRelease(() -> { });
        } catch (RuntimeException failure) {
            SC_SystemMessage.send(pc, "아이템 처리가 진행 중이거나 클래스 보상을 받을 수 없습니다.");
        }
    }

}
