package l1j.server.server.model.item.function;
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

final class TemporaryEffectConsumables {
    private TemporaryEffectConsumables() {}
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 1000010:
			SC_SystemMessage.send(pc, "현재 사용할 수 없는 아이템입니다.");
			break;

		case 1000110:
			SC_SystemMessage.send(pc, "현재 사용할 수 없는 아이템입니다.");
			break;

		case 1000120:
			SC_SystemMessage.send(pc, "현재 사용할 수 없는 아이템입니다.");
			break;

		case 40493:
			GuardianFluteTransactions.useGuardianFlute(pc, itemInstance);
			break;

		case 41019:// 라스타바드 역사서 1권
			pc.TeleportToLocation(32597, 32909, 400, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

		case 41027:// 완성한 라스타바드의 역사서
			//pc.sendPackets(new S_UserCommands7(1));
			pc.TeleportToLocation(32745, 32791, 536, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

        }
    }
}
