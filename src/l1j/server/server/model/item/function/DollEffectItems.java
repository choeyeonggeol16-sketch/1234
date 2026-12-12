package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;

/** Existing item-domain API for removing all doll potential effects. */
public final class DollEffectItems {
    private DollEffectItems() {}

    public static void RemoveDollPotential(User pc) {
        DollPotentialRemoval.remove(pc);
        SC_OwnCharAttrDef.send(pc);
    }
}
