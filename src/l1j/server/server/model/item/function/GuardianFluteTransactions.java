// 수호자 피리의 보상 소지 여부를 확인하고 지급 결과를 저장한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CGuardian;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_Sound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class GuardianFluteTransactions {
    private GuardianFluteTransactions() {}

    static void useGuardianFlute(User pc, CItem flute) {
        if (pc == null || flute == null || flute.getItemId() != 40493
                || pc.getInventory().GetByServerID(flute.getId()) != flute) return;
        boolean guardianPresent = false;
        for (CWorldObject visible : pc.getKnownObjects()) {
            if (visible instanceof CGuardian guardian
                    && guardian.getNpcTemplate() != null
                    && guardian.getNpcTemplate().get_npcId() == 70850) {
                guardianPresent = true;
                break;
            }
        }
        if (!guardianPresent) {
            SC_Sound.send(pc, 165);
            SC_Sound.broadcast(pc, 165);
            return;
        }
        try (CInventoryTransaction tx = CInventoryTransaction.begin(pc, flute.getId())) {
            if (!tx.debit(flute, 1)) return;
            if (tx.grant(88, 1) == null) {
                SC_SystemMessage.send(pc, "보상을 소지할 수 없습니다.");
                return;
            }
            tx.onFailure(() -> SC_SystemMessage.send(pc, "플룻 보상이 확정되지 않았습니다."));
            tx.commitAfterInventoryRelease(() -> {
                SC_Sound.send(pc, 165);
                SC_Sound.broadcast(pc, 165);
            });
        } catch (RuntimeException failure) {
            SC_SystemMessage.send(pc, "아이템 처리가 진행 중이거나 플룻 보상을 받을 수 없습니다.");
        }
    }

}
