// 약혼반지로 파트너에게 이동할 수 있는지 확인하고 이동한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CCastleLocation;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class EngagementRingItemUse {
    private EngagementRingItemUse() {}

    static ItemActionResult handleEngagementRing(ItemActionContext use) {
        User pc = use.player();
        CItem item = use.item();
        {
            User partner = null;
            boolean partner_stat = false;

            int chargeCount = item.getChargeCount();
            if (pc.getPartnerId() != 0) {
                partner = (User) CWorld.getInstance().findObject(pc.getPartnerId());
                if (chargeCount > 0) {
                    if (partner != null && partner.getPartnerId() != 0 && pc.getPartnerId() == partner.getId()
                            && partner.getPartnerId() == pc.getId()) {
                        partner_stat = true;
                        item.setChargeCount(item.getChargeCount() - 1);
                        pc.getInventory().updateItem(item, CUserInventory.COL_CHARGE_COUNT);
                    }
                }
            } else {
                SC_ServerMessage.send(pc, 662);

                return ItemActionResult.STOP;
            }

            if (partner_stat) {
                boolean castle_area = CCastleLocation.checkInAllWarArea(

                        partner.getX(), partner.getY(), partner.getMapId());
                if (castle_area == true || partner.isDead() || partner.getMapId() == 603
                        || partner.getMapId() == 255 || partner.getMapId() == 777 || partner.getMapId() == 778
                        || partner.getMapId() == 39 || partner.getMapId() == 5167 || partner.getMapId() == 5153
                        || partner.getMapId() == 5001 || (partner.getMapId() > 190 && partner.getMapId() < 201)
                        || (partner.getMapId() > 255 && partner.getMapId() < 260) || partner.getMapId() == 23
                        || partner.getMapId() == 5153 || partner.getMapId() == 5001 || partner.getMapId() == 24
                        || (partner.getMapId() > 239 && partner.getMapId() < 244)
                        || (partner.getMapId() > 247 && partner.getMapId() < 252)
                        || (partner.getMapId() > 280 && partner.getMapId() < 289)
                        || (partner.getMapId() > 1 && partner.getMapId() < 2)
                        || (partner.getMapId() > 1700 && partner.getMapId() < 1712)) {
                    SC_SystemMessage.send(pc, "당신의 파트너는 죽어있거나 갈 수 없는 곳에 있습니다.");
                }
            } else if (item.getChargeCount() > 0) {
                SC_ServerMessage.send(pc, 546);

            } else {
                SC_ServerMessage.send(pc, 79);

            }
        }
            return ItemActionResult.COMPLETE;
    }
}
