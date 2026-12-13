// 스킬을 다시 시전할 때 지속 시간 갱신과 중복 적용 여부를 결정한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;

public enum RecastPolicy {

    INSTANCE;

    public boolean refreshAndSkipFurther(final CSkillUse su, final CCreature target) {

        if (su == null || target == null) {
            return false;
        }

        final int skillId =  su.hdSkillId();
        if (target instanceof User && skillId >= CSkillId.CLAN_BUFF1 && skillId <= CSkillId.CLAN_BUFF4) return false;
        if ((skillId == CSkillId.ICE_LANCE || skillId == CSkillId.NPC_MURYAN_HOLD)
                && target.hasSkillEffect(skillId)) {
            return true;
        }
        if ((skillId == CSkillId.ARMOR_BRAKE && su.hdUser() instanceof User)
                || SkillUseHelper.isRecastSkipRefresh(skillId)) {
            return false;
        }

        if (SkillUseHelper.isRecastException(skillId)) {
            return false;
        }

        if (!target.hasSkillEffect(skillId)) {
            return false;
        }

        su.exAddMagicList(target, true);

        return skillId != CSkillId.SHAPE_CHANGE;
    }
}
