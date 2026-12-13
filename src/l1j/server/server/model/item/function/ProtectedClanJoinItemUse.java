// 신규 보호 혈맹 가입 아이템의 레벨 조건과 가입 절차를 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CPledgeJoin;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.utils.CommonUtil;

final class ProtectedClanJoinItemUse {
    private static final String[] PROTECTED_CLAN_NAMES = { "중립" };

    private ProtectedClanJoinItemUse() {}

    static ItemActionResult handleJoinProtectedClan(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        {
            if (pc.getLevel() >= Config.신규혈맹보호레벨) {
                SC_SystemMessage.send(pc, Config.신규혈맹보호레벨 + "레벨 이상은 "+Config.신규혈맹이름+"혈맹에 가입할 수 없습니다.");
                return ItemActionResult.STOP;
            }

            if (pc.getClanid() != 0) {
                SC_SystemMessage.send(pc, "당신은 이미 혈맹에 가입하였습니다.");
                return ItemActionResult.COMPLETE;
            }

            int random_id = CommonUtil.random(1);

            CPledge clan = CWorld.getInstance().findClan(PROTECTED_CLAN_NAMES[random_id]);
            CPledgeJoin.getInstance().tutorialJoin(clan, pc);
            pc.getInventory().DeleteItemAmount(item, 1);
            pc.TeleportToLocation(pc.getX(), pc.getY(), pc.getMapId(), pc.getHeading(), 169, false, false);
            return ItemActionResult.COMPLETE;
        }
    }
}
