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

final class WorldRewardAndCraftItems {
    private WorldRewardAndCraftItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
case 777000:
			ItemReceiptOperations.UseDurableExchange(pc, itemInstance, 555000);
			break;
		
case 777001:
			ItemReceiptOperations.UseDurableExchange(pc, itemInstance, 555001);
			break;
		
case 777002:
			ItemReceiptOperations.UseDurableExchange(pc, itemInstance, 555002);
			break;
		
case 777003:
			ItemReceiptOperations.UseDurableExchange(pc, itemInstance, 555003);
			break;
		
case 5100135:
			TowerCharmCraftingItems.UseDurableTowerCharm(pc, itemInstance);
			break;
		
case 875640382:
			CNeigeItemBox.lowbox(pc, itemInstance);
			break;
		
case 875640407:
			CNeigeItemBox.herobox(pc, itemInstance);
			break;
		
case 414100:
            CS_Attr.resetKillDeath(pc, itemInstance, true, false);
            break;
        
case 414101:
            CS_Attr.resetKillDeath(pc, itemInstance, false, true);
            break;
        
case 414102:
            CS_Attr.resetKillDeath(pc, itemInstance, true, true);
            break;

		
case 40964:
		case 41036:
			TargetedPurificationReceipt.useTargetedPurification(pc, itemInstance, otherItemInstance);
			break;
		
case 3000194:
		case 41299:
		case 41300:
		case 41303:
		case 41304:
			MoneyBoxTransactions.useRandomMoneyBox(pc, itemInstance);
			break;

		
case 887799:
			ItemReceiptOperations.UseDurableExchange(pc, itemInstance, pc.getType() == 1 ? 41148 : pc.getType() == 3 ? 40222 : pc.getType() == 4 ? 5559 : pc.getType() == 7 ? 210125 : 41148);
			break;
		
case 887700:
			ItemReceiptOperations.UseDurableExchange(pc, itemInstance, pc.getType() == 1 ? 4100102 : pc.getType() == 4 ? 4100105 : pc.getType() == 7 ? 4100112 : 4100102);
			break;


        }
    }
}
