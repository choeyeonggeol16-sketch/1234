// 캐릭터의 아이템 사용과 생성 요청을 처리한다.
package l1j.server.server.model.item.function;

import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CBuffUtil;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CreatureItemActions {
    private CreatureItemActions() {}

    static final Logger ITEM_USE2_LOG=Logger.getLogger(SpecialConsumableRouter.class.getName());

    public static void UseItem(CUserSocket client, User pc, CItem item,
            int itemObjid, int targetId, int x, int y, String name, int skillId) {
        ItemActionService.use(client,pc,item,itemObjid,targetId,x,y,name,skillId);
    }

public static boolean createNewItem(User pc, int item_id, int count) {
        return ItemCreationItems.createNewItem(pc, item_id, count);
    }

static boolean createGMItem(User pc, int item_id, int count) {
        return ItemCreationItems.createGMItem(pc, item_id, count);
    }

static boolean createNewItem2(User pc, int item_id, int count, int EnchantLevel) {
        return ItemCreationItems.createNewItem2(pc, item_id, count, EnchantLevel);
    }

    public static void cancelAbsoluteBarrier(User pc) {
        CBuffUtil.cancelBarrier(pc);
    }

}
