package l1j.server.server.model.character.combat.attack;

import l1j.server.server.model.AreaBasedRule;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorldObject;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CMonster;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.CCreature;
import l1j.server.server.model.character.action.CAttackAction;
import l1j.server.server.model.character.effect.poison.DamagePoison;
import l1j.server.server.model.character.skill.CSkillInfo;
import l1j.server.server.model.character.skill.CSkillId;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.Definition;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EffectTarget;
import l1j.server.server.model.item.proc.CWeaponEnchantMagic.EraseMode;
import l1j.server.server.model.map.CGeoData;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_OwnCharAttrDef;
import l1j.server.server.model.network.core.sc.packet.SC_Paralysis;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.world.effect.CEffectSpawn;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.utils.GameUtils;

/** Status effects and splash damage that settle after the original hit is accepted. */
public final class CWeaponProcSpecial {
    private static final int HOLD_GROUND_EFFECT = 81182;

    private CWeaponProcSpecial() {}

    static void applyArea(User attacker, CCreature primary, Definition definition, int enchant) {
        final CMap terrain = primary.getMap();
        if (terrain == null || attacker.getMap() != terrain || CWorldMap.getInstance().findMap(terrain.getId()) != terrain) {
            return;
        }
        final CWorld world = CWorld.getInstance();
        final int weaponGeneration = attacker.getWeaponGeneration();
        final CItem weapon = attacker.getWeapon();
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
        final boolean admitsPlayers = primary instanceof User;
        final long attackerLife = User.focusWaveLifeOf(attacker);
        final int attackerSession = attacker.getSessionStamp();
        final var grid = world.getClusterGrid();
        final var candidates = grid.borrowRectangle(terrain, x - radius, y - radius, x + radius, y + radius);
        try {
            for (int i = 0; i < candidates.size(); i++) {
                if (!(candidates.get(i) instanceof CCreature target) || target == primary
                        || !admitsAreaTarget(attacker, admitsPlayers, definition, terrain, x, y, target)) continue;
                final long targetId = world.smartIdOf(target);
                if (targetId == 0L) continue;
                final long targetLife = User.focusWaveLifeOf(target);
                final int targetTerrain = target.terrainPublicationRevision();
                final int targetSession = target instanceof User pc ? pc.getSessionStamp() : 0;
                CEnchantedWeaponMagic.postAreaImpact(attacker, target, weapon, definition, enchant,
                        terrain, x, y, admitsPlayers, attackerId, targetId, attackerLife, targetLife,
                        attackerSession, targetSession, terrainRevision, targetTerrain, weaponGeneration);
            }
        } finally {
            grid.releaseNearby(candidates);
        }
    }

    static void applyStatus(User attacker, CCreature target, Definition definition, int enchant) {
        if (!definition.allows(enchant)
                || !statusTargetAdmitted(attacker, target, definition.statusSkillId())) return;
        final CItem weapon = attacker.getWeapon();
        if (weapon == null || !weapon.isEquipped() || weapon.getItem().getEnchantMagic() != definition
                || weapon.getEnchantLevel() != enchant) return;
        if (target instanceof User) {
            applyStatusFromOwner(attacker, target, definition, enchant, false);
        } else if (target instanceof CMonster monster) {
            final CWorld world = CWorld.getInstance();
            final long attackerId = world.smartIdOf(attacker);
            final long targetId = world.smartIdOf(target);
            if (attackerId == 0L || targetId == 0L || !rollStatus(definition, enchant)) return;
            // Capture exactly the same admission snapshot as the old owner task.
            final long attackerLife = User.focusWaveLifeOf(attacker);
            final long targetLife = User.focusWaveLifeOf(target);
            final int session = attacker.getSessionStamp();
            final int attackerTerrain = attacker.terrainPublicationRevision();
            final int targetTerrain = target.terrainPublicationRevision();
            final int weaponGeneration = attacker.getWeaponGeneration();
            final CMap terrain = attacker.getMap();
            if (isNpcStatusCancelled(attacker, monster, weapon, definition, enchant,
                    attackerId, targetId, attackerLife, targetLife, session,
                    attackerTerrain, targetTerrain, weaponGeneration, terrain) || monster.isDestroyed()) return;

            final CNPCServer server = CNPCServer.getInstance();
            if (server.isOwnerThread(monster)) {
                applyNpcStatusFromOwner(attacker, monster, weapon, definition, enchant,
                        attackerId, targetId, attackerLife, targetLife, session,
                        attackerTerrain, targetTerrain, weaponGeneration, terrain);
            } else {
                // Same NPC mailbox and admission policy, but no temporary WheelTask.
                server.postNpcWeaponStatus(monster, attacker, weapon, definition, enchant,
                        attackerId, targetId, attackerLife, targetLife, session,
                        attackerTerrain, targetTerrain, weaponGeneration, terrain);
            }
        }
    }

    private static boolean statusTargetAdmitted(User attacker, CCreature target, int skill) {
        if (!CEnchantedWeaponMagic.isTargetAdmitted(attacker, target) || attacker.isLogoutStarted()
                || attacker.isGhost() || attacker.get_teleport() || attacker.getMap() != target.getMap()) return false;
        if (skill != CSkillId.DISEASE && target.hasSkillEffect(skill)) return false;
        if (skill == CSkillId.STATUS_POISON && !DamagePoison.canApply(target)) return false;
        if (skill == CSkillId.TURN_UNDEAD) {
            if (!(target instanceof CMonster monster) || monster.getNpcTemplate() == null
                    || !monster.getNpcTemplate().get_IsTU()
                    || attacker.getMapId() == 15403 || attacker.getMapId() == 15430) return false;
            final int undead = monster.getNpcTemplate().get_undead();
            if (undead != 1 && undead != 3) return false;
        }
        if (target instanceof User pc) {
            return !AreaBasedRule.blocksPcWeaponHit(attacker, pc);
        }
        // The managed Disease modifiers and retirement are implemented for player targets only.
        return skill != CSkillId.DISEASE && target instanceof CMonster monster
                && !CAttackAction.isSpecialNpcImmune(attacker, monster)
                && !CAttackHelper.isSafeZoneAttackBlocked(attacker, target);
    }

    private static boolean rollStatus(Definition definition, int enchant) {
        final int chance = definition.statusBaseChancePercent() > 0
                ? definition.statusChancePercent(enchant) : definition.chancePercent(enchant);
        return GameRandom.isWinning(100, chance);
    }

    private static void applyStatusFromOwner(User attacker, CCreature target, Definition definition,
            int enchant, boolean chanceAccepted) {
        final int skill = definition.statusSkillId();
        if (!statusTargetAdmitted(attacker, target, skill)) return;
        final boolean secondary = definition.statusBaseChancePercent() > 0;
        if ((!chanceAccepted && !rollStatus(definition, enchant))
                || ((definition.counterMagic() || secondary) && target.consumeWeaponProcCounterMagic())) return;
        final int duration = skill == CSkillId.TURN_UNDEAD ? 0 : durationMillis(definition);
        if (duration <= 0 && skill != CSkillId.TURN_UNDEAD) return;
        if (definition.eraseMode() != EraseMode.NONE && !secondary) target.consumeWeaponProcErase();
        if (skill == CSkillId.TURN_UNDEAD) {
            if (!(target instanceof CMonster monster)
                    || !monster.receiveItemTriggerHit(attacker, monster.getCurrentHp(), 0L)) return;
        } else if (skill == CSkillId.STATUS_POISON) {
            if (!DamagePoison.doInfection(attacker, target, definition.poisonIntervalMillis(),
                    definition.fixedDamage(), false, duration)) return;
        } else if (skill == CSkillId.DISEASE && target instanceof User pc) {
            CSkillInfo.applyFixedModifierFromOwner(pc, skill);
            pc.skillEffectRefreshFromOwner(skill, duration);
            SC_OwnCharAttrDef.send(pc);
        } else {
            target.skillEffectSetFromOwner(skill, duration);
        }
        if (skill == CSkillId.STATUS_FREEZE) {
            if (target instanceof User pc) SC_Paralysis.send(pc, SC_Paralysis.TYPE_BIND, true);
            CEffectSpawn.getInstance().spawnEffect(HOLD_GROUND_EFFECT, duration,
                    target.getX(), target.getY(), target.getMapId());
        }
        if (definition.effectId() > 0) SC_SkillSound.sendAndBroadcast(target, definition.effectId());
    }

    private static int durationMillis(Definition definition) {
        if (definition.statusMaxMillis() == 0) return definition.statusMillis();
        return GameRandom.nextIntOrFixed(definition.statusMinMillis(), definition.statusMaxMillis());
    }

    static boolean admitsAreaTarget(User attacker, boolean admitsPlayers, Definition definition,
            CMap terrain, int x, int y, CCreature target) {
        if (!CEnchantedWeaponMagic.isTargetAdmitted(attacker, target) || target.getMap() != terrain
                || AreaBasedRule.isSafetyZone(target)) return false;
        final int targetX = target.getX();
        final int targetY = target.getY();
        if (GameUtils.getDistance(x, y, targetX, targetY) > definition.areaRadius()
                || !CGeoData.CanSee(terrain, x, y, targetX, targetY, false)) return false;
        if (target instanceof User pc) {
            final int clan = attacker.getClanid();
            final var party = attacker.getParty();
            return admitsPlayers && !AreaBasedRule.isSafetyZone(attacker) && !pc.checkNonPvP(pc, attacker)
                    && (clan == 0 || clan != pc.getClanid()) && (party == null || party != pc.getParty());
        }
        return target instanceof CMonster monster && !CAttackAction.isSpecialNpcImmune(attacker, monster)
                && !CAttackHelper.isSafeZoneAttackBlocked(attacker, monster);
    }

    private static boolean isNpcStatusCancelled(User attacker, CMonster target,
            CItem weapon, Definition definition, int enchant, long attackerId, long targetId,
            long attackerLife, long targetLife, int session, int attackerTerrain, int targetTerrain,
            int weaponGeneration, CMap terrain) {
        if (terrain == null || attacker.getSessionStamp() != session || attacker.getMap() != terrain
                || target.getMap() != terrain || attacker.terrainPublicationRevision() != attackerTerrain
                || target.terrainPublicationRevision() != targetTerrain || attacker.getWeapon() != weapon
                || attacker.getWeaponGeneration() != weaponGeneration
                || !weapon.isEquipped() || weapon.getEnchantLevel() != enchant
                || attackerLife != User.focusWaveLifeOf(attacker)
                || targetLife != User.focusWaveLifeOf(target)
                || !statusTargetAdmitted(attacker, target, definition.statusSkillId())) return true;
        final CWorld world = CWorld.getInstance();
        return world.findObjectBySmartId(attackerId) != attacker || world.findObjectBySmartId(targetId) != target
                || CWorldMap.getInstance().findMap(terrain.getId()) != terrain;
    }

    /** NPC owner-only completion of an already successful roll; never roll twice. */
    public static void applyNpcStatusFromOwner(User attacker, CMonster target,
            CItem weapon, Definition definition, int enchant, long attackerId, long targetId,
            long attackerLife, long targetLife, int session, int attackerTerrain, int targetTerrain,
            int weaponGeneration, CMap terrain) {
        if (!isNpcStatusCancelled(attacker, target, weapon, definition, enchant,
                attackerId, targetId, attackerLife, targetLife, session,
                attackerTerrain, targetTerrain, weaponGeneration, terrain)) {
            applyStatusFromOwner(attacker, target, definition, enchant, true);
        }
    }
}
