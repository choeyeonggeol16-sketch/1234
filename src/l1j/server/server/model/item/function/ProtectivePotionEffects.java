// 에바의 축복 등 물약의 사용 조건과 지속 효과를 처리한다.
package l1j.server.server.model.item.function;

import static l1j.server.server.model.character.skill.CSkillId.CURSE_BLIND;
import static l1j.server.server.model.character.skill.CSkillId.DARKNESS;
import static l1j.server.server.model.character.skill.CSkillId.DECAY_POTION;
import static l1j.server.server.model.character.skill.CSkillId.LINDBIOR_SPIRIT_EFFECT;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_FLOATING_EYE;
import static l1j.server.server.model.character.skill.CSkillId.STATUS_UNDERWATER_BREATH;
import static l1j.server.server.model.item.function.CreatureItemActions.cancelAbsoluteBarrier;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.network.core.sc.packet.SC_CurseBlind;
import l1j.server.server.model.network.core.sc.packet.SC_SkillIconBlessOfEva;

final class ProtectivePotionEffects {
    private static final PotionNotifications NOTICE = new PotionNotifications(ProtectivePotionEffects.class, "Protection");
    private ProtectivePotionEffects() {}

	private static int breathDuration(int itemId, int remaining) {
		final int time = PotionEffects.GetAbnormalTime(STATUS_UNDERWATER_BREATH, itemId);
		if (time <= 0 || itemId == 210115) return time;
		return Math.min(3600, Math.max(0, remaining) + time);
	}

	static boolean canUseBreath(User pc, int itemId) {
		final int remaining = pc.getSkillEffectTimeSec(STATUS_UNDERWATER_BREATH);
		final int time = breathDuration(itemId, remaining);
		return time > 0 && (time > remaining || pc.hasSkillEffect(CSkillId.ABSOLUTE_BARRIER));
	}

	public static void useBlessOfEva(User pc, int item_id) {
		if (pc.hasSkillEffect(71) == true) {
			NOTICE.sendMessage(pc, 698);
			return;
		}

		final int time = breathDuration(item_id, pc.getSkillEffectTimeSec(STATUS_UNDERWATER_BREATH));
		if (time <= 0) return;
		cancelAbsoluteBarrier(pc);
		pc.setSkillEffect(STATUS_UNDERWATER_BREATH, time * 1000);
		final int remaining = pc.getSkillEffectTimeSec(STATUS_UNDERWATER_BREATH);
		sendBreathIcon(pc, pc.getId(), pc.getEquipment().evaIconDuration(remaining));
		NOTICE.sendSound(pc, pc.getId(), 190);
		NOTICE.broadcastSound(pc, pc.getId(), 190);
	}

	public static void useBlindPotion(User pc) {
		if (pc.hasSkillEffect(DECAY_POTION)) {
			NOTICE.sendMessage(pc, 698);
			return;
		}

		cancelAbsoluteBarrier(pc);
		boolean before_floatingEye = pc.isFloatingEye();
		int time = 480;
		if (pc.hasSkillEffect(CURSE_BLIND)) {
			pc.killSkillEffectTimer(CURSE_BLIND);
		} else if (pc.hasSkillEffect(DARKNESS)) {
			pc.killSkillEffectTimer(DARKNESS);
		} else if (pc.hasSkillEffect(LINDBIOR_SPIRIT_EFFECT)) {
			pc.killSkillEffectTimer(LINDBIOR_SPIRIT_EFFECT);
		}
		if (pc.hasSkillEffect(STATUS_FLOATING_EYE)) {
			sendBlind(pc, 2);
		} else {
			sendBlind(pc, 1);
		}
		pc.setSkillEffect(CURSE_BLIND, time * 1000);
		if (!before_floatingEye && pc.hasSkillEffect(CSkillId.STATUS_FLOATING_EYE)) {
			try {
                pc.showFloatingEyeToInvis();
            } catch (RuntimeException failure) {
                NOTICE.noticeFailure("floating-eye reveal", failure);
            }
		}
	}

    private static void sendBreathIcon(User pc, int id, int time) {
        try { SC_SkillIconBlessOfEva.send(pc, id, time); }
        catch (RuntimeException e) { NOTICE.noticeFailure("breath icon", e); }
    }
    private static void sendBlind(User pc, int mode) {
        try { SC_CurseBlind.send(pc, mode); }
        catch (RuntimeException e) { NOTICE.noticeFailure("blind", e); }
    }
}
