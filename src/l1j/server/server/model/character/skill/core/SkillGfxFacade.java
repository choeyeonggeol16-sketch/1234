// 시전 상황에 맞는 스킬 연출을 전송한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.helper.SkillGfxHelper;

public enum SkillGfxFacade {
    INSTANCE;

    public void send(CSkillUse su, boolean isSkillAction) {
        if (su == null) {
            return;
        }

        final int targetCount = su.exTargetCount();
        final CCreature[] targets = su.exTargetBackingArray();

        SkillGfxHelper.sendGrfx(
                isSkillAction,
                su.exSkill(),
                su.hdSkillId(),
                su.hdUser(),
                su.hdPlayer(),
                su.hdTarget(),
                targetCount,
                targets,
                su.exTargetX(),
                su.exTargetY(),
                su.hdGetBuffIconDuration(),
                su.exSkillTimeSec(),
                su.hdCalcType(),
                su.exFailReason());
    }
}
