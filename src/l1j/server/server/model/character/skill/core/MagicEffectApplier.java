package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.MovementSpeedEffects;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.skill.helper.SkillIconHelper;

public enum MagicEffectApplier {
	INSTANCE;

	public void applySkillEffect(CSkillUse su, CCreature cha, boolean repetition) {
		if (su == null || cha == null || su.exSkill() == null) return;
		final int skillId = su.hdSkillId();
		// The clan stance owner validates the live slot and installs its remaining
		// time. A stale cast duration must never overwrite or revive that timer.
		if (cha instanceof User && skillId >= CSkillId.CLAN_BUFF1 && skillId <= CSkillId.CLAN_BUFF4) return;
		if (!repetition) {
			if (!MovementSpeedEffects.appliedOnCast(cha, skillId)) return;
			// For NPCs these handlers admit their own restriction with the selected duration.
			if (cha instanceof CNPC && CCreatureSkillMod.IsNpcDedicatedControl(skillId)) return;
		}

		final int durationMs = DurationResolver.INSTANCE.resolveDurationMs(su);
		if (durationMs <= 0) return;

		if (shouldSkipAddMagicList(skillId)) return;

		if (skillId == CSkillId.MOB_COCA  && cha.hasSkillEffect(CSkillId.MOB_COCA))  return;
		if (skillId == CSkillId.MOB_BASILL && cha.hasSkillEffect(CSkillId.MOB_BASILL)) return;

		cha.setSkillEffect(skillId, durationMs);

		if (repetition && (cha instanceof User)) {
			sendIcon(su, (User) cha);
		}
	}

	private void sendIcon(CSkillUse su, User pc) {
		if (su == null || pc == null || su.exSkill() == null) return;
		final int sec = su.exBuffIconDurationSec();
		SkillIconHelper.sendIcon(pc, su.hdSkillId(), Math.max(sec, 0));
	}

	private boolean shouldSkipAddMagicList(int skillId) {
		if (skillId == CSkillId.CURSE_POISON || skillId == CSkillId.TOMAHAWK) return true;
		if (skillId == CSkillId.CURSE_PARALYZE || skillId == CSkillId.CURSE_PARALYZE2) return true;
		switch (skillId) {
		case CSkillId.CUBE_AVATAR:
		case CSkillId.CUBE_OGRE:
		case CSkillId.CUBE_GOLEM:
		case CSkillId.CUBE_RICH:
		case CSkillId.IMPACT:
		case CSkillId.HOLY_WEAPON:
		case CSkillId.ENCHANT_WEAPON:
		case CSkillId.BLESS_WEAPON:
			return true;
		}
		return false;
	}
}
