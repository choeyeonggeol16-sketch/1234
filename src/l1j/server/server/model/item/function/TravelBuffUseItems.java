// 야히와 발록 군사 버프 주문서의 사용 조건과 효과를 처리한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_CURSE_BARLOG;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CURSE_YAHEE;
import static l1j.server.server.model.item.function.TravelUseTables.AUTO_BUFF_BOW;
import static l1j.server.server.model.item.function.TravelUseTables.AUTO_BUFF_MELEE;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.network.core.sc.packet.SC_ChatPacket;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

final class TravelBuffUseItems {
    private TravelBuffUseItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        int[] loc = null;
        switch (itemId) {
		case 731: {
			if (pc.hasSkillEffect(CSkillId.TOGO_BUFF)) {
				SC_ServerMessage.send(pc, 79);
				return;
			}
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				CSkillInfo.pumpStartFromOwner(pc, CSkillId.TOGO_BUFF, CSkillInfo.TOGO_BUFF_SECONDS);
				SC_SkillSound.send(pc, pc.getId(), 7470);
				SC_SkillSound.broadcast(pc, pc.getId(), 7470);
			});
		}
		break;

		case 3000397: {
			if (pc.hasSkillEffect(STATUS_CURSE_YAHEE)) {
				SC_ServerMessage.send(pc, 79);
				return;
			}
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setSkillEffect(STATUS_CURSE_BARLOG, 1020 * 1000);
				SC_PacketBox.send(pc, SC_PacketBox.ICON_AURA, 1, 1020);
				SC_SkillSound.send(pc, pc.getId(), 750);
				SC_SkillSound.broadcast(pc, pc.getId(), 750);
				SC_ServerMessage.send(pc, 1127);
			});
		}
		break;

		case 3000398: {
			if (pc.hasSkillEffect(STATUS_CURSE_BARLOG)) {
				SC_ServerMessage.send(pc, 79);
				return;
			}
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setSkillEffect(STATUS_CURSE_YAHEE, 1020 * 1000);
				SC_PacketBox.send(pc, SC_PacketBox.ICON_AURA, 2, 1020);
				SC_SkillSound.send(pc, pc.getId(), 750);
				SC_SkillSound.broadcast(pc, pc.getId(), 750);
				SC_ServerMessage.send(pc, 1127);
			});
		}
		break;

		case 650009: {
			if (Config.STANDBY_SERVER) {
				SC_ChatPacket.sendDirect(pc, pc, "오픈대기시간동안은 사용할 수 없습니다.");
				return;
			}
			if (pc.getWeapon() == null) {
				SC_ChatPacket.sendDirect(pc, pc, "무기를 착용하고 사용가능합니다.");
				return;
			}
			final boolean bow = pc.getWeapon().getItem().getType1() == 20;
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
                final int[] skills = bow ? AUTO_BUFF_BOW : AUTO_BUFF_MELEE;
				pc.setBuffnoch(1);
				for (int skill : skills) {
					CSkillUse.cast(pc, skill, pc.getId(), pc.getX(), pc.getY(), null, 0,
							CSkillUse.TYPE_GMBUFF);
				}
				SC_SkillSound.send(pc, pc.getId(), 830);
				pc.curePoison();
			});
			break;
		}

		case 3000128: {
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () ->
				CSkillUse.cast(pc, CSkillId.메티스축복주문서, pc.getId(), pc.getX(), pc.getY(), null, 0,
					CSkillUse.TYPE_GMBUFF));
		}
		break;

		case 4100040:
		case 60208:
		case 60209:
		case 60210:
			IceBuffItem.use(pc, itemInstance);
			break;

        }
    }
}
