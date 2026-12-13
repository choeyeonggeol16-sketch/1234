// 선택한 아이템을 바닥에 내려놓는다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.Config;
import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.datatables.NoDropItem;
import l1j.server.server.logd.CLogD;
import l1j.server.server.logd.CLogD.ItemActionType;
import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.companion.instance.CPetDB;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.item.CItemId;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.shop.CEquipmentExchange;
import l1j.server.server.templates.CItemConstInfo;

public final class CS_DropItem {

    private static final int ENTRY_SIZE = 12;

    private static final int MAX_BATCH_ENTRIES = 180;

    private static final long STACKABLE_DROP_DELAY_MS = 2000L;

    private CS_DropItem() {
    }

    public static void handle(
            CUserSocket client,
            int length,
            int x,
            int y,
            int objectId,
            int count,
            byte[] entries) {

        if (client == null || length <= 0 || length > MAX_BATCH_ENTRIES) {
            return;
        }

        final User pc = client.getActiveChar();

        if (pc == null
                || pc.isDead()
                || pc.isGhost()
                || pc.get_teleport()
                || pc.getOnlineStatus() != 1) {
            return;
        }

        if (length == 1) {
            dropOne(pc, x, y, objectId, count);
            return;
        }

        if (entries == null) {
            return;
        }

        if (length > entries.length / ENTRY_SIZE) {
            return;
        }

        int offset = 0;

        for (int i = 0; i < length; i++) {
            final int dropX = PacketFields.readH(entries, offset);
            final int dropY = PacketFields.readH(entries, offset + 2);
            final int dropObjectId = PacketFields.readD(entries, offset + 4);
            final int dropCount = PacketFields.readD(entries, offset + 8);

            offset += ENTRY_SIZE;

            if (!dropOne(pc, dropX, dropY, dropObjectId, dropCount)) {
                return;
            }
        }
    }

    private static boolean dropOne(
            User pc,
            int x,
            int y,
            int objectId,
            int count) {

        if (pc == null
                || pc.isDead()
                || pc.isGhost()
                || pc.get_teleport()
                || pc.getOnlineStatus() != 1) {
            return false;
        }

        if (objectId <= 0 || count <= 0 || count > CInventory.MAX_AMOUNT) {
            return false;
        }

        if (!pc.getMap().isInMap(x, y)) {
            return false;
        }

        final int pcX = pc.getX();
        final int pcY = pc.getY();

        if (Math.abs(x - pcX) > 1 || Math.abs(y - pcY) > 1) {
            return false;
        }

        if (!pc.glanceCheck(x, y)) {
            return false;
        }

        final CInventory inventory = pc.getInventory();
        final CItem item = inventory.GetByServerID(objectId);

        if (item == null || item.getId() != objectId) {
            return false;
        }

        final long now = System.currentTimeMillis();

        if (item.getItemdelay3() >= now) {
            return true;
        }

        final CItemConstInfo template = item.getItem();

        if (template == null) {
            return false;
        }

        final int itemId = template.getItemId();

        if (item.getCount() <= 0 || count > item.getCount()) {
            return false;
        }

        if (!item.isStackable() && count != 1) {
            return false;
        }

        if ((!pc.isGm() && !template.isTradable())
                || itemId == CItemId.HIGH_CHARACTER_TRADE
                || itemId == CItemId.LOW_CHARACTER_TRADE) {

            SC_ServerMessage.send(pc, 210, template.getName());
            return false;
        }

        final int itemType = template.getType2();

        if (Config.ItemDrops && itemType != 0) {
            SC_SystemMessage.send(pc, "\\aJ경고 : 현재 서버특성상 잡템만 버릴 수 있습니다.");
            return false;
        }

        if (!pc.isGm() && NoDropItem.getInstance().isNoDropItem(itemId)) {
            final String itemName =
                    CObjectDB.LoadItem().findItemIdByName(itemId);

            SC_SystemMessage.send(pc, "서버 특성상 ["
                            + (itemName != null ? itemName : "아이템")
                            + "] 아이템(은)는 버릴수 없습니다.");
            return false;
        }

        final int mapId = pc.getMapId();

        if (mapId == 350
                || mapId == 340
                || mapId == 370
                || AreaBasedRule.isMarketMap(mapId)) {

            SC_SystemMessage.send(pc, "시장에서는 아이템을 버릴수 없습니다.");
            return false;
        }

        if (CEquipmentExchange.isOpen(pc)) {
            pc.sendPackets(
                    "변경권을 사용중이거나, 취소하셨으므로 리스후에 해당 행동이 가능합니다.");
            return false;
        }

        if (itemId == 80500) {
            SC_SystemMessage.send(pc, "훈련소 열쇠는 드랍이 불가능 합니다.");
            return false;
        }

        if (!pc.isGm() && item.getBless() >= 128) {
            SC_ServerMessage.send(pc, 210, template.getName());
            return false;
        }

        if (!CPetDB.is_companion_oblivion(item.getId())) {
            SC_ServerMessage.send(pc, 210, template.getName());
            return false;
        }

        if (isPetItem(pc, item.getId())) {
            SC_ServerMessage.send(pc, 210, template.getName());
            return false;
        }

        if (isDollItem(pc, item.getId())) {
            SC_ServerMessage.send(pc, 210, template.getName());
            return false;
        }

        if (item.isEquipped()) {
            SC_ServerMessage.send(pc, 125);
            return false;
        }

        final CItem current = inventory.GetByServerID(objectId);

        if (current != item
                || current.getCount() <= 0
                || count > current.getCount()
                || current.isEquipped()) {
            return false;
        }

        final CGroundInventory ground =
                CWorld.getInstance().getInventory(
                        x,
                        y,
                        (short) mapId);

        if (ground == null) {
            return false;
        }

        final CItem moved =
                inventory.tradeItem(
                        current,
                        count,
                        ground);

        if (moved == null) {
            return false;
        }

        if (!pc.isGm()) {
            moved.setGiveItem(true);
        }

        if (current.isStackable()) {
            final long nextDropTime = now + STACKABLE_DROP_DELAY_MS;

            moved.setItemdelay3(nextDropTime);

            final CItem remain = inventory.GetByServerID(objectId);

            if (remain == current) {
                remain.setItemdelay3(nextDropTime);
            }
        }

        pc.refreshLight();

        CLogD.getInstance().addItemAction(
                ItemActionType.Drop,
                pc,
                moved,
                count);

        return true;
    }

    private static boolean isPetItem(User pc, int objectId) {
        final var companion = pc.get_companion();
        return companion != null && companion.get_control_object_id() == objectId;
    }

    private static boolean isDollItem(
            User pc,
            int objectId) {

        for (Object value : pc.getDollList().values()) {
            if (!(value instanceof CMagicDoll)) {
                continue;
            }

            final CMagicDoll doll = (CMagicDoll) value;

            if (doll.getItemObjId() == objectId) {
                return true;
            }
        }

        return false;
    }

}
