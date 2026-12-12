package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.STATUS_CURSE_BARLOG;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_CURSE_YAHEE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FREEZE;
import static l1j.server.server.model.item.function.TravelUseTables.*;

import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.connection.CUserSocket;

/** Dedicated item-use handler extracted from a mixed domain. */
final class ShopTeleportAmuletUse {
    private ShopTeleportAmuletUse() {}

    static void use(CUserSocket client, User pc, CItem itemInstance, int itemId) {
        int[] loc = null;
        switch (itemId) {
		case 748: // 잡화상점 이동부적
			pc.TeleportToLocation(33453, 32820, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;

		case 749: // 장비상점 이동부적
			pc.TeleportToLocation(33435, 32754, 4, pc.getHeading(), 169, true, pc.getAutoHunt());
			break;


        }
    }
}
