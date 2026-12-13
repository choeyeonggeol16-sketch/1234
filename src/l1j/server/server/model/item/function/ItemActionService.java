// 아이템 사용 조건 확인부터 효과 실행과 마무리까지 조율한다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.cs.packet.CS_ItemUse;
import l1j.server.server.utils.SupplementalItemIds;

final class ItemActionService {
    private static final Logger LOG=Logger.getLogger(CS_ItemUse.class.getName());
    private ItemActionService() {}

    static void use(CUserSocket client, User pc, CItem item,
            int itemObjectId, int targetId, int x, int y, String name, int skillId) {
        final int itemId=item.getItem().getItemId();
        if (itemId == 474747 || itemId == 474748 || itemId == 700085 || itemId == 700086
                || itemId == 3000109) return;
        if(SupplementalItemIds.contains(itemId)) {
            SupplementalItemActions.use(client,pc,item,targetId);
            return;
        }
        if(!ItemTargetDecoder.showSelection(pc,itemId,name)) return;
        if(!ItemActionAdmission.canUse(pc,item)) return;
        if (LOG.isLoggable(Level.FINEST)) {
            final int mode = ItemTargetDecoder.modeOf(itemId, item.getItem().getUseType());
            final int targetObjectId = mode == ItemTargetDecoder.ITEM ? targetId
                    : mode == ItemTargetDecoder.DEFAULT ? skillId : 0;
            final String text = mode == ItemTargetDecoder.NAME
                    || mode == ItemTargetDecoder.TARGET_NAME ? name : "";
            LOG.finest("request item use (obj) = " + itemObjectId
                    + " action = " + targetObjectId + " value = " + text);
        }
        final int type2 = item.getItem().getType2();
        if (type2 == 0) {
            if (!ItemActionAdmission.canUseEtc(pc, item)) return;
            if (ItemActionPreparation.stopsDispatch(pc, item, itemId)) return;
        } else {
            ItemActionDispatcher.useEquipment(pc, item, type2);
            if (type2 == 2 && (itemId == 20077 || itemId == 20062 || itemId == 120077)
                    && item.isEquipped() && !pc.isInvisble()) {
                pc.beginInvisTimer();
            }
            return;
        }
        final ItemActionContext use = new ItemActionContext(
                client, pc, item, itemObjectId, targetId, x, y, name, skillId);
        if (ItemActionDispatcher.use(use) == ItemActionResult.COMPLETE)
            ItemActionCompletion.finish(use);
    }
}
