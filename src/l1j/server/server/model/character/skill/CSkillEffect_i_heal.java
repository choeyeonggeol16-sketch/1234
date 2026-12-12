package l1j.server.server.model.character.skill;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.HealFormula;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1NpcInstance;

/** Instant HP healing routed through the existing target-owned HP commit. */
public final class CSkillEffect_i_heal {
    private static final Logger LOG = Logger.getLogger(CSkillEffect_i_heal.class.getName());
    private CSkillEffect_i_heal() {}

    public static boolean isHpDrainSkill(int skillId) {
        return skillId == L1SkillId.CHILL_TOUCH || skillId == L1SkillId.VAMPIRIC_TOUCH;
    }

    /** Session/life identity for a recovery that can cross a controller boundary. */
    public static long drainLifeOf(L1Character caster) {
        final long life = L1PcInstance.focusWaveLifeOf(caster);
        return caster instanceof L1PcInstance pc
                ? ((long) pc.getSessionStamp() << 32) | (life & 0xFFFFFFFFL) : life;
    }

    /** Preserve the old 50% rule, capped by the actual HP debit and the spell's own damage. */
    public static void creditSpellDrain(L1Character caster, L1Character victim,
            int spellDamage, int appliedHpLoss, long expectedLife) {
        final int amount = Math.min(spellDamage, appliedHpLoss) / 2;
        if (amount <= 0 || caster == victim || !canReceiveDrain(caster, expectedLife)) return;
        try {
            if (caster instanceof L1PcInstance pc) {
                // Return through the existing caster controller; it rechecks life
                // and session before committing the recovery, including overflow.
                pc.getCreatureController().OnSpellHpRecovery(pc, victim, amount, expectedLife);
            } else {
                applySpellHpRecovery(caster, amount, expectedLife);
            }
        } catch (RuntimeException failure) {
            // A notification failure must not interrupt the victim's death settlement.
            LOG.log(Level.WARNING, "Spell HP drain recovery failed: caster=" + caster.getId(), failure);
        }
    }

    public static void applySpellHpRecovery(L1Character caster, int amount, long expectedLife) {
        if (amount <= 0 || !canReceiveDrain(caster, expectedLife)) return;
        // Existing atomic HP update clamps max HP and cannot resurrect zero HP.
        // Preserve the old drain behavior; do not apply ordinary heal multipliers.
        caster.healHp(amount);
    }

    private static boolean canReceiveDrain(L1Character caster, long expectedLife) {
        if (caster == null || caster.isDead() || caster.getCurrentHp() <= 0
                || drainLifeOf(caster) != expectedLife
                || CWorld.getInstance().findObject(caster.getId()) != caster) return false;
        if (caster instanceof L1PcInstance pc) return !pc.isLogoutStarted() && !pc.isGhost();
        return !(caster instanceof L1NpcInstance npc) || !npc.isDestroyed();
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
