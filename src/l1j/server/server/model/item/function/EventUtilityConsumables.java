package l1j.server.server.model.item.function;

import l1j.server.server.shared.GameRandom;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_MITHRIL_POWDER;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_WATER;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_WATER_OF_EVA;
import l1j.server.Config;
import l1j.server.server.datatables.ClanTable;
import l1j.server.server.model.CPledge;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_Board;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;

final class EventUtilityConsumables {
    private static final java.util.logging.Logger LOG =
            java.util.logging.Logger.getLogger(EventUtilityConsumables.class.getName());

    private EventUtilityConsumables() {}

    private static void notifyEvaWater(User pc) {
        try {
            SC_SkillSound.send(pc, pc.getId(), 190);
        } catch (RuntimeException failure) {
            LOG.log(java.util.logging.Level.WARNING, "Eva holy water self sound failed", failure);
        }
        try {
            SC_SkillSound.broadcast(pc, pc.getId(), 190);
        } catch (RuntimeException failure) {
            LOG.log(java.util.logging.Level.WARNING, "Eva holy water broadcast failed", failure);
        }
        try {
            SC_ServerMessage.send(pc, 1140);
        } catch (RuntimeException failure) {
            LOG.log(java.util.logging.Level.WARNING, "Eva holy water notice failed", failure);
        }
    }
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {

		case 810011:
			SC_ChatPacket.sendDirect(pc, pc, "몽환의 섬 입구 크루나에게 물건을 구입할 수 있다.");
			break;

		case 3000048: // 꼬마 요정의 마음
			SC_ChatPacket.sendDirect(pc, pc, "생일 축하 요정에게 '코마'를 한 번 받을 수 있다.");
			break;

		case 40328:// 6단계 마법주사위
			int gfxid = 3204 + GameRandom.nextInt(6);
			SC_SkillSound.send(pc, pc.getId(), gfxid);
			SC_SkillSound.broadcast(pc, pc.getId(), gfxid);
			break;

		case 45450:
		case 45451:
		case 45452:
		case 45453:
			SC_SkillSound.send(pc, pc.getId(), 21129);//21178 편지소리
			pc.sendPackets("기존 자동물약/자동버프는 제거되었습니다. 플레이서포터를 사용하세요.");
			break;

		case 12301:
			SC_SkillSound.send(pc, pc.getId(), 21129);
			//if(pc.getLevel() < 30){
			//	pc.sendPackets("튜토리얼 중에는 사용할 수 없습니다.");
			//	return;}
			SC_NPCTalkReturn.send(pc, pc.getId(), "GMt");

			break;

		case 41354:// 신성한 에바의 물
			if (pc.hasSkillEffect(STATUS_HOLY_WATER) || pc.hasSkillEffect(STATUS_HOLY_MITHRIL_POWDER)) {
				SC_ServerMessage.send(pc, 79); // \f1 아무것도 일어나지 않았습니다.
				return;
			}
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setSkillEffect(STATUS_HOLY_WATER_OF_EVA, 900 * 1000);
				notifyEvaWater(pc);
			});
			break;

        }
    }
}
