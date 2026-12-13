// 석상과의 거리 등 조건을 확인하고 오만의 탑 부적 이동을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public class OmanAmuletHandler {

    private static final OmanAmuletHandler instance = new OmanAmuletHandler();
    public static OmanAmuletHandler getInstance() { return instance; }

    private static final int[] FLOOR_X = {32735, 32727, 32726, 32620, 32601, 32611, 32618, 32602, 32613, 32730};
    private static final int[] FLOOR_Y = {32798, 32803, 32803, 32859, 32866, 32863, 32866, 32867, 32866, 32803};

    private OmanAmuletHandler() {}

    public void clickItem(User pc, int itemId) {
        if (pc == null) return;
        if (CCreatureSkillMod.IsParalyzedOrAsleep(pc) || pc.isDead()) return;

        if (TowerTeleportRestriction.rejectIfBlocked(pc)) return;

        if (!pc.getMap().isEscapable()) {
            SC_SystemMessage.send(pc, "이곳에서는 부적을 사용할 수 없습니다.");
            return;
        }

        int floor;
        if (itemId >= 830012 && itemId <= 830021) {
            floor = itemId - 830011;
        } else if (itemId >= 830022 && itemId <= 830031) {
            floor = itemId - 830021;
        } else {
            return;
        }

        if (floor >= 1 && floor <= FLOOR_X.length) {
            pc.TeleportToLocation(FLOOR_X[floor - 1], FLOOR_Y[floor - 1], 100 + floor,
                    pc.getHeading(), 169, true, pc.getAutoHunt());
        }
    }

}
