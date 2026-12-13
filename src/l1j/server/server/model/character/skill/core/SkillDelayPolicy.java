// 시전 후 다음 스킬까지 필요한 대기 시간을 적용한다.
package l1j.server.server.model.character.skill.core;

import l1j.server.Config;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.animation.CSpriteTiming;
import l1j.server.server.model.character.animation.EActionCodes;
import l1j.server.server.model.character.animation.loader.CSpriteTimingTable;
import l1j.server.server.model.character.skill.CSkillUse;
import l1j.server.server.templates.CSkillData;

public enum SkillDelayPolicy {
    INSTANCE;

    public void applyAfterCast(CSkillUse su) {
        if (su == null || su.exSkill() == null) return;

        final User pc = su.hdPlayer();
        if (pc == null) return;

        final int gateMs = calcGateMs(pc, su.exSkill());

        pc.setNextSkillDelay(gateMs);

    }

    private static final long SPELL_MIN_GATE_MS = 100L;

    public static int calcGateMs(
            User pc,
            CSkillData skill) {

        if (pc == null || skill == null) {
            return (int) SPELL_MIN_GATE_MS;
        }

        CSpriteTiming spr = pc.getCurrentSprite();
        if (spr == null) {
            spr = CSpriteTimingTable.getInstance().get(pc.getCurrentSpriteId());
        }
        if (spr == null) {
            return (int) SPELL_MIN_GATE_MS;
        }

        final int skillId = skill.getSkillId();

        final EActionCodes action;

        if ("attack".equals(skill.getTarget())
                && skillId != 18) {

            action = EActionCodes.spell_dir;

        } else {

            action = EActionCodes.spell_nodir;
        }

        long interval;
        try {
            interval = (long) spr.getInterval(pc, action);
        } catch (Throwable t) {
            interval = SPELL_MIN_GATE_MS;
        }

        if (interval < 0) {
            interval = 0;
        }

        long gate =
                interval - Config.SPELL_NETWORK_TOLERANCE;

        if (gate < SPELL_MIN_GATE_MS) {
            gate = SPELL_MIN_GATE_MS;
        }

        if (gate > Integer.MAX_VALUE) {
            gate = Integer.MAX_VALUE;
        }

        return (int) gate;
    }
}
