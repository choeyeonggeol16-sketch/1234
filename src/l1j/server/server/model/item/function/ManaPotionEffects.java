// 파란 물약과 지혜의 물약 효과를 적용하고 아이콘을 표시한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.DECAY_POTION;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BLUE_POTION;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_BLUE_POTION2;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_WISDOM_POTION;
import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconGFX;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconWisdomPotion;

final class ManaPotionEffects {
    private static final PotionNotifications NOTICE = new PotionNotifications(ManaPotionEffects.class, "Mana");
    private ManaPotionEffects() {}

	public static void useBluePotion(User pc, int itemId) {
		if (pc.hasSkillEffect(DECAY_POTION)) {
			NOTICE.sendMessage(pc, 698);
			return;
		}
		int time = 0;
		switch (itemId) {
		case 30083:
		case 40015:
		case 40736:
			time = 600;
			break;
		case 140015:
			time = 700;
			break;
		case 41142:
			time = 300;
			break;
		case 210114:
			time = 1800;
			break;
		default:
			return;
		}
		cancelAbsoluteBarrier(pc);
		if (pc.hasSkillEffect(STATUS_BLUE_POTION)) pc.removeSkillEffect(STATUS_BLUE_POTION);
		if (pc.hasSkillEffect(STATUS_BLUE_POTION2)) pc.removeSkillEffect(STATUS_BLUE_POTION2);
		sendBlueIcon(pc, 34, time, true);
		NOTICE.sendSound(pc, pc.getId(), 190);
		NOTICE.broadcastSound(pc, pc.getId(), 190);
		if (itemId == 41142) {
			pc.setSkillEffect(STATUS_BLUE_POTION2, time * 1000);
		} else {
			pc.setSkillEffect(STATUS_BLUE_POTION, time * 1000);
		}
		NOTICE.sendMessage(pc, 1007);
	}

	public static void useWisdomPotion(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) {
			NOTICE.sendMessage(pc, 698);
			return;
		}
		final int time = PotionEffects.GetAbnormalTime(STATUS_WISDOM_POTION, item_id);
		if (time <= 0) return;

		cancelAbsoluteBarrier(pc);
		pc.applySkillModifierFromOwner(STATUS_WISDOM_POTION, 0);
		pc.setSkillEffect(STATUS_WISDOM_POTION, time * 1000);
		sendWisdomIcon(pc, pc.getSkillEffectTimeSec(STATUS_WISDOM_POTION));
		NOTICE.sendSound(pc, pc.getId(), 750);
		NOTICE.broadcastSound(pc, pc.getId(), 750);

	}

    private static void sendBlueIcon(User pc, int icon, int time, boolean flag) {
        try { SC_SkillIconGFX.send(pc, icon, time, flag); }
        catch (RuntimeException e) { NOTICE.noticeFailure("blue icon", e); }
    }
    private static void sendWisdomIcon(User pc, int time) {
        try { SC_SkillIconWisdomPotion.send(pc, time); }
        catch (RuntimeException e) { NOTICE.noticeFailure("wisdom icon", e); }
    }
}
