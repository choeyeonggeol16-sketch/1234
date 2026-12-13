// 이벤트 소모품의 효과를 적용하고 사용 안내를 보낸다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_MITHRIL_POWDER;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_WATER;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_HOLY_WATER_OF_EVA;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.shared.GameRandom;

final class EventUtilityConsumables {
    private static final Logger LOG =
            Logger.getLogger(EventUtilityConsumables.class.getName());

    private EventUtilityConsumables() {}

    private static void notifyEvaWater(User pc) {
        try {
            SC_SkillSound.send(pc, pc.getId(), 190);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Eva holy water self sound failed", failure);
        }
        try {
            SC_SkillSound.broadcast(pc, pc.getId(), 190);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Eva holy water broadcast failed", failure);
        }
        try {
            SC_ServerMessage.send(pc, 1140);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Eva holy water notice failed", failure);
        }
    }
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {

		case 810011:
			SC_ChatPacket.sendDirect(pc, pc, "몽환의 섬 입구 크루나에게 물건을 구입할 수 있다.");
			break;

		case 3000048:
			SC_ChatPacket.sendDirect(pc, pc, "생일 축하 요정에게 '코마'를 한 번 받을 수 있다.");
			break;

		case 40328:
			int gfxid = 3204 + GameRandom.nextInt(6);
			SC_SkillSound.send(pc, pc.getId(), gfxid);
			SC_SkillSound.broadcast(pc, pc.getId(), gfxid);
			break;

		case 45450:
		case 45451:
		case 45452:
		case 45453:
			SC_SkillSound.send(pc, pc.getId(), 21129);
			pc.sendPackets("기존 자동물약/자동버프는 제거되었습니다. 플레이서포터를 사용하세요.");
			break;

		case 12301:
			SC_SkillSound.send(pc, pc.getId(), 21129);
			SC_NPCTalkReturn.send(pc, pc.getId(), "GMt");

			break;

		case 41354:
			if (pc.hasSkillEffect(STATUS_HOLY_WATER) || pc.hasSkillEffect(STATUS_HOLY_MITHRIL_POWDER)) {
				SC_ServerMessage.send(pc, 79);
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
