// 경험치 물약 사용 시 상태와 지역 제한을 확인하고 효과를 적용한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.EXP_POTION;
import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;

final class ExperiencePotionEffects {
    private ExperiencePotionEffects() {}

	public static void UseExpPotion1(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) {
			SC_ServerMessage.send(pc, 698, "");
			return;
		}
		cancelAbsoluteBarrier(pc);

		int time = 1800;

		pc.setSkillEffect(CSkillId.EXP_BUFF, time * 1000);
		long s = SC_SkillSound.pack(pc.getId(), 10049);
		SC_SkillSound.sendPacked(pc, s);
		SC_SkillSound.broadcastPacked(pc, s);
		long hasad = pc.getAccount().getBlessOfAin();
		if (hasad < 10000) {
			SC_InventoryIcon.iconNewUnLimit(pc, CSkillId.EXP_BUFF + 1, 5087, true);
		} else{
			SC_InventoryIcon.icoNew(pc, CSkillId.EXP_BUFF, 5087, time, true);
		}
		SC_ServerMessage.send(pc, 5087);
	}

	public static void UseExpPotion(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) {
			SC_ServerMessage.send(pc, 698, "");
			return;
		}
		cancelAbsoluteBarrier(pc);

		if (item_id != 210094 && item_id != 30105 && item_id != 3000456)
			return;
		int time = 1800;

		pc.setSkillEffect(CSkillId.EXP_POTION, time * 1000);
		long s = SC_SkillSound.pack(pc.getId(), 11308);
		SC_SkillSound.sendPacked(pc, s);
		SC_SkillSound.broadcastPacked(pc, s);
		if (AreaBasedRule.isRawSafetyTile(pc))
			SC_InventoryIcon.iconNewUnLimit(pc, EXP_POTION + 1, 4973, true);
		else
			SC_InventoryIcon.icoNew(pc, EXP_POTION, 4973, time, true);
		SC_ServerMessage.send(pc, 1313);
	}
}
