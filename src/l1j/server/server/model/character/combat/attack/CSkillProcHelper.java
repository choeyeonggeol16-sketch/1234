// 공격 시 더블 브레이크와 치명타 등 추가 효과를 추첨한다.
package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.Instance.User;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.character.skill.passive.PassiveID;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.CPCParamDB;

public final class CSkillProcHelper {

	private CSkillProcHelper() {}

	public static final int FLAG_DOUBLE_BREAK = 1 << 0;
	public static final int FLAG_BURNING      = 1 << 1;
	public static final int FLAG_NORMAL_CRIT  = 1 << 2;
	public static final int FLAG_CYCLONE_PROC = 1 << 3;
	public static final int FLAG_CRASH = 1 << 4;
	public static final int FLAG_FURY  = 1 << 5;

	private static final int MODE_SHIFT = 8;
	private static final int MODE_MASK  = 0xFF;

	public enum WeaponProcMode {
		NONE,
		DUAL_DOUBLE
	}

	public static int rollAllFlags(
			final User pc,
			final boolean ranged,
			final int weaponType,
			final int weaponId,
			final int weaponDoubleDmgChance,
			final boolean hasBurningBuff
			) {
		int flags = 0;
        final AttackSkillChanceConfig.Settings rates = AttackSkillChanceConfig.get();

		if (pc == null) return 0;

		if (isProcDoubleBreak(pc, ranged, weaponType, rates)) {
			flags |= FLAG_DOUBLE_BREAK;
		}

		final WeaponProcMode mode = rollWeaponProcMode(pc, weaponType, weaponId, weaponDoubleDmgChance);
		flags |= (mode.ordinal() << MODE_SHIFT);

		if (isProcCyclone(pc, ranged, hasBurningBuff, rates)) {
		    flags |= FLAG_BURNING;
		    flags |= FLAG_CYCLONE_PROC;
		} else if (isProcBurningOrElementalFire(pc, ranged, hasBurningBuff, rates)) {
		    flags |= FLAG_BURNING;
		}

		if (isProcCritical(pc, ranged, weaponType, weaponDoubleDmgChance)) {
			flags |= FLAG_NORMAL_CRIT;
		}

		return flags;
	}

	public static boolean hasDoubleBreak(final int flags) {
		return (flags & FLAG_DOUBLE_BREAK) != 0;
	}

	public static boolean hasBurning(final int flags) {
		return (flags & FLAG_BURNING) != 0;
	}

	public static boolean hasNormalCrit(final int flags) {
		return (flags & FLAG_NORMAL_CRIT) != 0;
	}

	public static boolean hasCycloneProc(final int flags) {
		return (flags & FLAG_CYCLONE_PROC) != 0;
	}

	public static WeaponProcMode getMode(final int flags) {
		final int ord = (flags >> MODE_SHIFT) & MODE_MASK;
		return ord == WeaponProcMode.DUAL_DOUBLE.ordinal()
                ? WeaponProcMode.DUAL_DOUBLE : WeaponProcMode.NONE;
	}

	public static CDamageCalcHelper.WeaponCritMode toCritMode(final WeaponProcMode mode) {
		switch (mode) {
		case DUAL_DOUBLE: return CDamageCalcHelper.WeaponCritMode.DUAL_DOUBLE;
		default:          return CDamageCalcHelper.WeaponCritMode.NONE;
		}
	}

    public static boolean isProcDoubleBreak(final User pc, final boolean ranged, final int weaponType) {
        return isProcDoubleBreak(pc, ranged, weaponType, AttackSkillChanceConfig.get());
    }

    private static boolean isProcDoubleBreak(final User pc, final boolean ranged,
            final int weaponType, final AttackSkillChanceConfig.Settings rates) {
		if (pc == null) return false;
		if (ranged) return false;

		if (weaponType != 54 && weaponType != 58) return false;

		if (!pc.hasSkillEffect(CSkillId.DOUBLE_BRAKE)) return false;

        int chance = rates.doubleBreakChance();

        final int lvl = pc.getLevel();
        if (lvl >= rates.doubleBreakBonusStartLevel()) {
            chance += 1 + (lvl - rates.doubleBreakBonusStartLevel()) / rates.doubleBreakBonusStepLevel();
        }
        if (pc.isPassive(PassiveID.DOUBLE_BREAK_DESTINY.toInt())
                && lvl >= rates.doubleBreakDestinyStartLevel()) {
            chance += (lvl - rates.doubleBreakDestinyStartLevel() + 1) * rates.doubleBreakDestinyPerLevel();
        }

		if (chance <= 0) return false;
		if (chance > 100) chance = 100;

		return rnd100() <= chance;
	}

	public static WeaponProcMode rollWeaponProcMode(
			final User pc,
			final int weaponType,
			final int weaponId,
			int weaponDoubleDmgChance
			) {
		if (pc == null) return WeaponProcMode.NONE;
		if (pc.getWeapon() == null) return WeaponProcMode.NONE;

		final boolean isEdoryu = (weaponType == 54);
		if (!isEdoryu) return WeaponProcMode.NONE;

		if (weaponId == 203018 || weaponId == 623) {
			weaponDoubleDmgChance += pc.getWeapon().getEnchantLevel();
		}

		if (weaponDoubleDmgChance <= 0) return WeaponProcMode.NONE;
		if (weaponDoubleDmgChance > 100) weaponDoubleDmgChance = 100;

		return (rnd100() <= weaponDoubleDmgChance) ? WeaponProcMode.DUAL_DOUBLE : WeaponProcMode.NONE;
	}

    public static boolean isProcBurningOrElementalFire(final User pc,
            final boolean ranged, final boolean hasBurningBuff) {
        return isProcBurningOrElementalFire(pc, ranged, hasBurningBuff, AttackSkillChanceConfig.get());
    }

    private static boolean isProcBurningOrElementalFire(final User pc,
            final boolean ranged, final boolean hasBurningBuff,
            final AttackSkillChanceConfig.Settings rates) {
		if (!hasBurningBuff || pc == null) return false;

		if (ranged) return false;

		final boolean hasBlowSkill = pc.hasSkillEffect(CSkillId.BLOW_ATTACK);

		if (pc.isKnight() && hasBlowSkill) {
			return rollLevelChance(pc.getLevel(), rates.blowAttackStartLevel(),
                    rates.blowAttackBaseChance(), rates.blowAttackPerLevel());
		}
		return rnd100() <= rates.burningChance();
	}

	private static boolean rollLevelChance(final int level,
			final int startLevel,
			final int base,
			final int perLevelInc) {
		int chance = base;
		if (level > startLevel) {
			chance += (level - startLevel) * perLevelInc;
		}
		if (chance > 100) chance = 100;
		if (chance <= 0) return false;
		return rnd100() <= chance;
	}

	public static boolean isProcCritical(
			final User pc,
			final boolean ranged,
			final int weaponType,
			final int weaponDoubleDmgChance
			) {
		if (pc == null) return false;

		int chance;

		if (ranged) {
			final int baseCri = pc.getBaseBowCriByLevelClass();
			final int statCri = CPCParamDB.rangedCritical(pc.GetTotalStatDex(), pc.GetStatDex());
			final int miscCri = pc.get_missile_critical_rate();
			chance = baseCri + statCri + miscCri;
		} else {
			final int baseCri = pc.getBaseMeleeCriByLevelClass();
			final int statCri = CPCParamDB.meleeCritical(pc.GetTotalStatStr(), pc.GetStatStr());
			final int miscCri = pc.get_melee_critical_rate();
			chance = baseCri + statCri + miscCri + finalBurnCriticalRate(pc);

            if (weaponType == 58) {
                final int basisPoints = criticalChanceBasisPoints(chance, weaponDoubleDmgChance);
                return basisPoints > 0
                        && GameRandom.nextInt(1, 10001) <= basisPoints;
            }
		}

		if (chance <= 0) return false;
		if (chance > 100) chance = 100;

		return rnd100() <= chance;
	}

	private static int finalBurnCriticalRate(User pc) {
		if (!pc.isDarkelf() || !pc.isPassive(PassiveID.FINAL_BURN.toInt())) return 0;
		final int maxHp = pc.getMaxHp();
		final int hp = pc.getCurrentHp();
		if (maxHp <= 0 || hp <= 0 || (long) hp * 10 > (long) maxHp * 7) return 0;
		final int level = pc.getLevel();
		return level < 80 ? 5 : 6 + (level - 80) / 2;
	}

	private static int rnd100() {
		return GameRandom.nextInt(1, 101);
	}

    private static boolean isProcCyclone(final User pc, final boolean ranged,
            final boolean hasBurningBuff, final AttackSkillChanceConfig.Settings rates) {
		if (!hasBurningBuff || pc == null) return false;
		if (!ranged) return false;
		final boolean hasBlowSkill = pc.hasSkillEffect(CSkillId.CYCLONE);
		return pc.isElf() && hasBlowSkill && rollLevelChance(pc.getLevel(),
                rates.cycloneStartLevel(), rates.cycloneBaseChance(), rates.cyclonePerLevel());
	}

    public static int criticalChanceBasisPoints(int characterChance, int weaponChance) {
        final int pc = Math.max(0, Math.min(100, characterChance));
        final int pw = Math.max(0, Math.min(100, weaponChance));
        return 10000 - (100 - pc) * (100 - pw);
    }

	public static boolean isSoulOfFlameMax(final User pc, final boolean ranged) {
	    if (pc == null) return false;
	    if (ranged) return false;
	    return pc.getWeapon() != null && pc.hasSkillEffect(CSkillId.SOUL_OF_FLAME);
	}

	public static boolean hasCrash(int flags) { return (flags & FLAG_CRASH) != 0; }
	public static boolean hasFury(int flags)  { return (flags & FLAG_FURY)  != 0; }

	public static int rollCrashFuryFlags(final User pc, final boolean ranged) {
	    if (pc == null) return 0;
	    if (ranged) return 0;

	    if (pc.getPassive(PassiveID.CRASH.toInt()) == null) return 0;

        int flags = 0;
        final AttackSkillChanceConfig.Settings rates = AttackSkillChanceConfig.get();

        if (rnd100() <= rates.crashChance()) {
	        flags |= FLAG_CRASH;
            if (pc.getPassive(PassiveID.FURY.toInt()) != null) {
                if (rnd100() <= rates.furyChance()) {
	                flags |= FLAG_FURY;
	            }
	        }
	    }
	    return flags;
	}

	public static int crashDamageByLevel(final int level) {
	    if (level <= 0) return 0;
	    return level / 2;
	}
}
