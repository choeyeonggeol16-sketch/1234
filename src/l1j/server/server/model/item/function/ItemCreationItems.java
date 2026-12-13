// 일반 아이템과 운영자용 아이템을 생성한다.
package l1j.server.server.model.item.function;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.enchant.AccessoryEnchantCap;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

final class ItemCreationItems {
    private ItemCreationItems() {}

    public static boolean createNewItem(User pc, int itemId, int count) {
        return create(pc, itemId, count, 0, false);
    }

    static boolean createGMItem(User pc, int itemId, int count) {
        return create(pc, itemId, count, 0, true);
    }

    static boolean createNewItem2(User pc, int itemId, int count, int enchantLevel) {
        return create(pc, itemId, count, enchantLevel, true);
    }

    private static boolean create(User pc, int itemId, int count,
            int enchantLevel, boolean explicitProperties) {
        if (pc == null || count <= 0 || !AccessoryEnchantCap.canCreate(itemId, enchantLevel)) return false;
        final CItem item = CObjectDB.LoadItem().createItem(itemId);
        if (item == null) return false;
        try {
            item.setCount(count);
            if (explicitProperties) {
                item.setEnchantLevel(enchantLevel);
                item.setIdentified(true);
            }
            if (pc.getInventory().CheckAddable(item, count) != CInventory.OK) {
                SC_ServerMessage.send(pc, 82);
                return false;
            }
            if (pc.getInventory().CreateOrAddItem(item) == null) return false;
            SC_ServerMessage.send(pc, 403, item.getLogName());
            return true;
        } finally {
            if (pc.getInventory().GetByServerID(item.getId()) != item) {
                CWorld.getInstance().removeObject(item);
            }
        }
    }
}
