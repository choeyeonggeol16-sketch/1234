package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;
import l1j.server.server.utils.GameUtils;

/** Rolls recovery for heal-only weapons and credits HP after the victim's damage commits. */
final class CWeaponHpDrain {
    private CWeaponHpDrain() {}

    static int rollRecovery(L1PcInstance attacker, L1Character target, Definition definition, int effectiveMr) {
        final int minimum = definition.drainMinimum();
        final int maximum = definition.drainMaximum();
        double recovery = GameRandom.nextIntOrFixed(minimum, maximum);
        if (definition.magic()) {
            // The heal-only magic profile used the old INT and MR formula before elemental resistance.
            final double magicAmount = recovery + attacker.GetTotalStatInt() * GameUtils.MCS_STSSPELL_STATADDER;
            recovery = GameUtils.getMagicDamage(magicAmount, effectiveMr);
        }
        if (target.IsResistanceActive()) {
            final int resistance = switch (definition.element()) {
                case L1Skills.ATTR_EARTH -> target.GetEarthResist();
                case L1Skills.ATTR_FIRE -> target.GetFireResist();
                case L1Skills.ATTR_WATER -> target.GetWaterResist();
                case L1Skills.ATTR_WIND -> target.GetWindResist();
                default -> 0;
            };
            recovery = GameUtils.getAttrDamage(recovery, resistance);
        }
        return (int) Math.clamp(recovery, minimum, maximum);
    }

    static boolean creditRecovery(L1PcInstance attacker, L1Character victim, int recovery, int appliedHitHpLoss) {
        final int amount = Math.min(recovery, appliedHitHpLoss);
        return amount > 0 && attacker.ApplyItemTriggerHp(victim, amount);
    }

    static boolean creditDamageProc(L1PcInstance attacker, L1Character victim, int appliedProcHpLoss,
            Definition definition) {
        final int divisor = definition.drainDivisor();
        if (appliedProcHpLoss <= 0 || divisor <= 0) return false;
        final int amount = Math.min(appliedProcHpLoss / divisor, appliedProcHpLoss);
        if (amount <= 0) return false;
        if (definition.itemId() == 1119) {
            // Ice Eruption shares Papurion's armor recovery policy. Apply on
            // the recovering PC's serializer, not the damaged victim's owner.
            return attacker.getCreatureController().OnWeaponHpRecovery(attacker, victim, amount);
        }
        return creditRecovery(attacker, victim, amount, appliedProcHpLoss);
    }
}
