package l1j.server.server.model.character.combat.attack;

import static l1j.server.server.model.item.proc.CItemTriggerSkill.Kind.MAGIC_CRITICAL;

import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import org.jctools.queues.MpmcArrayQueue;

import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.combat.CCreatureTrigger;
import l1j.server.server.model.character.combat.CItemTriggerSkills;
import l1j.server.server.model.character.skill.CSkillDB;
import l1j.server.server.model.character.skill.CSkillEffect_i_m_attack;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.character.skill.MagicBalance;
import l1j.server.server.model.character.skill.SkillEffectContainer.CCreatureSkillMod;
import l1j.server.server.model.character.transform.CTransformCombatData;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EffectTarget;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EffectType;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EraseMode;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Formula;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Kind;

import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_UseAttackSkill;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CIOThreadCallback.RetainedWheelTask;
import l1j.server.server.model.npc.ai.action.dMoveTo;
import l1j.server.server.shared.GameRandom;

/** Resolves a validated normal attack's weapon proc. The attack owns the HP commit. */
public final class CEnchantedWeaponMagic {
    private static final long ARMOR_MAGIC_CRITICAL = Long.MIN_VALUE;
    private static final int VALAKAS_MAGIC_EFFECT = 15841;
    private static final long LANDED = 1L << 62;
    private static final long MAGIC_DAMAGE_EVENT = 1L << 61;
    private static final int DRAIN_MASK = (1 << 29) - 1;

    private CEnchantedWeaponMagic() {}

    public static boolean shouldRoll(L1PcInstance attacker, Definition definition, int enchant) {
        if (definition == null) return false;
        // Status effects roll after base-hit acceptance; immutable contracts are constructor-validated.
        if (definition.kind() == Kind.STATUS) return definition.allows(enchant);
        return GameRandom.isWinning(100, definition.chancePercent(enchant));
    }

    public static long resolve(L1PcInstance attacker, L1Character target, Definition definition, int enchant) {
        return resolve(attacker, target, definition, enchant, 0, true, null);
    }

    static long resolve(L1PcInstance attacker, L1Character target, Definition definition, int enchant,
            int weaponHpRecovery, boolean allowArmorMagicCritical, MagicBalance balance) {
        if (!isTargetAdmitted(attacker, target)) return 0L;
        final Kind kind = definition.kind();
        if (kind == Kind.STATUS || kind == Kind.SPECIAL) return 0L;
        if (definition.drainMrChance()) {
            final int chance = (int) Math.clamp(100L - target.GetMDefendBySkill(), 0L, 100L);
            if (!GameRandom.isWinning(100, chance)) return 0L;
        }
        if (definition.counterMagic() && target.consumeWeaponProcCounterMagic()) return 0L;

        final boolean consumesErase = definition.eraseMode() != EraseMode.NONE;
        int effectiveMr = definition.formula() != Formula.MIND_BREAK
                && (definition.magic() || definition.drainStaffFormula()) ? target.GetMDefend() : 0;
        // Consume once even when the mana drain has no associated HP damage or the target has no mana.
        if (consumesErase && target.consumeWeaponProcErase()) effectiveMr /= 2;

        final boolean rollsDamage = kind != Kind.MP_DRAIN && kind != Kind.HP_DRAIN;
        final boolean armorCritical = rollsDamage && allowArmorMagicCritical && definition.magic() && definition.critical()
                && CItemTriggerSkills.criticalSound(attacker, MAGIC_CRITICAL) != 0;
        final int damage = rollsDamage
                ? resolveDamage(attacker, target, definition, effectiveMr, armorCritical, balance) : 0;
        final boolean magicDamage = definition.magic() && damage > 0;
        // Resolve the weapon's added magic before it can credit drains or roll linked effects.
        // Mortal Body retaliates through the shared reaction without cancelling this hit.
        if (magicDamage && target instanceof L1PcInstance pc
                && CCreatureTrigger.TriggerSkillByMagicDamage(attacker, pc)) return 0L;

        final int drain = switch (kind) {
            case MP_DRAIN -> definition.drainStaffFormula()
                    ? rollStaffDrain(enchant, effectiveMr) : rollDrain(definition);
            case HP_DRAIN -> weaponHpRecovery;
            case MP_DRAIN_DAMAGE -> damage / definition.drainDivisor();
            default -> 0;
        };
        final boolean valid = damage > 0 || drain > 0 || kind == Kind.MP_DRAIN || kind == Kind.MP_DRAIN_DAMAGE;
        if (!valid) return 0L;
        final long magicEvent = magicDamage ? MAGIC_DAMAGE_EVENT : 0L;
        final long armorEffect = armorCritical && damage > 0 ? ARMOR_MAGIC_CRITICAL : 0L;
        return LANDED | magicEvent | armorEffect
                | ((long) Math.min(drain, DRAIN_MASK) << 32) | Integer.toUnsignedLong(damage);
    }

    public static boolean landed(long result) {
        return (result & LANDED) != 0L;
    }

    public static int damage(long result) {
        return (int) result;
    }

    /** Requested drain before limiting the credit to the accepted HP hit or actual MP debit. */
    public static int drainAmount(long result) {
        return (int) (result >>> 32) & DRAIN_MASK;
    }

    public static boolean isMagicDamageEvent(long result) {
        return (result & MAGIC_DAMAGE_EVENT) != 0L;
    }

    public static void applyLanded(L1PcInstance attacker, L1Character target, Definition definition, long result) {
        if (!landed(result)) return;
        final int mana = drainAmount(result);
        if (mana != 0 && (definition.kind() == Kind.MP_DRAIN || definition.kind() == Kind.MP_DRAIN_DAMAGE)
                && !target.isDead()) {
            final int debited = target.drainWeaponProcMp(mana);
            // A pure MP drain can destroy part of the actual debit; damage-based drains keep their existing receipt.
            final int recovery = definition.kind() == Kind.MP_DRAIN && definition.drainDivisor() > 0
                    ? debited / definition.drainDivisor() : debited;
            if (recovery > 0) attacker.ApplyItemTriggerMp(recovery);
        }
        // A combined profile has its own status receipt and visual, independently of the MP debit.
        if (definition.statusBaseChancePercent() == 0) publishEffect(attacker, target, definition);
        if ((result & ARMOR_MAGIC_CRITICAL) != 0L)
            SC_SkillSound.sendAndBroadcast(attacker, VALAKAS_MAGIC_EFFECT);
    }

    private static void publishEffect(L1PcInstance attacker, L1Character target, Definition definition) {
        final int effectId = definition.effectId();
        if (effectId <= 0) return;
        final L1Character anchor = definition.effectTarget() == EffectTarget.ATTACKER ? attacker : target;
        if (definition.effectType() == EffectType.ATTACK_SKILL) {
            final L1ItemInstance weapon = attacker.getWeapon();
            if (weapon == null || weapon.getItemId() != definition.itemId()) return;
            SC_UseAttackSkill.broadcast(attacker, anchor.getId(), effectId, anchor.getX(), anchor.getY(),
                    CTransformCombatData.weaponAction(attacker, weapon) + 1, false);
        } else {
            SC_SkillSound.sendAndBroadcast(anchor, effectId);
        }
    }

    /** The successful delayed proc reuses the existing character wheel and owner mailbox. */
    public static boolean scheduleDelayed(L1PcInstance attacker, L1Character target, L1ItemInstance weapon,
            Definition definition, int enchant) {
        if (definition.delayMillis() <= 0 || weapon == null
                || !isTargetAdmitted(attacker, target)) return false;
        final CWorld world = CWorld.getInstance();
        final long sourceId = world.smartIdOf(attacker);
        final long targetId = world.smartIdOf(target);
        if (sourceId == 0L || targetId == 0L) return false;
        final ProcImpact proc = obtainImpact();
        try {
            proc.initialize(attacker, target, weapon, definition, enchant, sourceId, targetId);
            return CIOThreadCallback.getInstance().scheduleCharacterEffectTick(target, proc, definition.delayMillis());
        } finally {
            proc.releaseWheelReference();
        }
    }

    /** One secondary target on its existing owner; no area-origin or per-hit wrapper. */
    static void postAreaImpact(L1PcInstance attacker, L1Character target, L1ItemInstance weapon,
            Definition definition, int enchant, L1Map terrain, int x, int y, boolean admitsPlayers,
            long sourceId, long targetId, long sourceLife, long targetLife, int sourceSession,
            int targetSession, int sourceTerrainRevision, int targetTerrainRevision, int weaponGeneration) {
        final ProcImpact proc = obtainImpact();
        try {
            proc.initializeArea(attacker, target, weapon, definition, enchant, terrain, x, y,
                    admitsPlayers, sourceId, targetId, sourceLife, targetLife, sourceSession,
                    targetSession, sourceTerrainRevision, targetTerrainRevision, weaponGeneration);
            // Same immediate admission/drop policy as the old AreaHit. No timer or retry.
            CIOThreadCallback.getInstance().postCharacterEffectOnOwner(target, proc);
        } finally {
            proc.releaseWheelReference();
        }
    }

    // Existing bounded idle cache, shared by delayed and immediate area impacts.
    // A miss still allocates, so admission is not changed under concurrent load.
    private static final MpmcArrayQueue<ProcImpact> PROC_IMPACT_POOL = new MpmcArrayQueue<>(2048);

    private static ProcImpact obtainImpact() {
        ProcImpact proc = PROC_IMPACT_POOL.poll();
        if (proc == null) proc = new ProcImpact();
        proc.references = 1; // Submitting stack owns the initial reference.
        return proc;
    }

    /** Every published wheel node or owner mailbox slot owns one reference. */
    private static final class ProcImpact implements RetainedWheelTask {
        private static final AtomicIntegerFieldUpdater<ProcImpact> REFERENCES =
                AtomicIntegerFieldUpdater.newUpdater(ProcImpact.class, "references");
        private volatile int references;
        private L1PcInstance attacker;
        private L1Character target;
        private L1ItemInstance weapon;
        private Definition definition;
        private int enchant;
        private long sourceId;
        private long targetId;
        private long sourceLife;
        private long targetLife;
        private L1Map terrain;
        private int sourceSession;
        private int targetSession;
        private int weaponGeneration;
        private MagicBalance magicBalance;
        private int remainingHits;
        private int retryCount;
        private boolean linkedProcsHandled;
        // AREA definitions are immediate only. These fields are unused for delayed hits.
        private int areaX, areaY, sourceTerrainRevision, targetTerrainRevision;
        private boolean admitsPlayers;

        void initialize(L1PcInstance attacker, L1Character target, L1ItemInstance weapon,
                Definition definition, int enchant, long sourceId, long targetId) {
            this.attacker = attacker;
            this.target = target;
            this.weapon = weapon;
            this.definition = definition;
            this.enchant = enchant;
            this.sourceId = sourceId;
            this.targetId = targetId;
            sourceLife = L1PcInstance.focusWaveLifeOf(attacker);
            targetLife = L1PcInstance.focusWaveLifeOf(target);
            terrain = attacker.getMap();
            sourceSession = attacker.getSessionStamp();
            targetSession = target instanceof L1PcInstance pc ? pc.getSessionStamp() : 0;
            weaponGeneration = attacker.getWeaponGeneration();
            // Keep one balance generation for the whole activation, including every repeat.
            magicBalance = definition.formula() == Formula.STAT_SP ? CSkillDB.getInstance().magicBalance() : null;
            remainingHits = definition.hitCount();
            retryCount = 0;
            linkedProcsHandled = false;
        }

        void initializeArea(L1PcInstance attacker, L1Character target, L1ItemInstance weapon,
                Definition definition, int enchant, L1Map terrain, int x, int y, boolean admitsPlayers,
                long sourceId, long targetId, long sourceLife, long targetLife, int sourceSession,
                int targetSession, int sourceTerrainRevision, int targetTerrainRevision, int weaponGeneration) {
            this.attacker = attacker;
            this.target = target;
            this.weapon = weapon;
            this.definition = definition;
            this.enchant = enchant;
            this.terrain = terrain;
            this.areaX = x;
            this.areaY = y;
            this.admitsPlayers = admitsPlayers;
            this.sourceId = sourceId;
            this.targetId = targetId;
            this.sourceLife = sourceLife;
            this.targetLife = targetLife;
            this.sourceSession = sourceSession;
            this.targetSession = targetSession;
            this.sourceTerrainRevision = sourceTerrainRevision;
            this.targetTerrainRevision = targetTerrainRevision;
            this.weaponGeneration = weaponGeneration;
            remainingHits = 1;
        }

        @Override public void retainWheelReference() {
            int count;
            do {
                count = references;
                if (count <= 0 || count == Integer.MAX_VALUE)
                    throw new IllegalStateException("Invalid weapon proc retain");
            } while (!REFERENCES.compareAndSet(this, count, count + 1));
        }

        @Override public void releaseWheelReference() {
            int count;
            do {
                count = references;
                if (count <= 0) throw new IllegalStateException("Invalid weapon proc release");
            } while (!REFERENCES.compareAndSet(this, count, count - 1));
            if (count != 1) return;

            // No timer or owner slot can still use this activation. Do not retain world objects in the idle cache.
            attacker = null;
            target = null;
            weapon = null;
            definition = null;
            terrain = null;
            magicBalance = null;
            enchant = 0;
            sourceId = targetId = sourceLife = targetLife = 0L;
            sourceSession = targetSession = weaponGeneration = remainingHits = retryCount = 0;
            linkedProcsHandled = false;
            areaX = areaY = sourceTerrainRevision = targetTerrainRevision = 0;
            admitsPlayers = false;
            PROC_IMPACT_POOL.offer(this); // Full cache: allow the now-unreachable object to be collected.
        }

        private boolean isAreaCancelled() {
            return remainingHits <= 0 || terrain == null || attacker.getMap() != terrain
                    || attacker.isLogoutStarted() || attacker.isGhost() || attacker.get_teleport()
                    || attacker.getWeapon() != weapon || !weapon.isEquipped() || weapon.getEnchantLevel() != enchant
                    || sourceLife != L1PcInstance.focusWaveLifeOf(attacker)
                    || sourceSession != attacker.getSessionStamp()
                    || sourceTerrainRevision != attacker.terrainPublicationRevision()
                    || weaponGeneration != attacker.getWeaponGeneration()
                    || CWorld.getInstance().findObjectBySmartId(sourceId) != attacker
                    || L1WorldMap.getInstance().findMap(terrain.getId()) != terrain
                    || targetLife != L1PcInstance.focusWaveLifeOf(target)
                    || targetTerrainRevision != target.terrainPublicationRevision()
                    || (target instanceof L1PcInstance pc && pc.getSessionStamp() != targetSession)
                    || CWorld.getInstance().findObjectBySmartId(targetId) != target
                    || !CWeaponProcSpecial.admitsAreaTarget(attacker, admitsPlayers, definition, terrain,
                            areaX, areaY, target);
        }

        @Override public boolean isCancelled() {
            if (definition == null) return true;
            if (definition.kind() == Kind.AREA) return isAreaCancelled();
            if (remainingHits <= 0 || terrain == null || attacker.getMap() != terrain || target.getMap() != terrain
                    || attacker.getSessionStamp() != sourceSession || attacker.isLogoutStarted()
                    || attacker.getWeaponGeneration() != weaponGeneration
                    || attacker.isGhost() || attacker.get_teleport() || attacker.getWeapon() != weapon
                    || !weapon.isEquipped() || weapon.getEnchantLevel() != enchant
                    || sourceLife != L1PcInstance.focusWaveLifeOf(attacker)
                    || targetLife != L1PcInstance.focusWaveLifeOf(target)
                    || (target instanceof L1PcInstance pc && pc.getSessionStamp() != targetSession)
                    || !hasLiveParticipants(attacker, target)) return true;
            final CWorld world = CWorld.getInstance();
            return world.findObjectBySmartId(sourceId) != attacker || world.findObjectBySmartId(targetId) != target
                    || L1WorldMap.getInstance().findMap(terrain.getId()) != terrain;
        }

        @Override public void run() {
            if (isCancelled() || definition.kind() == Kind.AREA) return;
            final CIOThreadCallback callback = CIOThreadCallback.getInstance();
            if (!callback.postCharacterEffectOnOwner(target, this) && retryCount++ < 5) {
                callback.scheduleCharacterEffectTick(target, this, 50L);
            }
        }

        @Override public void runOnController(L1PcInstance pc) { apply(pc); }
        @Override public void runOnNpc(L1NpcInstance npc) { apply(npc); }

        private void apply(L1Character actor) {
            if (actor != target || isCancelled()) return;
            if (definition.kind() == Kind.AREA) {
                remainingHits = 0; // One accepted owner impact; never enqueue a timer.
                CWeaponProcHit.settleAreaSecondary(attacker, target, definition, enchant);
                return;
            }
            if (target instanceof L1PcInstance pc) {
                if (attacker.getZoneType() == 1 || pc.getZoneType() == 1 || pc.checkNonPvP(pc, attacker)) return;
            } else if (L1AttackHelper.isSafeZoneAttackBlocked(attacker, target)) {
                return;
            }
            // Counter Magic blocks its own wave. Later waves can still land and see newly applied wards.
            if (definition.kind() == Kind.MP_DRAIN) {
                // Pure mana waves must not enter a zero-HP attack or roll any linked damage effect.
                if (!(target instanceof L1PcInstance) && !(target instanceof L1MonsterInstance)) return;
                final long result = CWeaponProcHit.resolve(attacker, target, definition, enchant, 0, null);
                applyLanded(attacker, target, definition, result);
            } else {
                final boolean linked = CWeaponProcHit.settleTimed(attacker, target, definition, enchant,
                        !linkedProcsHandled, magicBalance);
                linkedProcsHandled |= linked;
            }
            if (--remainingHits > 0) {
                retryCount = 0;
                // Base the interval on settlement so a delayed owner cannot bunch up multiple impacts.
                CIOThreadCallback.getInstance().scheduleCharacterEffectTick(target, this, definition.intervalMillis());
            }
        }
    }

    public static boolean isDiceDagger(int itemId) {
        return itemId == 2 || itemId == 200002;
    }

    static boolean supportsDiceDagger(Definition definition) {
        return definition != null && definition.kind() == Kind.SPECIAL && isDiceDagger(definition.itemId());
    }

    /** Only CWeaponProcHit's committed-consumption event may enter this branch. */
    static long resolveCommittedDiceDagger(L1PcInstance attacker, L1Character target, Definition definition) {
        if (!supportsDiceDagger(definition) || !isTargetAdmitted(attacker, target)) return 0L;
        if (target instanceof L1PcInstance pc
                && (attacker.getZoneType() == 1 || pc.getZoneType() == 1 || pc.checkNonPvP(pc, attacker))) return 0L;
        // The dagger has already been consumed, including when Counter Magic wins.
        if (target.consumeWeaponProcCounterMagic()) return 0L;
        int damage = Math.max(0, target.getCurrentHp()) / 2;
        if (target instanceof L1PcInstance pc) {
            damage = L1AttackHelper.applyArmorBreak(attacker, pc, false, damage);
            final int skillReduction = pc.hasSkillEffect(L1SkillId.REDUCTION_ARMOR)
                    ? (Math.max(50, pc.getLevel()) - 50) / 5 + 1 : 0;
            final long flat = Math.max(0L, (long) pc.getDamageReductionByArmor() + pc.getDamageReduction());
            damage = Math.clamp((long) damage - skillReduction - flat, 0, Integer.MAX_VALUE);
            damage = (int) (damage * (1.0 - Math.clamp(pc.getImmuneReduction(), 0.0, 1.0)));
        }
        return damage > 0 ? LANDED | MAGIC_DAMAGE_EVENT | Integer.toUnsignedLong(damage) : 0L;
    }

    public static boolean isTargetAdmitted(L1PcInstance attacker, L1Character target) {
        return hasLiveParticipants(attacker, target) && CCreatureSkillMod.CanGetDamageHP(target)
                && !target.hasSkillEffect(L1SkillId.ABSOLUTE_BARRIER);
    }

    private static boolean hasLiveParticipants(L1PcInstance attacker, L1Character target) {
        if (attacker == null || target == null || attacker == target || attacker.isDead() || attacker.getCurrentHp() <= 0
                || target.isDead() || target.getCurrentHp() <= 0) return false;
        if (target instanceof L1PcInstance pc) {
            return !pc.isGhost() && !pc.get_teleport() && !pc.isLogoutStarted()
                    && !pc.isCombatTeammate(attacker);
        }
        return !(target instanceof L1NpcInstance npc) || (!npc.isDestroyed()
                && (!(npc instanceof L1MonsterInstance) || (!dMoveTo.isReturningHome(npc)
                        && npc.getHiddenStatus() == L1NpcInstance.HIDDEN_STATUS_NONE)));
    }

    private static int rollDrain(Definition definition) {
        return GameRandom.nextIntOrFixed(definition.drainMinimum(), definition.drainMaximum());
    }

    private static int rollStaffDrain(int enchant, int effectiveMr) {
        // The cap applies after the inclusive roll: higher enchant increases the frequency of cap hits.
        final int maximum = Math.clamp((long) enchant + 3L, 1, Integer.MAX_VALUE);
        final int amount = Math.min(9, GameRandom.next(1, maximum));
        return GameRandom.isWinning(100, Math.clamp(effectiveMr, 0, 100)) ? amount / 2 : amount;
    }

    private static int resolveDamage(L1PcInstance attacker, L1Character target, Definition definition,
            int effectiveMr, boolean armorCritical, MagicBalance balance) {
        final int minimum = definition.minimumDamage();
        final int maximum = definition.maximumDamage();
        if (definition.kind() == Kind.FIXED) return GameRandom.nextIntOrFixed(minimum, maximum);
        final boolean mindBreak = definition.formula() == Formula.MIND_BREAK;
        if (!mindBreak && definition.formula() != Formula.STAT_SP) {
            throw new IllegalArgumentException("Unsupported variable weapon proc damage formula");
        }
        final int base = mindBreak ? 0 : definition.diceCount() > 0 ? rollDice(definition)
                : GameRandom.next(minimum, maximum);
        final boolean critical = armorCritical || (definition.critical()
                && GameRandom.isWinning(100, CSkillEffect_i_m_attack.characterMagicCriticalChance(attacker)));
        final int damage;
        if (mindBreak) {
            // Displayed SP includes base SP, equipment and skill SP. Exact floor(SP * 3.8).
            final long raw = Math.max(0L, (long) attacker.GetStatSp()) * 38L / 10L;
            damage = Math.clamp(critical ? raw * 3L / 2L : raw, 0, Integer.MAX_VALUE);
        } else {
            final MagicBalance attackBalance = balance == null ? CSkillDB.getInstance().magicBalance() : balance;
            damage = CSkillEffect_i_m_attack.calculate(attackBalance, attacker, target,
                    base, definition.element(), effectiveMr, 100, critical, 0, false);
        }
        return definition.magic() && target instanceof L1PcInstance pc
                ? DamageReductionHelper.applyAllDamageReductions(pc, attacker, false, true, damage)
                : damage;
    }

    private static int rollDice(Definition definition) {
        long total = definition.fixedDamage();
        for (int i = 0; i < definition.diceCount(); i++) {
            total += 1L + GameRandom.nextInt(definition.diceSides());
        }
        return Math.clamp(total, 0, Integer.MAX_VALUE);
    }

}
