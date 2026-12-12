package l1j.server.server.model.character.skill;

import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.utils.GameUtils;

/** Recovery resolved on the target's existing creature controller. */
public final class CItemTriggerRecovery {
    private CItemTriggerRecovery() {}

    public static boolean ApplyHp(L1PcInstance target, L1Character attacker, double amount, boolean legacyPumpkin) {
        if (!(amount > 0.0) || !Double.isFinite(amount) || !canRecover(target)) return false;

        final int delta;
        final boolean consumedWaterLife;
        if (legacyPumpkin) {
            consumedWaterLife = target.hasSkillEffect(L1SkillId.WATER_LIFE);
            if (consumedWaterLife) target.killSkillEffectTimer(L1SkillId.WATER_LIFE);
            delta = (int) GameUtils.calcHealing(target, consumedWaterLife ? amount * 2 : amount);
        } else {
            final int base = (int) amount;
            if (base == 0) return false;
            // The same controller sequences skill mutation and armor recovery.
            // A reentrant removal is complete before another proc can read it.
            consumedWaterLife = target.hasSkillEffect(L1SkillId.WATER_LIFE);
            if (consumedWaterLife) target.killSkillEffectTimer(L1SkillId.WATER_LIFE);
            delta = recoveryDelta(target, base, consumedWaterLife);
        }

        final boolean changed = delta != 0 && target.ApplyItemTriggerHp(attacker, delta);
        if (consumedWaterLife) SC_PacketBox.send(target, SC_PacketBox.DEL_ICON);
        return changed;
    }

    public static int ApplyHalphasBlessing(L1PcInstance target, L1Character attacker, int hp, int mp) {
        if (!canRecover(target)) return 0;
        final boolean healHp = hp > 0 && target.getCurrentHp() < target.getMaxHp();
        final boolean waterLife = healHp && target.hasSkillEffect(L1SkillId.WATER_LIFE);
        if (waterLife) target.killSkillEffectTimer(L1SkillId.WATER_LIFE);
        final int hpDelta = healHp ? recoveryDelta(target, hp, waterLife) : 0;
        final int changed = target.ApplyHalphasBlessingRecovery(attacker, hpDelta, mp);
        if (waterLife) SC_PacketBox.send(target, SC_PacketBox.DEL_ICON);
        return changed;
    }

    private static int recoveryDelta(L1PcInstance target, int amount, boolean waterLife) {
        return recoveryDelta(amount, waterLife,
                target.hasSkillEffect(L1SkillId.POLLUTE_WATER),
                target.hasSkillEffect(L1SkillId.PAP_REDUCE_HELL),
                target.hasSkillEffect(L1SkillId.BLACKELDER_DEATH_HELL)
                        || target.hasSkillEffect(L1SkillId.DEATH_HEAL)
                        || target.hasSkillEffect(L1SkillId.DEATH_HEAL_Mob));
    }

    public static boolean ApplyMp(L1PcInstance target, int amount) {
        return amount > 0 && canRecover(target) && target.ApplyItemTriggerMp(amount);
    }

    static int recoveryDelta(int amount, boolean waterLife, boolean polluted, boolean papReduced,
            boolean deathHeal) {
        long healing = amount;
        if (waterLife) healing *= 2L;
        if (polluted) healing /= 2L;
        if (papReduced) healing /= 2L;
        return deathHeal ? -(int) (healing * 3L / 10L) : (int) Math.min(healing, Integer.MAX_VALUE);
    }

    private static boolean canRecover(L1PcInstance target) {
        return target.getCurrentHp() > 0 && !target.isDead() && !target.isLogoutStarted()
                && !target.isGhost() && !target.get_teleport()
                && CCreatureSkillMod.CanGetDamageHP(target)
                && !target.hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER);
    }

}
