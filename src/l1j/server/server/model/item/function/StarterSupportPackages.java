package l1j.server.server.model.item.function;

import java.util.ArrayList;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.Instance.User;

/** Support package entrypoint; shared recipe staging preserves its original scope. */
final class StarterSupportPackages {
    private StarterSupportPackages() {}

    static void stage(User pc, int itemId, CInventoryTransaction tx, ArrayList<String> messages) {
        EquipmentStarterPackages.stageSupport(pc, itemId, tx, messages);
    }
}
