// 용해제와 분해 대상 아이템의 조합이 유효한지 검사한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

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
