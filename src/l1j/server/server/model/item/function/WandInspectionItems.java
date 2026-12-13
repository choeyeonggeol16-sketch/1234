// 조사용 막대로 대상의 외형 번호와 위치, 드롭 목록을 조회한다.
package l1j.server.server.model.item.function;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.inventory.CUserInventory;
import l1j.server.server.model.network.core.sc.packet.SC_AttackPacket;
import l1j.server.server.model.network.core.sc.packet.SC_Serchdrop2;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

public final class WandInspectionItems {
    private WandInspectionItems() {}
	public static void useFieldObjectRemovalWand1(User pc, int targetId, CItem item) {
		SC_AttackPacket.send(pc.getNetConnection(), pc, 0, ActionCodes.ACTION_Wand);
		SC_AttackPacket.broadcast(pc, 0, ActionCodes.ACTION_Wand);
		CWorldObject target = CWorld.getInstance().findObject(targetId);
		if (target != null && target instanceof CNPC) {
			CNPC npc = (CNPC) target;
			SC_SystemMessage.send(pc, "\\f;NPC이름: \\aA"+npc.getName());
			SC_SystemMessage.send(pc, "\\f;NPC번호: \\aA"+npc.getNpcId()+"  \\f;이미지번호(GfxId) : \\aA"+npc.getCurrentSpriteId());
			SC_SystemMessage.send(pc, "\\f;해당위치: \\aAX - " + npc.getX() + " \\f;/ \\aAY - " + npc.getY() + " \\f;/ \\aAMap - " + npc.getMapId());

			pc.getInventory().updateItem(item, CUserInventory.COL_CHARGE_COUNT);
		}
	}

	public static void serchdroplist2(User pc, int targetId, CItem item) {
		long curtime = System.currentTimeMillis() / 1000;

		SC_AttackPacket.send(pc.getNetConnection(), pc, 0, ActionCodes.ACTION_Wand);
		SC_AttackPacket.broadcast(pc, 0, ActionCodes.ACTION_Wand);
		CWorldObject target = CWorld.getInstance().findObject(targetId);
		if (target != null && target instanceof CMonster) {
			CMonster npc = (CMonster) target;

			int transformId = npc.getNpcTemplate().getTransformId();
			if (transformId == -1) {
				SC_Serchdrop2.send(pc, npc.getNpcId());
				pc.setQuizTime(curtime);
			} else {
				SC_Serchdrop2.send(pc, transformId);
				pc.setQuizTime(curtime);
			}
		}
	}
}
