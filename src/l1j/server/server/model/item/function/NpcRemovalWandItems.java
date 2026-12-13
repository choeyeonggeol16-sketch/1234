// 제거용 막대로 지정한 필드 NPC를 삭제한다.
package l1j.server.server.model.item.function;

import l1j.server.server.ActionCodes;
import l1j.server.server.datatables.NpcSpawnTable;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_AttackPacket;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class NpcRemovalWandItems {
    private NpcRemovalWandItems() {}

static void useFieldObjectRemovalWand(User pc, int targetId, CItem item) {
    SC_AttackPacket.send(pc.getNetConnection(), pc, 0, ActionCodes.ACTION_Wand);
    SC_AttackPacket.broadcast(pc, 0, ActionCodes.ACTION_Wand);
    CWorldObject target = CWorld.getInstance().findObject(targetId);
    if (target != null && target instanceof CNPC) {
        CNPC npc = (CNPC) target;
        NpcSpawnTable.getInstance().removeSpawn(npc);
        npc.setRespawn(false);
        npc.startTimedDelete(1 * 1);
        SC_SystemMessage.send(pc, "GM: 해당 엔피씨가 삭제 되었습니다.");
        pc.getInventory().updateItem(item, CUserInventory.COL_CHARGE_COUNT);
    }
}
}
