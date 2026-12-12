package l1j.server.server.model.item.function;

import l1j.server.server.datatables.ResolventTable;
import l1j.server.server.model.inventory.CInventoryTransaction;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.templates.CEtcItem;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

/** Domain-specific item handler; original transaction ordering preserved. */
final class ResolventPairRules {
    private ResolventPairRules() {}

    static boolean validResolventPair(
            User pc, CItem target, CItem solvent, int expectedId) {
        if (pc == null) return false;
        if (target == null || solvent == null) {
            SC_ServerMessage.send(pc, 79);
            return false;
        }
        if (solvent.getItemId() != expectedId || target == solvent) {
            SC_ServerMessage.send(pc, 1161);
            return false;
        }
        return true;
    }
}
