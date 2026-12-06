package l1j.server.server.model.character.ItemSkill.Doll;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.ActionCodes;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.Instance.L1DollInstance;
import l1j.server.server.model.item.doll.DollRegistry;
import l1j.server.server.model.item.doll.DollRegistry.CombatProc;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_UseAttackSkill;
import l1j.server.server.shared.GameRandom;

/** src22 doll on-hit procs, adapted to current doll lifecycle and CIO packets. */
public final class MagicDollCombatProcs {
    private static final Logger LOG = Logger.getLogger(MagicDollCombatProcs.class.getName());
    private MagicDollCombatProcs() {}

    public static boolean isProcDoll(int dollType) {
        return DollRegistry.combatProc(dollType) != CombatProc.NONE;
    }

    public static int applyOnHit(L1PcInstance attacker, L1Character target, int damage, boolean meleePhysicalHit) {
        if (attacker == null || target == null || attacker == target || damage <= 0
                || target.isDead() || target.getCurrentHp() <= 0) return damage;
        final L1DollInstance doll = attacker.getCombatProcDoll();
        final long proc = roll(attacker, target, doll, meleePhysicalHit, false, false);
        publishWeaponMagicEffect(attacker, target, doll, (int) (proc >>> 32));
        return Math.clamp((long) damage + (int) proc, 0, Integer.MAX_VALUE);
    }

    public static long rollOnBaseHit(L1PcInstance attacker, L1Character target, L1DollInstance doll,
            boolean meleePhysicalHit) {
        return roll(attacker, target, doll, meleePhysicalHit, false, false);
    }

    public static long rollOnWeaponMagic(L1PcInstance attacker, L1Character target, L1DollInstance doll) {
        return roll(attacker, target, doll, false, true, false);
    }

    public static long rollOnDirectSpell(L1PcInstance attacker, L1Character target, L1DollInstance doll) {
        return roll(attacker, target, doll, false, false, true);
    }

    public static void consumeDirectSpellErase(L1Character target, L1DollInstance doll, long proc) {
        if (doll == null || (int) proc <= 0) return;
        final CombatProc kind = doll.getDollTemplate().getCombatProc();
        if (kind == CombatProc.DEATH || kind == CombatProc.BLACK) target.consumeWeaponProcErase();
    }

    private static long roll(L1PcInstance attacker, L1Character target, L1DollInstance doll,
            boolean meleePhysicalHit, boolean weaponMagicHit, boolean deferErase) {
        final MagicDollCombatConfig.Settings rates = MagicDollCombatConfig.get();
        if (rates.enabled() == 0 || doll == null || !doll.isActive() || !doll.hasCurrentOwner(attacker)) return 0L;

        final CombatProc proc = doll.getDollTemplate().getCombatProc();
        final boolean magicDoll = proc == CombatProc.DEATH || proc == CombatProc.BLACK;
        if (weaponMagicHit && !magicDoll) return 0L;
        final int chance, lo, hi, fx;
        final MagicDollCombatConfig.ExtraDollProc extra;
        switch (proc) {
            case DEATH:
                chance = rates.deathChance(); lo = rates.deathMin(); hi = rates.deathMax(); fx = rates.deathFx();
                extra = null;
                break;
            case BLACK:
                chance = rates.blackChance(); lo = rates.blackMin(); hi = rates.blackMax(); fx = rates.blackFx();
                extra = null;
                break;
            case WOLF:
                if (!meleePhysicalHit) return 0L;
                chance = rates.wolfChance(); lo = hi = rates.wolfDamage(); fx = rates.wolfFx();
                extra = null;
                break;
            default:
                extra = switch (proc) {
                    case DESEL -> rates.desel();
                    case HAL -> rates.hal();
                    case AU -> rates.au();
                    case BEHE -> rates.behe();
                    case RULER1 -> rates.ruler1();
                    case RULER1_DAILY -> rates.ruler1Daily();
                    case RULER2 -> rates.ruler2();
                    case RULER2_DAILY -> rates.ruler2Daily();
                    case RULER3 -> rates.ruler3();
                    case RULER3_DAILY -> rates.ruler3Daily();
                    case RULER4 -> rates.ruler4();
                    case RULER4_DAILY -> rates.ruler4Daily();
                    default -> null;
                };
                if (extra == null) return 0L;
                chance = extra.chance(); lo = extra.minDamage(); hi = extra.maxDamage(); fx = extra.effect();
                break;
        }
        if (chance <= 0 || GameRandom.nextInt(100) >= chance) return 0L;
        int bonus = GameRandom.next(lo, hi);
        if (bonus <= 0) return 0L;

        // These two dolls retain their original MR critical and Erase behavior.
        if (magicDoll) {
            if (!deferErase) target.consumeWeaponProcErase();
            final int mr = deferErase ? target.GetMDefend() : target.GetMDefendBySkill();
            if (mr <= rates.criticalMrMax()
                    && GameRandom.nextInt(100) < rates.criticalChance()) {
                bonus = Math.clamp(((long) bonus * rates.criticalMultiplierPercent() + 50L) / 100L,
                        0, Integer.MAX_VALUE);
            }
        }
        return ((long) fx << 32) | Integer.toUnsignedLong(bonus);
    }

    public static void publishWeaponMagicEffect(L1PcInstance attacker, L1Character target, L1DollInstance doll, int fx) {
        if (fx <= 0 || doll == null || !doll.isActive() || !doll.hasCurrentOwner(attacker)) return;
        try {
            SC_UseAttackSkill.sendDollAndBroadcast(attacker.getNetConnection(), doll, attacker,
                    target.getId(), fx, target.getX(), target.getY(), ActionCodes.ACTION_SkillAttack, 0, true);
        } catch (RuntimeException ex) {
            LOG.log(Level.WARNING, "Magic doll proc visual effect failed: doll=" + doll.getId(), ex);
        }
    }
}
