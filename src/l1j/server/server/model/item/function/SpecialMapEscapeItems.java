package l1j.server.server.model.item.function;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.character.combat.arena.stadium.StadiumManager;
import l1j.server.server.ActionCodes;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.Instance.CControlTower;
import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.sc.packet.SC_AttackStatus;
import l1j.server.server.model.network.core.sc.packet.SC_MessageYN;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;
import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;
import static l1j.server.server.model.item.function.TransformationItems.polyAction;

/** Item-specific action effects dispatched by item ID. */
final class SpecialMapEscapeItems {
    private SpecialMapEscapeItems() {}

    static ItemActionResult handleReturnFromSpecialMap(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        if (AreaBasedRule.isSpecialReturnRestrictedMap(pc.getMapId())) {
            SC_SystemMessage.send(pc, "해당 위치 및 맵에서는 사용이 불가능 합니다.");
            return ItemActionResult.STOP;
        }

        if (AreaBasedRule.canEscapeOrGm(pc)) {
            final int rx = GameRandom.nextInt(7);
            final int ux = 32768 + rx;
            final int uy = 32834 + rx;
            TeleportItemPayment.use(pc, item, ux, uy, 622, pc.getAutoHunt(),
                () -> cancelAbsoluteBarrier(pc), true);
            return ItemActionResult.STOP;
        } else {
            SC_ServerMessage.send(pc, 647);
            cancelAbsoluteBarrier(pc);
        }
        return ItemActionResult.COMPLETE;
    }

}
