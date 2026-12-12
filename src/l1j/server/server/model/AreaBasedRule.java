package l1j.server.server.model;

import l1j.server.Config;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.character.skill.helper.SkillUseHelper;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.world.residence.L1HouseLocation;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.packets.Protocol.MainServer.PlaySupport.ClientAutomationSession;

/** Applies the existing region policy to live map and siege data. */
public final class AreaBasedRule {
    public static final int NORMAL_ZONE = 0;
    public static final int SAFETY_ZONE = 1;
    public static final int COMBAT_ZONE = -1;
    public static final int MARKET_MAP_ID = 800;

    private AreaBasedRule() {}

    public static boolean isMarketMap(int mapId) {
        return mapId == MARKET_MAP_ID;
    }

    public static int zoneType(L1Character actor) {
        if (isRawSafetyTile(actor)) {
            return actor.getMapId() == 5153 ? COMBAT_ZONE : SAFETY_ZONE;
        }
        return isRawCombatTile(actor) ? COMBAT_ZONE : NORMAL_ZONE;
    }

    public static boolean isRawSafetyTile(L1Character actor) {
        return isRawSafetyTile(actor.getMap(), actor.getX(), actor.getY());
    }

    public static boolean isRawSafetyTile(L1Map map, int x, int y) {
        return map.isSafetyZone(x, y);
    }

    private static boolean isRawCombatTile(L1Character actor) {
        return actor.getMap().isCombatZone(actor.getX(), actor.getY());
    }

    public static boolean isSafetyZone(L1Character actor) {
        return actor.getZoneType() == SAFETY_ZONE;
    }

    public static boolean eitherInSafetyZone(L1Character first, L1Character second) {
        return isSafetyZone(first) || isSafetyZone(second);
    }

    public static boolean isInCastleArea(L1Character actor) {
        return L1CastleLocation.getCastleIdByArea(actor) != 0;
    }

    public static boolean isInActiveSiege(L1Character actor) {
        return isActiveSiege(L1CastleLocation.getCastleIdByArea(actor));
    }

    public static boolean isActiveSiege(int castleId) {
        return castleId != 0 && CCastleSiegeManager.getInstance().isNowWar(castleId);
    }

    public static boolean isInSameActiveSiege(L1PcInstance pc, L1PcInstance target) {
        final int castleId = L1CastleLocation.getCastleIdByArea(pc);
        final int targetCastleId = L1CastleLocation.getCastleIdByArea(target);
        return castleId == targetCastleId && isActiveSiege(castleId);
    }

    public static boolean blocksAttackFromSafetyZone(L1PcInstance attacker, L1Character target) {
        if (attacker == null || target == null) return false;
        final int attackerZone = attacker.getZoneType();
        final int targetZone = target.getZoneType();
        return attackerZone == SAFETY_ZONE && (targetZone == NORMAL_ZONE || targetZone == COMBAT_ZONE);
    }

    public static boolean blocksFollowerHitInSafetyZone(L1Character attacker, L1PcInstance target) {
        return attacker != null && target != null && isSafetyZone(target) && isPlayerFollower(attacker);
    }

    public static boolean isPlayerFollower(L1Character actor) {
        return actor instanceof L1SummonInstance || actor instanceof L1CompanionInstance;
    }

    /** The receiver supplies the raw combat tile for the legacy non-PvP check. */
    public static boolean blocksNonPvP(L1PcInstance receiver, L1PcInstance pc, L1Character target) {
        final L1PcInstance targetPlayer = playerResponsibleFor(target);
        if (targetPlayer == null || Config.ALT_NONPVP || isRawCombatTile(receiver)) return false;

        final L1Clan clan = pc.getClan();
        final L1Clan targetClan = targetPlayer.getClan();
        if (clan != null && targetClan != null) {
            final War war = clan.getCurrentWar();
            final War targetWar = targetClan.getCurrentWar();
            if (war != null && targetWar != null && war.equals(targetWar)) return false;
        }
        return !(target instanceof L1PcInstance player && receiver.isInWarAreaAndWarTime(pc, player));
    }

    public static L1PcInstance playerResponsibleFor(L1Character actor) {
        if (actor instanceof L1PcInstance pc) return pc;
        if (actor instanceof L1CompanionInstance companion) return companion.get_master();
        if (actor instanceof L1SummonInstance summon) return (L1PcInstance) summon.getMaster();
        return null;
    }

    public static boolean blocksPcWeaponHit(L1PcInstance attacker, L1PcInstance target) {
        return eitherInSafetyZone(attacker, target) || target.checkNonPvP(target, attacker);
    }

    public static boolean blocksHostileSkill(L1PcInstance player, L1Character target) {
        return isSafetyZone(player) || (target != null
                && (isSafetyZone(target) || player.checkNonPvP(player, target)));
    }

    public static boolean blocksSkillInCastleArea(L1PcInstance pc, int skillId) {
        return isInCastleArea(pc) && SkillUseHelper.isBlockedInCastleWar(skillId);
    }

    public static boolean blocksSkillOnSafetyTile(L1PcInstance pc, int skillId) {
        final L1Map map = pc.getMap();
        return map != null && isRawSafetyTile(map, pc.getX(), pc.getY())
                && SkillUseHelper.isBlockedInSafetyZone(skillId);
    }

    public static boolean allowsGuiltyFlag(L1PcInstance target, L1PcInstance attacker, L1PcInstance siegeActor) {
        return target.getZoneType() == NORMAL_ZONE && attacker.getZoneType() == NORMAL_ZONE
                && !siegeActor.isInWarArea();
    }

    public static boolean exemptsExperienceDeathPenalty(L1PcInstance pc) {
        if (pc.getMapId() == 13005) return true;
        final int zone = pc.getZoneType();
        return zone == SAFETY_ZONE || zone == COMBAT_ZONE;
    }

    public static boolean isDeathPenaltyEnabled(L1Character actor) {
        return actor.getMap().isEnabledDeathPenalty();
    }

    /** Legacy travel consumables and commands allow the ordinary GM override. */
    public static boolean canEscapeOrGm(L1PcInstance pc) {
        return pc.getMap().isEscapable() || pc.isGm();
    }

    /** Bookmark and random teleport keep the player restrictions during client PSS. */
    public static boolean canBypassTeleportMapRestrictions(L1PcInstance pc) {
        if (pc == null || !pc.isGm()) return false;
        final var client = pc.getNetConnection();
        final var session = client == null ? null : client.getAutomationSession();
        return client == null || !client.requiresPlayerTeleportRules()
                && (session == null || session == ClientAutomationSession.SERVER);
    }

    public static boolean canEscapeWithTeleportRules(L1PcInstance pc) {
        return pc.getMap().isEscapable() || canBypassTeleportMapRestrictions(pc);
    }

    public static int randomTeleportTowerBase(int mapId) {
        if (mapId >= 101 && mapId <= 110) return 101;
        if (mapId >= 12852 && mapId <= 12861) return 12852;
        return 0;
    }

    public static boolean isRestrictedRandomTeleportMap(int mapId) {
        return mapId >= 1708 && mapId <= 1709;
    }

    public static boolean canRandomTeleportByMap(L1PcInstance pc, L1Map map) {
        return map.isTeleportable() || canBypassTeleportMapRestrictions(pc);
    }

    public static boolean canUseItemsHere(L1PcInstance pc) {
        return pc.getMap().isUsableItem();
    }

    public static boolean isSpecialReturnRestrictedMap(int mapId) {
        return switch (mapId) {
            case 3, 1712, 7783, 12146, 12147, 12148, 12149, 12150, 12152, 12153,
                    12154, 12257, 12258, 12358, 13004 -> true;
            default -> false;
        };
    }

    public static boolean canMarkCurrentLocation(L1PcInstance pc) {
        return pc.getMap() != null && (pc.isGm()
                || pc.getMap().isMarkable() && !isRestrictedBookmarkArea(pc.getX(), pc.getY(), pc.getMapId()));
    }

    private static boolean isRestrictedBookmarkArea(int x, int y, int mapId) {
        if (L1CastleLocation.checkInAllWarArea(x, y, (short) mapId)
                || L1HouseLocation.isInHouse(x, y, (short) mapId)) return true;
        if (mapId == 4) {
            return containsBookmarkTile(x, y, 33514, 33809, 32216, 32457)
                    || containsBookmarkTile(x, y, 34280, 34287, 33103, 33492)
                    || containsBookmarkTile(x, y, 33464, 33532, 32839, 32878)
                    || containsBookmarkTile(x, y, 34207, 34287, 33097, 33515)
                    || containsBookmarkTile(x, y, 33261, 33266, 32397, 32405)
                    || containsBookmarkTile(x, y, 33331, 33339, 32432, 32440)
                    || containsBookmarkTile(x, y, 33388, 33396, 32340, 32348)
                    || containsBookmarkTile(x, y, 33449, 33473, 32324, 32347)
                    || containsBookmarkTile(x, y, 33470, 33530, 33177, 33231)
                    || containsBookmarkTile(x, y, 32707, 32826, 33117, 33229);
        }
        return mapId == 430 || mapId == 15430;
    }

    private static boolean containsBookmarkTile(int x, int y, int minX, int maxX, int minY, int maxY) {
        return x >= minX && x <= maxX && y >= minY && y <= maxY;
    }
}
