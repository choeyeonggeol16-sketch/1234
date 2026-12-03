package l1j.server.server.model.character.combat.attack;

import java.util.ArrayList;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1MonsterInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.effect.poison.DamagePoison;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EffectTarget;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EffectType;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EraseMode;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Formula;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Kind;
import l1j.server.server.model.map.CGeoData;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CIOThreadCallback.WheelTask;
import l1j.server.server.model.world.effect.L1EffectSpawn;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.L1Skills;
import l1j.server.server.utils.GameUtils;

/** Status effects and splash damage that settle after the original hit is accepted. */
final class CWeaponProcSpecial {
    private static final int HOLD_GROUND_EFFECT = 81182;
    private static final int MAX_DURATION_MILLIS = 300_000;

    private CWeaponProcSpecial() {}

    static boolean supportsStatus(Definition definition) {
        final boolean secondary = definition.itemId() == 1012 && definition.kind() == Kind.MP_DRAIN
                && definition.statusBaseChancePercent() > 0;
        if ((definition.kind() != Kind.STATUS && !secondary) || definition.formula() != Formula.RAW_RANGE
                || definition.effectType() != EffectType.SKILL_SOUND
                || definition.delayMillis() != 0 || definition.hitCount() != 1 || definition.areaRadius() != 0
                || definition.critical() || definition.dollEligible() || definition.earringEligible()) return false;
        final int skill = definition.statusSkillId();
        if (definition.effectId() == 0 && skill != L1SkillId.STATUS_POISON) return false;
        final boolean hasInterval = definition.minimumDamage() > 0 && definition.maximumDamage() <= MAX_DURATION_MILLIS;
        final boolean fixedDuration = definition.statusMillis() > 0 && definition.maximumDamage() == 0;
        final boolean rangedDuration = definition.statusMillis() == 0 && hasInterval;
        return switch (definition.itemId()) {
            case 13, 44 -> skill == L1SkillId.STATUS_POISON && hasInterval && definition.statusMillis() > 0
                    && definition.fixedDamage() > 0;
            case 47 -> skill == L1SkillId.SILENCE && (fixedDuration || rangedDuration);
            case 204, 544 -> skill == L1SkillId.STATUS_FREEZE && (fixedDuration || rangedDuration);
            case 603 -> skill == L1SkillId.TURN_UNDEAD && definition.statusMillis() == 0
                    && definition.maximumDamage() == 0;
            case 147, 1010, 1011, 1013, 1014, 505013 -> skill == L1SkillId.DISEASE && fixedDuration;
            case 1012 -> secondary && skill == L1SkillId.DISEASE && fixedDuration;
            default -> false;
        };
    }

    static boolean supportsArea(Definition definition) {
        if (definition.kind() != Kind.AREA || definition.areaRadius() <= 0
                || definition.effectType() != EffectType.SKILL_SOUND || definition.effectId() <= 0
                || definition.delayMillis() != 0 || definition.hitCount() != 1
                || definition.statusSkillId() != 0 || definition.statusMillis() != 0) return false;
        return switch (definition.itemId()) {
            case 203 -> definition.effectTarget() == EffectTarget.TARGET;
            case 203003 -> definition.effectTarget() == EffectTarget.ATTACKER;
            default -> false;
        };
    }

    static void applyArea(L1PcInstance attacker, L1Character primary, Definition definition, int enchant) {
        if (!supportsArea(definition)) return;
        final L1Map terrain = primary.getMap();
        if (terrain == null || attacker.getMap() != terrain || L1WorldMap.getInstance().findMap(terrain.getId()) != terrain) {
            return;
        }
        final CWorld world = CWorld.getInstance();
        final int weaponGeneration = attacker.getWeaponGeneration();
        final L1ItemInstance weapon = attacker.getWeapon();
        final long attackerId = world.smartIdOf(attacker);
        if (weapon == null || attackerId == 0L || weapon.getItem().getEnchantMagic() != definition) return;
        final int terrainRevision = attacker.terrainPublicationRevision();
        final int x;
        final int y;
        if (definition.effectTarget() == EffectTarget.ATTACKER) {
            final long tile = attacker.publishedTileOn(terrain);
            if (tile == CWorldObject.NO_PUBLISHED_TILE) return;
            x = CWorldObject.tileX(tile);
            y = CWorldObject.tileY(tile);
        } else {
            x = primary.getX();
            y = primary.getY();
        }
        final int radius = definition.areaRadius();
        final var origin = new AreaOrigin(attacker, primary instanceof L1PcInstance, weapon, definition, enchant,
                terrain, x, y, attackerId, L1PcInstance.focusWaveLifeOf(attacker), attacker.getSessionStamp(),
                terrainRevision, weaponGeneration);
        final var candidates = new ArrayList<CWorldObject>(16);
        world.getClusterGrid().queryRectangle(terrain, x - radius, y - radius, x + radius, y + radius, candidates);
        final var callback = CIOThreadCallback.getInstance();
        for (int i = 0; i < candidates.size(); i++) {
            if (!(candidates.get(i) instanceof L1Character target) || target == primary || !origin.admits(target)) {
                continue;
            }
            final long targetId = world.smartIdOf(target);
            if (targetId == 0L) continue;
            callback.postCharacterEffectOnOwner(target, new AreaHit(origin, target, targetId,
                    L1PcInstance.focusWaveLifeOf(target), target.terrainPublicationRevision(),
                    target instanceof L1PcInstance pc ? pc.getSessionStamp() : 0));
        }
    }

    static void applyStatus(L1PcInstance attacker, L1Character target, Definition definition, int enchant) {
        if (!supportsStatus(definition) || !definition.allows(enchant)
                || !statusTargetAdmitted(attacker, target, definition.statusSkillId())) return;
        final L1ItemInstance weapon = attacker.getWeapon();
        if (weapon == null || !weapon.isEquipped() || weapon.getItem().getEnchantMagic() != definition
                || weapon.getEnchantLevel() != enchant) return;
        if (target instanceof L1PcInstance) {
            applyStatusFromOwner(attacker, target, definition, enchant);
        } else if (target instanceof L1MonsterInstance monster) {
            final CWorld world = CWorld.getInstance();
            final long attackerId = world.smartIdOf(attacker);
            final long targetId = world.smartIdOf(target);
            if (attackerId == 0L || targetId == 0L) return;
            CIOThreadCallback.getInstance().postCharacterEffectOnOwner(monster,
                    new MonsterStatus(attacker, monster, weapon, definition, enchant, attackerId, targetId));
        }
    }

    private static boolean statusTargetAdmitted(L1PcInstance attacker, L1Character target, int skill) {
        if (!CEnchantedWeaponMagic.isTargetAdmitted(attacker, target) || attacker.isLogoutStarted()
                || attacker.isGhost() || attacker.get_teleport() || attacker.getMap() != target.getMap()) return false;
        if (skill != L1SkillId.DISEASE && target.hasSkillEffect(skill)) return false;
        if (skill == L1SkillId.STATUS_POISON && !DamagePoison.canApply(target)) return false;
        if (skill == L1SkillId.TURN_UNDEAD) {
            if (!(target instanceof L1MonsterInstance monster) || monster.getNpcTemplate() == null
                    || !monster.getNpcTemplate().get_IsTU()
                    || attacker.getMapId() == 15403 || attacker.getMapId() == 15430) return false;
            final int undead = monster.getNpcTemplate().get_undead();
            if (undead != 1 && undead != 3) return false;
        }
        if (target instanceof L1PcInstance pc) {
            return attacker.getZoneType() != 1 && pc.getZoneType() != 1 && !pc.checkNonPvP(pc, attacker);
        }
        // The managed Disease modifiers and retirement are implemented for player targets only.
        return skill != L1SkillId.DISEASE && target instanceof L1MonsterInstance monster
                && !CAttackAction.isSpecialNpcImmune(attacker, monster)
                && !L1AttackHelper.isSafeZoneAttackBlocked(attacker, target);
    }

    private static void applyStatusFromOwner(L1PcInstance attacker, L1Character target, Definition definition,
            int enchant) {
        final int skill = definition.statusSkillId();
        if (!statusTargetAdmitted(attacker, target, skill)) return;
        final int stat = CEnchantedWeaponMagic.stat(attacker, definition.chanceStat());
        final boolean secondary = definition.statusBaseChancePercent() > 0;
        final int chance = secondary ? definition.statusChancePercent(enchant, stat)
                : definition.chancePercent(enchant, stat);
        if (chance <= 0) return;
        final int mr = definition.eraseMode() == EraseMode.MR ? target.GetMDefendBySkill() : target.GetMDefend();
        final boolean won = definition.magic() || secondary ? GameUtils.isMagicSuccess(attacker, target, chance, mr)
                : GameRandom.isWinning(100, chance);
        if (!won || ((definition.counterMagic() || secondary) && target.consumeWeaponProcCounterMagic())) return;
        final int duration = skill == L1SkillId.TURN_UNDEAD ? 0 : durationMillis(attacker, target, definition);
        if (duration <= 0 && skill != L1SkillId.TURN_UNDEAD) return;
        if (definition.eraseMode() != EraseMode.NONE && !secondary) target.consumeWeaponProcErase();
        if (skill == L1SkillId.TURN_UNDEAD) {
            if (!(target instanceof L1MonsterInstance monster)
                    || !monster.receiveItemTriggerHit(attacker, monster.getCurrentHp(), 0L)) return;
        } else if (skill == L1SkillId.STATUS_POISON) {
            if (!DamagePoison.doInfection(attacker, target, duration, definition.fixedDamage(), false,
                    definition.statusMillis())) return;
        } else if (skill == L1SkillId.DISEASE && target instanceof L1PcInstance pc) {
            CSkillInfo.applyFixedModifierFromOwner(pc, skill);
            pc.skillEffectRefreshFromOwner(skill, duration);
            SC_OwnCharAttrDef.send(pc);
        } else {
            target.skillEffectSetFromOwner(skill, duration);
        }
        if (skill == L1SkillId.STATUS_FREEZE) {
            if (target instanceof L1PcInstance pc) SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, true);
            L1EffectSpawn.getInstance().spawnEffect(HOLD_GROUND_EFFECT, duration,
                    target.getX(), target.getY(), target.getMapId());
        }
        if (definition.effectId() > 0) SC_SkillSound.sendAndBroadcast(target, definition.effectId());
    }

    private static int durationMillis(L1PcInstance attacker, L1Character target, Definition definition) {
        if (definition.maximumDamage() == 0) return definition.statusMillis();
        final int base = GameRandom.nextIntOrFixed(definition.minimumDamage(), definition.maximumDamage());
        final double resisted = GameUtils.getAttrDamage((double) base, resistance(target, definition.element()));
        final int stat = CEnchantedWeaponMagic.stat(attacker, definition.damageStat());
        final double scaled = resisted + resisted * stat * definition.damageStatWeightPercent() * 0.01;
        return (int) Math.clamp(scaled, 0, MAX_DURATION_MILLIS);
    }

    private static int resistance(L1Character target, int element) {
        if (!target.IsResistanceActive()) return 0;
        return switch (element) {
            case L1Skills.ATTR_EARTH -> target.GetEarthResist();
            case L1Skills.ATTR_FIRE -> target.GetFireResist();
            case L1Skills.ATTR_WATER -> target.GetWaterResist();
            case L1Skills.ATTR_WIND -> target.GetWindResist();
            default -> 0;
        };
    }

    private record AreaOrigin(L1PcInstance attacker, boolean admitsPlayers, L1ItemInstance weapon,
            Definition definition, int enchant, L1Map terrain, int x, int y, long attackerId, long life,
            int session, int terrainRevision, int weaponGeneration) {
        private boolean isCurrent() {
            return attacker.getMap() == terrain && !attacker.isLogoutStarted() && !attacker.isGhost()
                    && !attacker.get_teleport() && attacker.getWeapon() == weapon && weapon.isEquipped()
                    && weapon.getEnchantLevel() == enchant && life == L1PcInstance.focusWaveLifeOf(attacker)
                    && session == attacker.getSessionStamp() && terrainRevision == attacker.terrainPublicationRevision()
                    && weaponGeneration == attacker.getWeaponGeneration()
                    && CWorld.getInstance().findObjectBySmartId(attackerId) == attacker
                    && L1WorldMap.getInstance().findMap(terrain.getId()) == terrain;
        }

        private boolean admits(L1Character target) {
            if (!CEnchantedWeaponMagic.isTargetAdmitted(attacker, target) || target.getMap() != terrain
                    || target.getZoneType() == 1) return false;
            final int targetX = target.getX();
            final int targetY = target.getY();
            if (GameUtils.getDistance(x, y, targetX, targetY) > definition.areaRadius()
                    || !CGeoData.CanSee(terrain, x, y, targetX, targetY, false)) return false;
            if (target instanceof L1PcInstance pc) {
                final int clan = attacker.getClanid();
                final var party = attacker.getParty();
                return admitsPlayers && attacker.getZoneType() != 1 && !pc.checkNonPvP(pc, attacker)
                        && (clan == 0 || clan != pc.getClanid()) && (party == null || party != pc.getParty());
            }
            return target instanceof L1MonsterInstance monster && !CAttackAction.isSpecialNpcImmune(attacker, monster)
                    && !L1AttackHelper.isSafeZoneAttackBlocked(attacker, monster);
        }
    }

    /** Secondary targets resolve their own wards and HP exactly once, on their owners. */
    private record AreaHit(AreaOrigin origin, L1Character target, long targetId, long life,
            int terrainRevision, int session) implements WheelTask {
        @Override public boolean isCancelled() {
            return !origin.isCurrent() || life != L1PcInstance.focusWaveLifeOf(target)
                    || terrainRevision != target.terrainPublicationRevision()
                    || (target instanceof L1PcInstance pc && pc.getSessionStamp() != session)
                    || CWorld.getInstance().findObjectBySmartId(targetId) != target || !origin.admits(target);
        }

        @Override public void run() {
            // This is an immediate mailbox task and is never scheduled on a timer.
        }

        @Override public void runOnController(L1PcInstance actor) { apply(actor); }
        @Override public void runOnNpc(L1NpcInstance actor) { apply(actor); }

        private void apply(L1Character actor) {
            if (actor != target || isCancelled()) return;
            CWeaponProcHit.settleAreaSecondary(origin.attacker, target, origin.definition, origin.enchant);
        }
    }

    /** Only successful rolls on an NPC need a handoff to its existing owner. */
    private static final class MonsterStatus implements WheelTask {
        private final L1PcInstance attacker;
        private final L1MonsterInstance target;
        private final L1ItemInstance weapon;
        private final Definition definition;
        private final int enchant;
        private final long attackerId;
        private final long targetId;
        private final long attackerLife;
        private final long targetLife;
        private final int session;
        private final int attackerTerrain;
        private final int targetTerrain;
        private final int weaponGeneration;
        private final L1Map terrain;

        MonsterStatus(L1PcInstance attacker, L1MonsterInstance target, L1ItemInstance weapon,
                Definition definition, int enchant, long attackerId, long targetId) {
            this.attacker = attacker;
            this.target = target;
            this.weapon = weapon;
            this.definition = definition;
            this.enchant = enchant;
            this.attackerId = attackerId;
            this.targetId = targetId;
            attackerLife = L1PcInstance.focusWaveLifeOf(attacker);
            targetLife = L1PcInstance.focusWaveLifeOf(target);
            session = attacker.getSessionStamp();
            attackerTerrain = attacker.terrainPublicationRevision();
            targetTerrain = target.terrainPublicationRevision();
            weaponGeneration = attacker.getWeaponGeneration();
            terrain = attacker.getMap();
        }

        @Override public boolean isCancelled() {
            if (terrain == null || attacker.getSessionStamp() != session || attacker.getMap() != terrain
                    || target.getMap() != terrain || attacker.terrainPublicationRevision() != attackerTerrain
                    || target.terrainPublicationRevision() != targetTerrain || attacker.getWeapon() != weapon
                    || attacker.getWeaponGeneration() != weaponGeneration
                    || !weapon.isEquipped() || weapon.getEnchantLevel() != enchant
                    || attackerLife != L1PcInstance.focusWaveLifeOf(attacker)
                    || targetLife != L1PcInstance.focusWaveLifeOf(target)
                    || !statusTargetAdmitted(attacker, target, definition.statusSkillId())) return true;
            final CWorld world = CWorld.getInstance();
            return world.findObjectBySmartId(attackerId) != attacker || world.findObjectBySmartId(targetId) != target
                    || L1WorldMap.getInstance().findMap(terrain.getId()) != terrain;
        }

        @Override public void run() {
            // This is an immediate mailbox task and is never scheduled on a timer.
        }

        @Override public void runOnNpc(L1NpcInstance npc) {
            if (npc == target && !isCancelled()) applyStatusFromOwner(attacker, target, definition, enchant);
        }
    }
}
