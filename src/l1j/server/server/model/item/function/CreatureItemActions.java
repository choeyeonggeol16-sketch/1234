package l1j.server.server.model.item.function;

import java.sql.Timestamp;
import java.util.Calendar;
import java.util.logging.Logger;
import l1j.server.server.ActionCodes;
import l1j.server.server.datatables.NpcSpawnTable;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.skill.CBuffUtil;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_AttackPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import static l1j.server.server.model.item.function.ItemReceiptOperations.UseDurableConsume;

/** Compatibility entry and shared legacy effect helpers. */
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
