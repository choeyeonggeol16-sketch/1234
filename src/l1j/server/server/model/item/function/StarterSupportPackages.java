// 신규 지원 패키지에 포함할 아이템을 준비한다.
package l1j.server.server.model.item.function;

import java.util.ArrayList;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventoryTransaction;

final class StarterSupportPackages {
    private StarterSupportPackages() {}

    static void stage(User pc, int itemId, CInventoryTransaction tx, ArrayList<String> messages) {
        EquipmentStarterPackages.stageSupport(pc, itemId, tx, messages);
    }
}
