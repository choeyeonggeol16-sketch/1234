package l1j.server.server.model.character.combat.mortalbody;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.network.core.sc.packet.SC_EffectLocation;
import l1j.server.server.shared.GameRandom;

/** src22 MortalBodyProcEngine rules without per-hit Callback allocation. */
public final class MortalBodyProcEngine {
    private static final int EFFECT = 6519;
    private static final int MIN_DAMAGE = 40;

    private MortalBodyProcEngine() {}

    public static boolean tryProc(CCreature defender, int chance) {
        if (defender == null || defender.isDead()
                || !defender.hasSkillEffect(CSkillId.MORTAL_BODY)
                || SkillUseHelper.isSkillBlock(defender)) return false;
        return chance >= 100 || (chance > 0
                && GameRandom.nextInt(100) < chance);
    }

    /** src22: -(victim AC / 2), minimum 40, attacker immunity reduction. */
    public static int calcReflectDamage(CCreature attacker, CCreature defender) {
        if (attacker == null || defender == null) return 0;
        int damage = -(defender.getAc() / 2);
        if (damage < MIN_DAMAGE) damage = MIN_DAMAGE;
        if (attacker instanceof User pc) {
            final double reduction = pc.getImmuneReduction();
            if (reduction > 0) damage -= (int) Math.round(damage * reduction);
        }
        return Math.max(0, damage);
    }

    /** Magic damage is not cancelled by Mortal Body; only retaliation is applied. */
    public static boolean onMagicDamage(CCreature attacker, CCreature defender, int chance) {
        if (attacker == null || defender == null || attacker == defender || !tryProc(defender, chance))
            return false;
        final int x = attacker.getX(), y = attacker.getY();
        SC_EffectLocation.sendAndBroadcast(attacker, x, y, EFFECT);
        final int damage = calcReflectDamage(attacker, defender);
        if (damage > 0) attacker.receiveDamageWithMotion(defender, damage);
        return true;
    }
}
