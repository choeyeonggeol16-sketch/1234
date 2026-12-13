// 스킬의 실제 지속 시간을 밀리초 단위로 계산한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.server.datatables.MonsterParalyzeDelay;
import l1j.server.server.datatables.MonsterParalyzeDelay.MonsterParalyze;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;

public enum DurationResolver {
    INSTANCE;

    public int resolveDurationMs(CSkillUse su) {
        if (su == null || su.exSkill() == null) return 0;

        int d;
        if (su.exSkillTimeSec() == 0) {
            int sec = su.exSkill().getBuffDuration();
            d = sec * 1000;

            if (sec == 0) {
                if (su.hdSkillId() == CSkillId.INVISIBILITY) {
                    try {
                        if (su.hdTarget() != null) su.hdTarget().setSkillEffect(CSkillId.INVISIBILITY, 0);
                    } catch (Throwable ignore) {}
                }
                return 0;
            }
        } else {
            d = su.exSkillTimeSec() * 1000;
        }

        if (SkillUseHelper.isShockStunDurationSkill(su.hdSkillId())) {
            d = su.exShockStunDurationMs();
        }
        if (su.hdSkillId() == CSkillId.EARTH_BIND) {
            d = su.exEarthBindDurationMs();
        }

        if (MonsterParalyzeDelay.getInstance().contains_paralyze(su.hdSkillId())) {
            MonsterParalyze par = MonsterParalyzeDelay.getInstance().get_paralyze(su.hdSkillId());
            if (par != null) {
                return par.paralyze_delay + par.paralyze_millis;
            }
        }

        return d;
    }
}
