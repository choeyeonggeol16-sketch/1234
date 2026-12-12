package l1j.server.server.model.item.function;
import l1j.server.server.model.network.core.cs.packet.CS_Attr;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.CNeigeItemBox;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.utils.CSpawnUtil;
import l1j.server.server.model.network.core.sc.packet.SC_Sound;

final class WorldDollPotentialItems {
    private WorldDollPotentialItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
case 300001:
			DollPotentialItems.apply(pc, itemInstance, otherItemInstance);
			break;
		
case 700001:
			DollPotentialItems.apply(pc, itemInstance, otherItemInstance);
			break;
		
case 900001:

			if (!pc.getInventory().HaveItemByClassId(900001, 100)) {
				SC_SystemMessage.send(pc, "잠재력 강화의 비약이 부족합니다.");
				SC_SystemMessage.send(pc, "100개 모을 시 [잠재력 강화]아이템으로 제작됩니다.");
				return;
			}
			ReceiptCraftingItems.UseDurableCraft(pc, 900001, 100, 300001,
					() -> SC_ChatPacket.sendDirect(pc, pc, "잠재력 강화 아이템을 제작하었습니다."));
			break;
		
case 400001:
			DollPotentialItems.apply(pc, itemInstance, otherItemInstance);
			break;
		
case 500001:
			DollPotentialItems.apply(pc, itemInstance, otherItemInstance);
			break;
		
case 600001:
			DollPotentialItems.apply(pc, itemInstance, otherItemInstance);
			break;
		
        }
    }
}
