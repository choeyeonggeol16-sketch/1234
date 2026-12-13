// 랜턴 오일과 이벤트 소품 등 퀘스트 아이템의 사용을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_Sound;
import l1j.server.server.model.quest.CQuestSystem;
import l1j.server.server.utils.CSpawnUtil;

final class WorldQuestAndEventItems {
    private WorldQuestAndEventItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
case 40003:
            LanternOilReceipt.useDurableLanternOil(pc, itemInstance);
            break;

case 40566: {

		    if (pc.isElf()
		            && pc.getX() >= 33971
		            && pc.getX() <= 33975
		            && pc.getY() >= 32324
		            && pc.getY() <= 32328
		            && pc.getMapId() == 4
		            && !pc.getInventory().HaveItemByClassId(40548)) {

		        final CNPC npc =
		                CWorld.getInstance()
		                        .findNpcByNpcId(45300);

		        if (npc instanceof CMonster) {

		            SC_ServerMessage.send(pc, 79);

		        } else {

		            CSpawnUtil.spawn(
		                    pc,
		                    45300,
		                    0,
		                    0);
		        }

		    } else {

		        SC_ServerMessage.send(pc, 79);
		    }

		    break;
		}
case 40700: {

		    SC_Sound.send(pc, 10);
		    SC_Sound.broadcast(pc, 10);

		    if (pc.getX() >= 32619
		            && pc.getX() <= 32623
		            && pc.getY() >= 33120
		            && pc.getY() <= 33124
		            && pc.getMapId() == 440) {

		        final CNPC npc =
		                CWorld.getInstance()
		                        .findNpcByNpcId(45875);

		        if (!(npc instanceof CMonster)) {
		            CSpawnUtil.spawn(
		                    pc,
		                    45875,
		                    0,
		                    0);
		        }
		    }

		    break;
		}

case 41121:
			if (pc.getQuest().get_step(CQuestSystem.QUEST_SHADOWS) == CQuestSystem.QUEST_END
			|| pc.getInventory().HaveItemByClassId(41122, 1)) {
				SC_ServerMessage.send(pc, 79);
			} else {
				CreatureItemActions.createNewItem(pc, 41122, 1);
			}
			break;

case 41130:
			if (pc.getQuest().get_step(CQuestSystem.QUEST_DESIRE) == CQuestSystem.QUEST_END
			|| pc.getInventory().HaveItemByClassId(41131, 1)) {
				SC_ServerMessage.send(pc, 79);
			} else {
				CreatureItemActions.createNewItem(pc, 41131, 1);
			}
			break;

        }
    }
}
