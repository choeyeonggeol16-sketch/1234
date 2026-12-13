// 무기의 기본 피해를 추첨하고 공격 조건별 피해량을 계산한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.shared.GameRandom;

public final class CDamageCalcHelper {

    private CDamageCalcHelper() {}

    public enum WeaponCritMode {
        NONE,
        DUAL_DOUBLE,
        CLAW_CRIT
    }

    private static int nz(int v) { return (v <= 0) ? 0 : v; }

    private static int clampMax(int v, int min) { return (v < min) ? min : v; }

    public static int calcDamage(
            int randMin, int randMax,

            int weaponBonus,
            int enchant,

            int charMagic,
            int statBonus,
            int classBonus,

            int undeadBonus,
            int weaponLoss,

            int attrPart,

            final WeaponCritMode critMode,
            final boolean procDoubleBreak,
            final boolean procBurning,
            final boolean normalCriticalMax
    ) {
        return calcDamage(randMin, randMax, weaponBonus, enchant, charMagic,
                statBonus, classBonus, undeadBonus, weaponLoss, attrPart,
                critMode, procDoubleBreak, procBurning, normalCriticalMax, false);
    }

    public static int calcDamage(int randMin, int randMax, int weaponBonus, int enchant,
            int charMagic, int statBonus, int classBonus, int undeadBonus, int weaponLoss,
            int attrPart, WeaponCritMode critMode, boolean procDoubleBreak,
            boolean procBurning, boolean normalCriticalMax, boolean hasWeapon) {
        final int weaponRoll = rollWeaponDamage(randMin, randMax, critMode, normalCriticalMax);
        return calcDamageFromWeaponRoll(weaponRoll, weaponBonus, enchant, charMagic, statBonus, classBonus,
                undeadBonus, weaponLoss, attrPart, critMode, procDoubleBreak, procBurning, hasWeapon);
    }

    public static int rollWeaponDamage(int randMin, int randMax, WeaponCritMode critMode,
            boolean normalCriticalMax) {
        randMin = nz(randMin);
        randMax = clampMax(nz(randMax), randMin);
        return critMode == WeaponCritMode.CLAW_CRIT || normalCriticalMax
                ? randMax : GameRandom.next(randMin, randMax);
    }

    public static int calcDamageFromWeaponRoll(int aRandom, int weaponBonus, int enchant,
            int charMagic, int statBonus, int classBonus, int undeadBonus, int weaponLoss,
            int attrPart, WeaponCritMode critMode, boolean procDoubleBreak, boolean procBurning, boolean hasWeapon) {
        weaponBonus = nz(weaponBonus);
        enchant     = nz(enchant);
        charMagic   = nz(charMagic);
        statBonus   = nz(statBonus);
        classBonus  = nz(classBonus);
        undeadBonus = nz(undeadBonus);
        weaponLoss  = nz(weaponLoss);
        attrPart    = nz(attrPart);

        int weaponCore = aRandom + weaponBonus + enchant + undeadBonus - weaponLoss;
        weaponCore = Math.max(hasWeapon ? 1 : 0, weaponCore);

        if (critMode == WeaponCritMode.DUAL_DOUBLE) weaponCore <<= 1;

        int weaponPart = weaponCore + attrPart;
        if (procDoubleBreak) weaponPart <<= 1;

        int dmg = weaponPart + charMagic + statBonus + classBonus;
        if (dmg <= 0) return 0;

        if (procBurning) dmg = applyFinalPhysicalMultipliers(dmg, true, false);

        return dmg;
    }
    public static int applyFinalPhysicalMultipliers(int damage, boolean burning, boolean fury) {
        if (damage <= 0) return 0;
        long out = damage;
        if (burning) out = (out * 3L) / 2L;
        if (fury) out *= 2L;
        return (int) Math.min(Integer.MAX_VALUE, out);
    }

}
