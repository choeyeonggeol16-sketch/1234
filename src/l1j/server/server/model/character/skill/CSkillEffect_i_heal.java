// 회복 마법과 생명력 흡수 효과의 회복량을 적용한다.
package l1j.server.server.model.character.skill;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.HealFormula;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.User;

public final class CSkillEffect_i_heal {
    private static final Logger LOG = Logger.getLogger(CSkillEffect_i_heal.class.getName());
    private CSkillEffect_i_heal() {}

    public static boolean isHpDrainSkill(int skillId) {
        return skillId == CSkillId.CHILL_TOUCH || skillId == CSkillId.VAMPIRIC_TOUCH;
    }

    public static long drainLifeOf(CCreature caster) {
        final long life = User.focusWaveLifeOf(caster);
        return caster instanceof User pc
                ? ((long) pc.getSessionStamp() << 32) | (life & 0xFFFFFFFFL) : life;
    }

    public static void creditSpellDrain(CCreature caster, CCreature victim,
            int spellDamage, int appliedHpLoss, long expectedLife) {
        final int amount = Math.min(spellDamage, appliedHpLoss) / 2;
        if (amount <= 0 || caster == victim || !canReceiveDrain(caster, expectedLife)) return;
        try {
            if (caster instanceof User pc) {
                pc.getCreatureController().OnSpellHpRecovery(pc, victim, amount, expectedLife);
            } else {
                applySpellHpRecovery(caster, amount, expectedLife);
            }
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Spell HP drain recovery failed: caster=" + caster.getId(), failure);
        }
    }

    public static void applySpellHpRecovery(CCreature caster, int amount, long expectedLife) {
        if (amount <= 0 || !canReceiveDrain(caster, expectedLife)) return;
        caster.healHp(amount);
    }

    private static boolean canReceiveDrain(CCreature caster, long expectedLife) {
        if (caster == null || caster.isDead() || caster.getCurrentHp() <= 0
                || drainLifeOf(caster) != expectedLife
                || CWorld.getInstance().findObject(caster.getId()) != caster) return false;
        if (caster instanceof User pc) return !pc.isLogoutStarted() && !pc.isGhost();
        return !(caster instanceof CNPC npc) || !npc.isDestroyed();
    }

    public static int calculate(CSkillDB definitions, CCreature caster, CCreature target,
            int skillId, int leverage) {
        if (target.isDead() || target.getCurrentHp() <= 0) return 0;
        long amount = definitions.healing().calculate(caster, skillId, definitions.magicBalance().healingMultiplier());
        if (caster instanceof CNPC) amount = amount * leverage / 10;
        return Math.clamp(amount, 0, HealFormula.MAX_HEAL);
    }

    public static int damageDelta(CSkillDB definitions, CCreature caster, CCreature target,
            int skillId, int leverage) {
        int damage = -calculate(definitions, caster, target, skillId, leverage);
        final boolean waterLife = target.hasSkillEffect(CSkillId.WATER_LIFE);
        final boolean polluted = target.hasSkillEffect(CSkillId.POLLUTE_WATER);
        final boolean reduced = target.hasSkillEffect(CSkillId.PAP_REDUCE_HELL);
        final boolean deathHeal = target.hasSkillEffect(CSkillId.BLACKELDER_DEATH_HELL)
                || target.hasSkillEffect(CSkillId.DEATH_HEAL)
                || target.hasSkillEffect(CSkillId.DEATH_HEAL_Mob);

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
