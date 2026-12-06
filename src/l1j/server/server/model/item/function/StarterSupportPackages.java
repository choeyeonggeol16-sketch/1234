package l1j.server.server.model.item.function;

import java.util.ArrayList;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.Instance.L1PcInstance;

/** Support package entrypoint; shared recipe staging preserves its original scope. */
final class StarterSupportPackages {
    private StarterSupportPackages() {}

    static void stage(L1PcInstance pc, int itemId, L1InventoryTransaction tx, ArrayList<String> messages) {
        EquipmentStarterPackages.stageSupport(pc, itemId, tx, messages);
    }
}
