// 사용할 아이템을 확인하고 효과를 적용한다.
package l1j.server.server.model.network.core.cs.packet;

import l1j.server.server.model.item.function.EquipmentItemActions;
import l1j.server.server.model.network.buffer.Disassemble;
import l1j.server.server.model.network.core.connection.CUserSocket;

public final class CS_ItemUse {
    private CS_ItemUse() {}

    public static void handle(CUserSocket client, int itemObjid, int targetId,
            int x, int y, String name, int skillId) {
        handle(client, itemObjid, targetId, x, y, name, skillId, null);
    }

    public static void handle(CUserSocket client, int itemObjid, int targetId,
            int x, int y, String name, int skillId, Disassemble request) {
        if (client == null) return;
        CUserPacketHandler.OnUseItemPacket(client, itemObjid, targetId, x, y, name, skillId, request);
    }

    static int readTowerMenuSlot(Disassemble request, int skillId) {
        if (skillId >= 0) return skillId;
        if (request == null) return -1;
        final int limit = request.limit();
        if (limit < 6 || limit > 13) return -1;
        for (int offset = 6; offset < limit; offset++) {
            if (request.readByte(offset) != 0) return -1;
        }
        return request.readByte(5) & 0xFF;
    }

    public static boolean is_legend_weapon(int itemId) {
        return EquipmentItemActions.is_legend_weapon(itemId);
    }
}
