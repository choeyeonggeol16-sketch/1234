// 좌표 이동 주문서로 지정한 위치에 캐릭터를 이동시킨다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.templates.CEtcItem;

final class WorldDestinationItems {
    private WorldDestinationItems() {}

    static ItemActionResult coordinateScroll(ItemActionContext use) {
        User pc = use.player();
        CUserSocket client = use.client();
        CItem item = use.item();
        int itemId = use.itemId();
        int itemObjectId = use.itemObjectId();
        int skillId = use.skillId();
        int spellTargetId = use.spellTargetId();
        int spellTargetX = use.spellX();
        int spellTargetY = use.spellY();

            int locX = ((CEtcItem) item.getItem()).get_locx();
            int locY = ((CEtcItem) item.getItem()).get_locy();
            short mapId = ((CEtcItem) item.getItem()).get_mapid();
            if (locX != 0 && locY != 0) {

                if (pc.hasSkillEffect(CSkillId.버닝샷)  ) {
                    SC_Paralysis.send(pc, SC_Paralysis.TYPE_TELEPORT_UNLOCK, false);
                    return ItemActionResult.STOP;
                }

                if (AreaBasedRule.canEscapeOrGm(pc)) {
                    TeleportItemPayment.use(pc, item, locX, locY, mapId, pc.getAutoHunt(),
                            () -> cancelAbsoluteBarrier(pc), true);
                    return ItemActionResult.STOP;
                } else {
                    SC_ServerMessage.send(pc, 647);
                    cancelAbsoluteBarrier(pc);
                }
            } else {
                if (item.getCount() < 1) {
                    SC_ServerMessage.send(pc, 329, item.getLogName());
                }
            }
                return ItemActionResult.STOP;
    }
    static ItemActionResult handlePointTeleport(ItemActionContext use) {
        User pc = use.player();
        if (!pc.isGm()) return ItemActionResult.STOP;
        pc.TeleportToLocation(use.spellX(), use.spellY(), pc.getMapId(), pc.getHeading(),
                169, false, pc.getAutoHunt());
        return ItemActionResult.COMPLETE;
    }

}
