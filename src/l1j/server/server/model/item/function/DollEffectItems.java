// 마법인형의 잠재력 효과 해제 요청을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;

public final class DollEffectItems {
    private DollEffectItems() {}

    public static void RemoveDollPotential(User pc) {
        DollPotentialRemoval.remove(pc);
        SC_OwnCharAttrDef.send(pc);
    }
}
