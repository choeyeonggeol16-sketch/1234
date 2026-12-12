package l1j.server.server.model.character.skill;

import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CCompanion;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.item.cooking.CookingEffectHandler;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharStatus;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;
import l1j.server.server.templates.CSkillData;

public final class CSkillStop {
    private static final java.util.logging.Logger NOTICE_LOG =
            java.util.logging.Logger.getLogger(CSkillStop.class.getName());

    private static void noticeFailed(User pc, int skillId, RuntimeException failure) {
        NOTICE_LOG.log(java.util.logging.Level.WARNING,
                "Skill stop notice failed: actor=" + pc.getId() + " skill=" + skillId, failure);
    }

	private CSkillStop() {
	}

	public static void stopSkill(CCreature cha, int skillId) {
		if (cha instanceof CCompanion npc) {
			if (npc.on_buff_stopped(skillId)) {
				return;
			}
		}

		if (cha instanceof User pc) {
			if (CookingEffectHandler.isCookingSkill(skillId)) {
				CookingEffectHandler.onEnd(pc, skillId);
				return;
			}
		}

		CSkillEffectPumpEnd.dispatch(cha, skillId);

		if (cha instanceof User pc) {
			try { sendStopMessage(pc, skillId); }
			catch (RuntimeException failure) { noticeFailed(pc, skillId, failure); }
			try { SC_OwnCharStatus.send(pc); }
			catch (RuntimeException failure) { noticeFailed(pc, skillId, failure); }
		}
	}

	private static void sendStopMessage(User pc, int skillId) {
		if (pc == null) {
			return;
		}

		CSkillData skills = CSkillDB.getInstance().getTemplate(skillId);
		if (skills == null) {
			return;
		}

		int msgId = skills.getSysmsgIdStop();
		if (msgId > 0) {
			SC_ServerMessage.send(pc, msgId);
		}
	}
}