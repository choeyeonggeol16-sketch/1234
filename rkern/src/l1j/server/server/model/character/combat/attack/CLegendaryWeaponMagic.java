package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.GameUtils;

/** On-hit magic for the original Crystal Staff and Hyperion weapon templates. */
public final class CLegendaryWeaponMagic {
    private static final int CRYSTAL_STAFF = 134;
    private static final int HYPERION = 202012;
    private static final int BASE_CHANCE = 5;

    private CLegendaryWeaponMagic() {}

    /** Resolve the secondary magic of a validated normal hit. The caller owns damage commit. */
    public static int rollDamage(L1PcInstance attacker, L1Character target, int weaponId, int enchant) {
        final boolean lightning = weaponId == CRYSTAL_STAFF;
        if (!lightning && weaponId != HYPERION) return 0;
        if (attacker == null || target == null || attacker == target || attacker.isDead()
                || target.isDead() || target.getCurrentHp() <= 0 || !CCreatureSkillMod.CanGetDamageHP(target)
                || target.hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER)) return 0;
        if (target instanceof L1PcInstance pc && (pc.isGhost() || pc.get_teleport())) return 0;
        if (target instanceof L1NpcInstance npc && (npc.isDestroyed()
                || (npc instanceof L1MonsterInstance && (dMoveTo.isReturningHome(npc)
                        || npc.getHiddenStatus() != L1NpcInstance.HIDDEN_STATUS_NONE)))) return 0;

        final int enhancement = Math.max(0, enchant);
        final int intelligence = attacker.GetTotalStatInt();
        final int chance = activationChance(lightning, intelligence, enhancement);
        if (chance < 100 && GameRandom.nextInt(100) >= chance) return 0;
        if (GameUtils.isCounterMagic(target)) return 0;

        final int base = lightning ? GameRandom.next(30, 50) : GameRandom.next(35, 55);
        final double rawDamage = lightning
                ? base + intelligence * GameUtils.MCS_STSSPELL_STATADDER + 2.0 * enhancement
                : base * (attacker.GetStatSp() * GameUtils.MCS_DYCSPELL_SPADDER)
                        + attacker.GetStatMagicBonus() + intelligence * GameUtils.MCS_DYCSPELL_INTADDER;
        final int resistance = !target.IsResistanceActive() ? 0
                : lightning ? target.GetWindResist() : target.GetFireResist();
        final double elementalDamage = GameUtils.getAttrDamage(rawDamage, resistance);
        if (!(elementalDamage > 0.0)) return 0;
        final int damage = GameUtils.getMagicDamage(elementalDamage, target.GetMDefendAndConsumeErase());
        return target instanceof L1PcInstance pc
                ? DamageReductionHelper.applyAllDamageReductions(pc, attacker, false, true, damage)
                : Math.max(0, damage);
    }

    static int activationChance(boolean lightning, int intelligence, int enhancement) {
        // The local INT weighting changes the base. Each enhancement adds one point after it.
        final int statWeight = lightning ? 2 : 1;
        final int weightedBase = BASE_CHANCE + BASE_CHANCE * intelligence * statWeight / 100;
        return (int) Math.min(100L, (long) weightedBase + enhancement);
    }

    public static int effectId(int weaponId) {
        return switch (weaponId) {
            case CRYSTAL_STAFF -> 10405;
            case HYPERION -> 12248;
            default -> 0;
        };
    }
}
