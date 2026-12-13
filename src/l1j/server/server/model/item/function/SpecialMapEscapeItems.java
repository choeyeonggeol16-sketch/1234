// 특수 맵과 현재 위치가 귀환 가능한지 확인하고 이동한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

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
