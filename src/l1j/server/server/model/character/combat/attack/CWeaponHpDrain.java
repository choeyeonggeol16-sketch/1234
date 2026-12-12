package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;

/** Credits HP after the victim's damage commits. */
final class CWeaponHpDrain {
    private CWeaponHpDrain() {}

    static boolean creditRecovery(User attacker, CCreature victim, int recovery, int appliedHitHpLoss) {
        final int amount = Math.min(recovery, appliedHitHpLoss);
        return amount > 0 && attacker.ApplyItemTriggerHp(victim, amount);
    }

    static boolean creditDamageProc(User attacker, CCreature victim, int appliedProcHpLoss,
            Definition definition) {
        final int divisor = definition.drainDivisor();
        if (appliedProcHpLoss <= 0 || divisor <= 0) return false;
        final int amount = Math.min(appliedProcHpLoss / divisor, appliedProcHpLoss);
        if (amount <= 0) return false;
        // Reuse armor recovery only for Ice Eruption and Evil Reverse.
        return switch (definition.itemId()) {
            case 1108, 1109, 1113, 1115, 1117, 1119, 203011 ->
                    attacker.getCreatureController().OnWeaponHpRecovery(attacker, victim, amount);
            default -> creditRecovery(attacker, victim, amount, appliedProcHpLoss);
        };
    }
}
