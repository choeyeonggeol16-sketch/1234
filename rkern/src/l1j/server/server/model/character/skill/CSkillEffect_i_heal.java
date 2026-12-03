package l1j.server.server.model.character.skill;

import l1j.server.server.model.HealFormula;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1NpcInstance;

/** Instant HP healing routed through the existing target-owned HP commit. */
public final class CSkillEffect_i_heal {
    private CSkillEffect_i_heal() {}

    public static int calculate(CSkillDB definitions, L1Character caster, L1Character target,
            int skillId, int leverage) {
        if (target.isDead() || target.getCurrentHp() <= 0) return 0;
        long amount = definitions.healing().calculate(caster, skillId, definitions.magicBalance().healingMultiplier());
        if (caster instanceof L1NpcInstance) amount = amount * leverage / 10;
        return Math.clamp(amount, 0, HealFormula.MAX_HEAL);
    }
}
