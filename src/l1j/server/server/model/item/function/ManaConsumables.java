// 마나 회복 소모품을 사용하고 회복 메시지와 효과음을 보낸다.
package l1j.server.server.model.item.function;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.shared.GameRandom;

final class ManaConsumables {
    private static final Logger LOG =
            Logger.getLogger(ManaConsumables.class.getName());

    private ManaConsumables() {}

    private static void sendMpNotice(User pc) {
        try {
            SC_ServerMessage.send(pc, 338, "$1084");
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING,
                    "Committed MP restoration; notice failed: " + pc.getId(), failure);
        }
    }

    private static void sendMpSound(User pc) {
        try {
            SC_SkillSound.send(pc, pc.getId(), 190);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING,
                    "Committed MP restoration; sound failed: " + pc.getId(), failure);
        }
    }
    static void use(User pc, CItem itemInstance, int itemId, CItem otherItemInstance) {
        switch (itemId) {
		case 40067:
		case 41414:
			final int restoreMpStrong = 15 + GameRandom.nextInt(30);
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setCurrentMp(pc.getCurrentMp() + restoreMpStrong);
				sendMpSound(pc);
			});
			break;

		case 40066:
		case 41413:
			final int restoreMpSmall = 5 + GameRandom.nextInt(10);
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setCurrentMp(pc.getCurrentMp() + restoreMpSmall);
				sendMpSound(pc);
			});
			break;

		case 500220:
			if (pc.hasSkillEffect(CSkillId.WITCH_MANA_POTION)) {
				int n = pc.getSkillEffectTimeSec(CSkillId.WITCH_MANA_POTION);
				SC_SystemMessage.send(pc, "" + n + "초 후에 사용할 수 있습니다.");
				return;
			}
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setSkillEffect(CSkillId.WITCH_MANA_POTION, 1800 * 1000);
				pc.setCurrentMp(pc.getCurrentMp() + 1000);
				sendMpNotice(pc);
				sendMpSound(pc);
			});
			break;

		case 410002:
			final int restoreMp410002 = 44;
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setCurrentMp(pc.getCurrentMp() + restoreMp410002);
				sendMpNotice(pc);
			});
			break;

		case 40735:
			final int restoreMp40735 = 60;
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setCurrentMp(pc.getCurrentMp() + restoreMp40735);
				sendMpNotice(pc);
			});
			break;

		case 40042:
			final int restoreMp40042 = 50;
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setCurrentMp(pc.getCurrentMp() + restoreMp40042);
				sendMpNotice(pc);
			});
			break;

		case 41404:
			final int restoreMp41404 = (80 + GameRandom.nextInt(21));
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setCurrentMp(pc.getCurrentMp() + restoreMp41404);
				sendMpNotice(pc);
			});
			break;

		case 41412:
			final int restoreMp41412 = (5 + GameRandom.nextInt(16));
			ItemReceiptOperations.UseDurableConsume(pc, itemInstance, () -> {
				pc.setCurrentMp(pc.getCurrentMp() + restoreMp41412);
				sendMpNotice(pc);
			});
			break;

        }
    }
}
