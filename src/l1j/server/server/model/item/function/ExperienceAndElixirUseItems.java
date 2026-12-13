// 레벨 조건에 따라 경험치 물약과 엘릭서 사용을 처리한다.
package l1j.server.server.model.item.function;

import l1j.server.Config;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

final class ExperienceAndElixirUseItems {
    private ExperienceAndElixirUseItems() {}
    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        int[] loc = null;
        switch (itemId) {
		case 700000: {
			final int level = pc.getLevel();
			if (level > Config.ExpPo2) {
				pc.sendPackets("" + Config.ExpPo2 + "레벨 이하만 사용이 가능합니다.");
				return;
			}
			final int expReward;
			if (level >= 1 && level <= 48) expReward = 326144;
			else if (level <= 64) expReward = 2609152;
			else if (level <= 69) expReward = 1304576;
			else if (level <= 74) expReward = 652288;
			else if (level <= 78) expReward = 326144;
			else if (level == 79) expReward = 163072;
			else if (level <= 81) expReward = 81536;
			else if (level <= 83) expReward = 40768;
			else if (level <= 85) expReward = 20384;
			else if (level == 86) expReward = 10192;
			else if (level == 87) expReward = 5096;
			else if (level == 88) expReward = 2048;
			else if (level == 89) expReward = 1024;
			else expReward = 512;
			ExperiencePotionTransactions.useFixedExpPotion(pc, itemInstance, expReward);
			break;
		}

		case 4100074:
			if (pc.getLevel() > Config.ExpPo) {
				pc.sendPackets("" + Config.ExpPo + "레벨 이하만 사용이 가능합니다.");
				return;
			}
			ExperiencePotionTransactions.useFixedExpPotion(pc, itemInstance, 360650);
			break;

		case 4100075:
			if (pc.getLevel() < Config.ExpPo1) {
				pc.sendPackets("" + Config.ExpPo1 + "레벨 이상만 사용이 가능합니다.");
				return;
			}
			ExperiencePotionTransactions.useFixedExpPotion(pc, itemInstance, 360650);
			break;

		case 40033:
		case 40034:
		case 40035:
		case 40036:
		case 40037:
		case 40038:
			ElixirStatTransactions.UseElixirAtomic(pc, itemInstance);
			break;

        }
    }
}
