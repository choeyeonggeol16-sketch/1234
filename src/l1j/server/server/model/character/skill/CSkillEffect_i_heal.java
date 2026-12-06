package l1j.server.server.model.character.skill;

import l1j.server.server.model.HealFormula;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1NpcInstance;

/** Instant HP healing routed through the existing target-owned HP commit. */
public final class CSkillEffect_i_heal {
    private CSkillEffect_i_heal() {}

    /** Apply positive recovery using the recipient's own HP update. */
    public static void increaseHpDiff(L1Character target, int amount) {
        if (amount > 0) target.healHp(amount);
    }

    public static int calculate(CSkillDB definitions, L1Character caster, L1Character target,
            int skillId, int leverage) {
        if (target.isDead() || target.getCurrentHp() <= 0) return 0;
        long amount = definitions.healing().calculate(caster, skillId, definitions.magicBalance().healingMultiplier());
        if (caster instanceof L1NpcInstance) amount = amount * leverage / 10;
        return Math.clamp(amount, 0, HealFormula.MAX_HEAL);
    }

    /** Signed damage for the skill pipeline. Healing is represented by a negative value. */
    public static int damageDelta(CSkillDB definitions, L1Character caster, L1Character target,
            int skillId, int leverage) {
        int damage = -calculate(definitions, caster, target, skillId, leverage);
        final boolean waterLife = target.hasSkillEffect(L1SkillId.WATER_LIFE);
        final boolean polluted = target.hasSkillEffect(L1SkillId.POLLUTE_WATER);
        final boolean reduced = target.hasSkillEffect(L1SkillId.PAP_REDUCE_HELL);
        final boolean deathHeal = target.hasSkillEffect(L1SkillId.BLACKELDER_DEATH_HELL)
                || target.hasSkillEffect(L1SkillId.DEATH_HEAL)
                || target.hasSkillEffect(L1SkillId.DEATH_HEAL_Mob);

        if (waterLife) damage <<= 1;
        if (polluted) damage >>= 1;
        if (reduced) damage >>= 1;
        if (deathHeal) {
            damage = -damage;
            if (waterLife) damage <<= 1;
            if (polluted) damage >>= 1;
        }
        return damage;
    }
}
