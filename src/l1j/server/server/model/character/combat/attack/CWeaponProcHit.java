package l1j.server.server.model.character.combat.attack;

import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1DollInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.ItemSkill.Doll.MagicDollCombatProcs;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.skill.MagicBalance;
import l1j.server.server.model.character.skill.CSkillEffect_i_heal;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Kind;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.inventory.L1InventoryTransaction;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_ServerMessage;

/** Resolves attack bonuses at the victim's existing HP admission point. */
public final class CWeaponProcHit {
    private static final Logger LOG = Logger.getLogger(CWeaponProcHit.class.getName());
    public static final int KEYLINK_BASE = 1;
    public static final int ORDINARY_DOLL = 2;
    public static final int MELEE_DOLL = 4;
    public static final int WEAPON_LINKS = 8;
    public static final int DELAYED_BASE = 16;
    private static final int AREA_SECONDARY = 32;
    public static final int DIRECT_SPELL = 64;
    public static final int DIRECT_SPELL_DOLL_ONLY = DIRECT_SPELL | ORDINARY_DOLL;
    public static final int SHOW_DAMAGE_MOTION = 128;
    // DIRECT_SPELL has no weapon definition or packed weapon recovery. Reuse its
    // otherwise unused bit 8 without enlarging the controller event word.
    public static final int SPELL_HP_DRAIN = 1 << 8;
    public static boolean isSpellHpDrain(int events) {
        return (events & (DIRECT_SPELL | SPELL_HP_DRAIN)) == (DIRECT_SPELL | SPELL_HP_DRAIN);
    }
    private static final int WEAPON_HP_RECOVERY_SHIFT = 8;
    // For weapon events only, bits 8..30 hold HP recovery. The sign bit is a committed dagger receipt marker.
    private static final int DICE_DAGGER_COMMITTED = Integer.MIN_VALUE;

    /** Keep action flags in the low bits of the existing creature event word. */
    public static int withWeaponHpRecovery(int events, int recovery) {
        final int bounded = Math.clamp(recovery, 0, Integer.MAX_VALUE >>> WEAPON_HP_RECOVERY_SHIFT);
        return events | (bounded << WEAPON_HP_RECOVERY_SHIFT);
    }

    private CWeaponProcHit() {}

    /**
     * Reserve the exact worn dagger on the attacker's existing CIO owner.
     * Only a confirmed durable debit may publish the special hit. Confirmed
     * rollback publishes the original hit without the proc; unknown outcomes
     * use the inventory transaction's existing quarantine policy.
     */
    public static boolean trySubmitDiceDagger(L1PcInstance attacker, L1Character target, L1ItemInstance weapon,
            Definition definition, int enchant, int baseDamage, long sounds, int events) {
        if (!CEnchantedWeaponMagic.supportsDiceDagger(definition) || weapon == null
                || attacker.getWeapon() != weapon || weapon.getItemId() != definition.itemId()
                || !attacker.getCreatureController().IsExecutingActor(attacker)
                || attacker.isItemTransferBusy() || !CEnchantedWeaponMagic.isTargetAdmitted(attacker, target)) return false;
        final CWorld world = CWorld.getInstance();
        final long sourceId = world.smartIdOf(attacker), targetId = world.smartIdOf(target);
        final L1Map terrain = attacker.getMap();
        if (sourceId == 0L || targetId == 0L || terrain == null || terrain != target.getMap()) return false;
        final DiceDaggerImpact impact = new DiceDaggerImpact(attacker, target, definition, enchant, baseDamage,
                sounds, events, weapon.getId(), weapon.getLogName(), sourceId, targetId, terrain,
                attacker.getSessionStamp(), target instanceof L1PcInstance pc ? pc.getSessionStamp() : 0,
                L1PcInstance.focusWaveLifeOf(attacker), L1PcInstance.focusWaveLifeOf(target));
        boolean submitted = false;
        try (L1InventoryTransaction tx = L1InventoryTransaction.begin(attacker, weapon.getId())) {
            if (!tx.stageDiceDaggerConsumption(weapon, enchant)) return false;
            tx.onFailure(() -> impact.complete(false));
            tx.commitAfterInventoryRelease(() -> impact.complete(true));
            submitted = true;
        } catch (RuntimeException failure) {
            LOG.log(Level.FINE, "Dice dagger receipt not admitted/completed", failure);
        }
        return submitted;
    }

    /** Immutable launch identity; allocated only on a successful probability roll. */
    private record DiceDaggerImpact(L1PcInstance attacker, L1Character target, Definition definition,
            int enchant, int baseDamage, long sounds, int events, int weaponObjectId, String weaponName,
            long sourceId, long targetId, L1Map terrain, int attackerSession, int targetSession,
            long attackerLife, long targetLife) {
        void complete(boolean consumed) {
            if (consumed) {
                // Replay retires the equipped item and unregisters the object first.
                if (attacker.getInventory().GetByServerID(weaponObjectId) != null) {
                    LOG.severe("Committed dice dagger still in inventory: " + weaponObjectId);
                    return;
                }
                try { SC_ServerMessage.send(attacker, 158, weaponName); }
                catch (RuntimeException notice) { LOG.log(Level.FINE, "Dice dagger notice failed", notice); }
            }
            final CWorld world = CWorld.getInstance();
            if (attacker.getSessionStamp() != attackerSession || attacker.isLogoutStarted()
                    || attacker.isGhost() || attacker.get_teleport()
                    || L1PcInstance.focusWaveLifeOf(attacker) != attackerLife
                    || L1PcInstance.focusWaveLifeOf(target) != targetLife
                    || world.findObjectBySmartId(sourceId) != attacker || world.findObjectBySmartId(targetId) != target
                    || attacker.getMap() != terrain || target.getMap() != terrain
                    || L1WorldMap.getInstance().findMap(terrain.getId()) != terrain
                    || !CEnchantedWeaponMagic.isTargetAdmitted(attacker, target)) return;
            final int hitEvents = consumed ? events | DICE_DAGGER_COMMITTED : events & ~WEAPON_LINKS;
            final Definition active = consumed ? definition : null;
            if (target instanceof L1PcInstance pc) {
                if (pc.getSessionStamp() != targetSession || AreaBasedRule.blocksPcWeaponHit(attacker, pc)) return;
                pc.getCreatureController().OnWeaponProcHit(attacker, active, enchant, baseDamage,
                        sounds, targetLife, weaponObjectId, hitEvents);
            } else if (target instanceof L1MonsterInstance monster
                    && !CAttackAction.isSpecialNpcImmune(attacker, monster)
                    && !L1AttackHelper.isSafeZoneAttackBlocked(attacker, monster)) {
                monster.receiveWeaponProcHit(attacker, active, enchant, baseDamage, sounds, hitEvents);
            }
        }
    }

    public static void settlePc(L1PcInstance attacker, L1PcInstance victim, Definition definition, int enchant,
            int baseDamage, long sounds, int attackerSession, long attackerLife, long victimLife,
            int weaponObjectId, int events) {
        if (victimLife != L1PcInstance.focusWaveLifeOf(victim)
                || !CCreatureSkillMod.CanGetDamageHP(victim) || victim.get_teleport()
                || victim.getCurrentHp() <= 0 || victim.isDead()) return;
        final boolean sameCaster = attacker.getSessionStamp() == attackerSession
                && L1PcInstance.focusWaveLifeOf(attacker) == attackerLife
                && attacker.getMap() == victim.getMap()
                && !attacker.isLogoutStarted() && !attacker.isGhost() && !attacker.get_teleport()
                && CWorld.getInstance().findObject(attacker.getId()) == attacker;
        if ((events & DIRECT_SPELL) != 0) {
            if (victim.isGhost() || victim.isLogoutStarted()) return;
            if (sameCaster) settlePc(attacker, victim, null, 0, baseDamage, sounds, events, null, false);
            else victim.GotItemTriggerHit(attacker, baseDamage, true, 0L, (events & SHOW_DAMAGE_MOTION) != 0);
            return;
        }
        final var weapon = attacker.getWeapon();
        final boolean committedDagger = (events & DICE_DAGGER_COMMITTED) != 0
                && CEnchantedWeaponMagic.supportsDiceDagger(definition);
        if (committedDagger && (!sameCaster || AreaBasedRule.blocksPcWeaponHit(attacker, victim))) return;
        final boolean allowProc = sameCaster && (committedDagger || (weapon != null
                && weapon.getId() == weaponObjectId
                && (definition == null || weapon.getItem().getEnchantMagic() == definition)
                && weapon.getEnchantLevel() == enchant));
        settlePc(attacker, victim, allowProc ? definition : null, enchant, baseDamage, sounds,
                allowProc ? events : events & SHOW_DAMAGE_MOTION, null, (events & KEYLINK_BASE) != 0);
    }

    public static void settleDelayed(L1PcInstance attacker, L1Character target, Definition definition, int enchant) {
        settleTimed(attacker, target, definition, enchant, true);
    }

    /** Returns whether this impact used the activation's linked effect opportunity. */
    public static boolean settleTimed(L1PcInstance attacker, L1Character target, Definition definition, int enchant,
            boolean allowLinkedProcs) {
        return settleTimed(attacker, target, definition, enchant, allowLinkedProcs, null);
    }

    static boolean settleTimed(L1PcInstance attacker, L1Character target, Definition definition, int enchant,
            boolean allowLinkedProcs, MagicBalance balance) {
        final int events = allowLinkedProcs ? WEAPON_LINKS : 0;
        if (target instanceof L1PcInstance victim)
            return settlePc(attacker, victim, definition, enchant, 0, 0L, events, balance, false);
        if (target instanceof L1MonsterInstance monster)
            return monster.receiveWeaponProcHit(attacker, definition, enchant, 0, 0L, events, balance);
        return false;
    }

    static void settleAreaSecondary(L1PcInstance attacker, L1Character target, Definition definition, int enchant) {
        if (target instanceof L1PcInstance victim)
            settlePc(attacker, victim, definition, enchant, 0, 0L, AREA_SECONDARY, null, false);
        else if (target instanceof L1MonsterInstance monster)
            monster.receiveWeaponProcHit(attacker, definition, enchant, 0, 0L, AREA_SECONDARY);
    }

    private static boolean settlePc(L1PcInstance attacker, L1PcInstance victim, Definition definition, int enchant,
            int baseDamage, long sounds, int events, MagicBalance balance, boolean keylinkBase) {
        final boolean admitted = CEnchantedWeaponMagic.isTargetAdmitted(attacker, victim);
        final boolean directSpell = (events & DIRECT_SPELL) != 0;
        final boolean spellHpDrain = isSpellHpDrain(events);
        final long drainLife = spellHpDrain ? CSkillEffect_i_heal.drainLifeOf(attacker) : 0L;
        if (directSpell && !admitted) {
            // Mortal Body can defeat the caster while its already accepted spell is in flight.
            victim.GotItemTriggerHit(attacker, baseDamage, true, 0L, (events & SHOW_DAMAGE_MOTION) != 0);
            return false;
        }
        final var doll = admitted && (events & (KEYLINK_BASE | ORDINARY_DOLL | WEAPON_LINKS | DIRECT_SPELL)) != 0
                ? attacker.getCombatProcDoll() : null;
        final long baseEarring = admitted ? rollBaseEarring(attacker, events) : 0L;
        final long baseDoll = admitted ? rollBaseDoll(attacker, victim, doll, events) : 0L;
        final long result = admitted && (events & DELAYED_BASE) == 0
                ? resolve(attacker, victim, definition, enchant, events, balance) : 0L;
        final boolean magicEvent = CEnchantedWeaponMagic.isMagicDamageEvent(result);
        final long procEarring = rollWeaponEarring(attacker, definition, magicEvent, events);
        final long procDoll = rollWeaponDoll(attacker, victim, doll, definition, magicEvent, events);
        final int total = combineDamage(baseDamage, baseEarring, baseDoll, result, procEarring, procDoll);
        if (total <= 0 && !CEnchantedWeaponMagic.landed(result)) return false;
        // A physical primary hit already includes the entire PvP reduction,
        // including this blessing. A keylink or separate magic impact does not.
        final int damage = keylinkBase || (baseDamage == 0 && magicEvent)
                ? victim.applyTopRankerBlessingDefense(attacker, total) : total;

        sounds = combineSounds(sounds, baseEarring, procEarring);
        final long loss;
        final boolean showDamageMotion = (events & SHOW_DAMAGE_MOTION) != 0;
        if (directSpell) {
            loss = victim.GotDirectSpellHit(attacker, damage, sounds, showDamageMotion);
            if (loss <= 0L) return false;
            if (spellHpDrain) CSkillEffect_i_heal.creditSpellDrain(attacker, victim,
                    baseDamage, (int) (loss >>> 32), drainLife);
            MagicDollCombatProcs.consumeDirectSpellErase(victim, doll, baseDoll);
        } else if (needsHpReceipt(definition) && CEnchantedWeaponMagic.landed(result)) {
            loss = victim.GotWeaponDrainHit(attacker, damage, sounds, drainDamage(definition, result), showDamageMotion);
        } else {
            loss = victim.GotItemTriggerHit(attacker, damage, false, sounds, showDamageMotion) ? 0L : -1L;
        }
        if (loss < 0L) return false;
        publishAccepted(attacker, victim, definition, result, doll, baseDoll, procDoll, enchant,
                (int) (loss >>> 32), (int) loss, admitted && baseDamage > 0, events);
        return magicEvent;
    }

    public static long resolve(L1PcInstance attacker, L1Character target, Definition definition, int enchant,
            int events, MagicBalance balance) {
        if (definition == null || definition.kind() == Kind.STATUS) return 0L;
        try {
            if (definition.kind() == Kind.SPECIAL) {
                return (events & DICE_DAGGER_COMMITTED) == 0 ? 0L
                        : CEnchantedWeaponMagic.resolveCommittedDiceDagger(attacker, target, definition);
            }
            return CEnchantedWeaponMagic.resolve(attacker, target, definition, enchant,
                    (events & Integer.MAX_VALUE) >>> WEAPON_HP_RECOVERY_SHIFT, (events & WEAPON_LINKS) != 0, balance);
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Weapon proc calculation failed: target=" + target.getId(), failure);
            return 0L;
        }
    }

    public static long rollBaseEarring(L1PcInstance attacker, int events) {
        final boolean directSpellWithEarring = (events & DIRECT_SPELL_DOLL_ONLY) == DIRECT_SPELL;
        return (events & KEYLINK_BASE) != 0 || directSpellWithEarring ? CItemTriggerSkills.bonusPhysicalHit(attacker) : 0L;
    }

    public static long rollBaseDoll(L1PcInstance attacker, L1Character target, L1DollInstance doll, int events) {
        if (doll == null) return 0L;
        if ((events & KEYLINK_BASE) != 0) return MagicDollCombatProcs.rollOnWeaponMagic(attacker, target, doll);
        if ((events & DIRECT_SPELL) != 0) return MagicDollCombatProcs.rollOnDirectSpell(attacker, target, doll);
        return (events & ORDINARY_DOLL) != 0
                ? MagicDollCombatProcs.rollOnBaseHit(attacker, target, doll, (events & MELEE_DOLL) != 0) : 0L;
    }

    public static long rollWeaponEarring(L1PcInstance attacker, Definition definition, boolean magicEvent, int events) {
        return magicEvent && (events & WEAPON_LINKS) != 0 && definition.earringEligible()
                ? CItemTriggerSkills.bonusPhysicalHit(attacker) : 0L;
    }

    public static long rollWeaponDoll(L1PcInstance attacker, L1Character target, L1DollInstance doll,
            Definition definition, boolean magicEvent, int events) {
        return doll != null && magicEvent && (events & WEAPON_LINKS) != 0 && definition.dollEligible()
                ? MagicDollCombatProcs.rollOnWeaponMagic(attacker, target, doll) : 0L;
    }

    public static int combineDamage(int base, long baseEarring, long baseDoll, long proc, long procEarring, long procDoll) {
        return Math.clamp((long) base + (int) baseEarring + (int) baseDoll
                + (int) proc + (int) procEarring + (int) procDoll, 0, Integer.MAX_VALUE);
    }

    public static long combineSounds(long sounds, long baseEarring, long procEarring) {
        if (baseEarring != 0L) sounds = CItemTriggerSkills.packAttackSounds((int) (sounds >>> 32),
                (int) (baseEarring >>> 32));
        return CItemTriggerSkills.withWeaponMagicSound(sounds, (int) (procEarring >>> 32));
    }

    private static boolean needsHpReceipt(Definition definition) {
        return definition != null && (definition.kind() == Kind.HP_DRAIN || definition.kind() == Kind.HP_DRAIN_DAMAGE);
    }

    public static int drainDamage(Definition definition, long result) {
        return definition != null && definition.kind() == Kind.HP_DRAIN_DAMAGE
                ? CEnchantedWeaponMagic.damage(result) : 0;
    }

    public static void publishAccepted(L1PcInstance attacker, L1Character target, Definition definition, long result,
            L1DollInstance doll, long baseDoll, long procDoll, int enchant, int hpLoss, int procHpLoss, boolean baseAccepted, int events) {
        if ((events & AREA_SECONDARY) != 0) return;
        try {
            MagicDollCombatProcs.publishWeaponMagicEffect(attacker, target, doll, (int) (baseDoll >>> 32));
            if (CEnchantedWeaponMagic.landed(result)) {
                switch (definition.kind()) {
                    case HP_DRAIN -> CWeaponHpDrain.creditRecovery(attacker, target,
                            CEnchantedWeaponMagic.drainAmount(result), hpLoss);
                    case HP_DRAIN_DAMAGE -> CWeaponHpDrain.creditDamageProc(attacker, target, procHpLoss,
                            definition);
                    default -> { }
                }
                CEnchantedWeaponMagic.applyLanded(attacker, target, definition, result);
                if (definition.kind() == Kind.AREA) CWeaponProcSpecial.applyArea(attacker, target, definition, enchant);
            }
            MagicDollCombatProcs.publishWeaponMagicEffect(attacker, target, doll, (int) (procDoll >>> 32));
            if (baseAccepted && definition != null) {
                if ((events & DELAYED_BASE) != 0) {
                    if (target instanceof L1PcInstance) armDelayed(attacker, target, definition, enchant);
                } else if (definition.kind() == Kind.STATUS || definition.statusBaseChancePercent() > 0) {
                    CWeaponProcSpecial.applyStatus(attacker, target, definition, enchant);
                }
            }
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Weapon proc effect failed: target=" + target.getId(), failure);
        }
    }

    public static void armDelayed(L1PcInstance attacker, L1Character target, Definition definition, int enchant) {
        final var weapon = attacker.getWeapon();
        if (weapon != null && weapon.getItem().getEnchantMagic() == definition && weapon.getEnchantLevel() == enchant)
            CEnchantedWeaponMagic.scheduleDelayed(attacker, target, weapon, definition, enchant);
    }

}
