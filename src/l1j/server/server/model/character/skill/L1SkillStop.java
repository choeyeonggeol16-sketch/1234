package l1j.server.server.model.character.skill;

import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.item.cooking.CookingEffectHandler;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.templates.L1Skills;

public final class L1SkillStop {
    private static final java.util.logging.Logger NOTICE_LOG =
            java.util.logging.Logger.getLogger(L1SkillStop.class.getName());

    private static void noticeFailed(L1PcInstance pc, int skillId, RuntimeException failure) {
        NOTICE_LOG.log(java.util.logging.Level.WARNING,
                "Skill stop notice failed: actor=" + pc.getId() + " skill=" + skillId, failure);
    }

	private L1SkillStop() {
	}

	public static void stopSkill(L1Character cha, int skillId) {
		if (cha instanceof L1CompanionInstance npc) {
			if (npc.on_buff_stopped(skillId)) {
				return;
			}
		}

		if (cha instanceof L1PcInstance pc) {
			if (CookingEffectHandler.isCookingSkill(skillId)) {
				CookingEffectHandler.onEnd(pc, skillId);
				return;
			}
		}

		CSkillEffectPumpEnd.dispatch(cha, skillId);

		if (cha instanceof L1PcInstance pc) {
			try { sendStopMessage(pc, skillId); }
			catch (RuntimeException failure) { noticeFailed(pc, skillId, failure); }
			try { SC_OwnCharStatus.send(pc); }
			catch (RuntimeException failure) { noticeFailed(pc, skillId, failure); }
		}
	}

	private static void sendStopMessage(L1PcInstance pc, int skillId) {
		if (pc == null) {
			return;
		}

		L1Skills skills = CSkillDB.getInstance().getTemplate(skillId);
		if (skills == null) {
			return;
		}

		int msgId = skills.getSysmsgIdStop();
		if (msgId > 0) {
			SC_ServerMessage.send(pc, msgId);
		}
	}
}