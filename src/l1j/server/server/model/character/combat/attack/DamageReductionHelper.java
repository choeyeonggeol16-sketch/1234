// 방어자의 피해 감소 효과를 순서대로 적용한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.CCreature;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.model.inventory.EquipmentEnchantOptions;
import l1j.server.server.model.item.ItemStat;

public final class DamageReductionHelper {
    private static final int GAIA = 202011;

    private DamageReductionHelper() {}

    public static int applyAllDamageReductions(User targetPc,
                                                    CCreature attacker,
                                                    boolean ranged,
                                                    boolean magic,
                                                    int dmg) {
        return applyAllDamageReductions(targetPc, attacker, ranged, magic, dmg, false, false);
    }

    public static int applyAllDamageReductions(User targetPc,
            CCreature attacker, boolean ranged, boolean magic, int dmg,
            boolean burning, boolean fury) {
        return applyDamageReductions(targetPc, magic, dmg, burning, fury, 0, null);
    }

    public static int applyPcPhysicalDamageReductions(User targetPc, User attacker,
            int weaponId, int weaponEnchant, boolean ranged, int dmg, boolean burning, boolean fury) {
        final int gaiaIgnore = ranged && weaponId == GAIA ? gaiaArmorIgnore(weaponEnchant) : 0;
        return applyDamageReductions(targetPc, false, dmg, burning, fury, gaiaIgnore, attacker);
    }

    private static int applyDamageReductions(User targetPc, boolean magic, int dmg,
            boolean burning, boolean fury, int gaiaIgnore, User physicalAttacker) {
        if (targetPc == null || dmg <= 0) return dmg;

        int out = dmg;

        if(magic) {
        	final int pvpRed = targetPc.getPVPMagicDamageReduction();
    		if (pvpRed > 0) {
    			out -= (int) ((out * (pvpRed / 100.0)));
    		}
        }

        int reduce = 0;
        final boolean hasReductionArmor = targetPc.hasSkillEffect(CSkillId.REDUCTION_ARMOR);
        final boolean hasMajesty        = targetPc.hasSkillEffect(CSkillId.MAJESTY);
        final boolean hasDragonSkin     = targetPc.hasSkillEffect(CSkillId.DRAGON_SKIN);

        if (hasReductionArmor || hasMajesty || hasDragonSkin) {
            final int lvl = targetPc.getLevel();

            if (hasReductionArmor) {
                int l = (lvl < 50) ? 50 : lvl;
                reduce += ((l - 50) / 5) + 1;
            }
            if (hasMajesty) {
                if (lvl < 80) reduce += 2;
                else reduce += 2 + ((lvl - 80) / 2);
            }
            if (hasDragonSkin) {
                int dr = 5;
                if (lvl >= 80) dr += ((lvl - 80) / 2) + 1;
                reduce += dr;
            }
            if (reduce != 0) {
                out -= reduce;
                if (out <= 0) return 0;
            }
        }

        if (targetPc.getPassive(PassiveID.ARMOR_GUARD.toInt()) != null) {
            final int ac = targetPc.getAc();
            final int armorGuardDr = (ac < 0) ? (-ac) / 10 : 0;
            if (armorGuardDr != 0) {
                out -= armorGuardDr;
                if (out <= 0) return 0;
            }
        }

        final int armorDr = targetPc.getDamageReductionByArmor();
        if (armorDr != 0) {
            final int ignore = armorIgnore(targetPc, gaiaIgnore, physicalAttacker);
            final int effDr = armorDr - ignore;

            if (effDr > 0) {
                out -= effDr;
                if (out <= 0) return 0;
            }
        }

        if (!magic) {
            out = CDamageCalcHelper.applyFinalPhysicalMultipliers(out, burning, fury);
        }

        final double rate = targetPc.getImmuneReduction();
        if (rate > 0.0) {
            out -= (int) Math.round(out * rate);
        }
        return (out > 0) ? out : 0;
    }

    private static int armorIgnore(User target, int gaiaIgnore, User physicalAttacker) {
        int legacyIgnore = Math.max(0, target.getDamageReductionIgnore());
        if (legacyIgnore > 0) {
            final CItem weapon = target.getWeapon();
            if (weapon != null && weapon.isEquipped() && weapon.getItemId() == GAIA) {
                legacyIgnore = Math.max(0, legacyIgnore - gaiaArmorIgnore(weapon.getEnchantLevel()));
            }
        }
        if (physicalAttacker == null) return legacyIgnore;
        final int remaining = Math.max(0, target.getBaseArmorDamageReduction()) - legacyIgnore;
        if (remaining <= 0) return legacyIgnore;
        final int valakasIgnore = CItemTriggerSkills.valakasArmorIgnore(physicalAttacker);
        return legacyIgnore + Math.min(remaining, gaiaIgnore + valakasIgnore);
    }

    private static int gaiaArmorIgnore(int enchant) {
        return Math.max(0, EquipmentEnchantOptions.legendaryWeaponModifier(GAIA, enchant, ItemStat.DMG_RED_IGNORE));
    }
}
