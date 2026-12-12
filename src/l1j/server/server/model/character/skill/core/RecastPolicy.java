package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;

public enum RecastPolicy {

    INSTANCE;

    /**
     * 이미 걸려 있는 동일 스킬의 재시전 처리.
     * @return true면 효과 시간만 갱신하고
     *         이번 타겟의 이후 계산을 건너뛴다.
     */
    public boolean refreshAndSkipFurther(final CSkillUse su, final CCreature target) {

        if (su == null || target == null) {
            return false;
        }

        final int skillId =  su.hdSkillId();
        // Re-read the authoritative clan timer on the recipient owner.
        if (target instanceof User && skillId >= CSkillId.CLAN_BUFF1 && skillId <= CSkillId.CLAN_BUFF4) return false;
        if ((skillId == CSkillId.ICE_LANCE || skillId == CSkillId.NPC_MURYAN_HOLD)
                && target.hasSkillEffect(skillId)) {
            return true;
        }
        if ((skillId == CSkillId.ARMOR_BRAKE && su.hdUser() instanceof User)
                || SkillUseHelper.isRecastSkipRefresh(skillId)) {
            return false;
        }

        /*
         * 기존 효과가 있어도 일반 refresh 처리하지 않는 예외.
         */
        if (SkillUseHelper.isRecastException(skillId)) {
            return false;
        }

        /*
         * 기존 동일 효과가 없다면 신규 적용 경로.
         */
        if (!target.hasSkillEffect(skillId)) {
            return false;
        }

        /*
         * 이미 걸린 동일 효과의 duration refresh.
         */
        su.exAddMagicList(target, true);

        return skillId != CSkillId.SHAPE_CHANGE;
    }
}
