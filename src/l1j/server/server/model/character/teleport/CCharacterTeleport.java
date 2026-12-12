package l1j.server.server.model.character.teleport;

import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.character.fishing.CFishingController;
import l1j.server.server.model.Instance.L1CompanionInstance;
import l1j.server.server.model.Instance.L1DollInstance;
import l1j.server.server.model.Instance.L1NpcInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.Instance.L1SummonInstance;
import l1j.server.server.model.Instance.L1SupportInstance;
import l1j.server.server.model.L1Character;
import l1j.server.server.model.L1HauntedHouse;
import l1j.server.server.model.L1Location;
import l1j.server.server.model.CParty;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CWorld.TeleportResult;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.character.action.CMoveAction;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.character.companion.instance.CompanionTeleportHandler;
import l1j.server.server.model.character.experience.amplifier.ExpAmplifierLoader;
import l1j.server.server.model.character.skill.L1SkillId;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.sc.packet.SC_ActionUI;
import l1j.server.server.model.network.core.sc.packet.SC_CharVisualUpdate;
import l1j.server.server.model.network.core.sc.packet.SC_InventoryIcon;
import l1j.server.server.model.network.core.sc.packet.SC_Liquor;
import l1j.server.server.model.network.core.sc.packet.SC_NPCTalkReturn;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_PinkName;
import l1j.server.server.model.network.core.sc.packet.SC_RemoveObject;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_WorldPutObject;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.npc.ai.CNPCServer;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.world.siege.CCastleSiegeManager;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_MAP_ID;
import l1j.server.server.packets.Protocol.MainServer.Proto.SC_WORLD_PUT_OBJECT_NOTI;
import l1j.server.server.utils.CommonUtil;
import l1j.server.server.utils.GameUtils;

public final class CCharacterTeleport {
    private static final Logger LOG = Logger.getLogger(CCharacterTeleport.class.getName());

    private CCharacterTeleport() {}

    /** The caller captures this terrain and its lease when admitting the request. */
    public static boolean isDestination(L1Character actor, int x, int y, L1Map map) {
        return map != null && (map.isInMap(x, y) || actor instanceof L1PcInstance pc && pc.isGm());
    }

    /** Runs on the player completion path with the original destination pinned. */
    public static boolean OnTeleport(L1PcInstance pc, int x, int y, L1Map destination, boolean immediateEffect) {
        return completeTeleport(pc, x, y, destination, immediateEffect, -1);
    }

    public static boolean onRaidRecall(L1PcInstance pc, L1Map destination, int bossX, int bossY, int heading) {
        return (heading & ~7) == 0 && completeTeleport(pc, bossX, bossY, destination, false, heading);
    }

    private static boolean completeTeleport(L1PcInstance pc, int x, int y, L1Map destination,
            boolean immediateEffect, int raidRecallHeading) {
        if (!isDestination(pc, x, y, destination)) return false;
        final L1Map previous = pc.getMap();
        final int oldMap = pc.getMapId(), oldX = pc.getX(), oldY = pc.getY();
        final var world = CWorld.getInstance();
        final List<L1PcInstance> oldViewers = world.borrowVisiblePlayerFast(pc, Config.PC_RECOGNIZE_RANGE);
        boolean moved = false;
        boolean clientMapReady = false;
        try {
            final boolean landed = raidRecallHeading < 0 ? findPlayerLanding(pc, x, y, destination, true)
                    : findRaidRecallLanding(pc, destination, x, y, raidRecallHeading, true);
            if (!landed) return false;
            moved = true;
            if (previous != destination) CInstantZone.LeaveZoneWithoutTeleport(pc, previous);
            pc.getCreatureController().ResetAfterTeleport();
            pc.ApplyTeleportClanBuff(pc.getMapId());
            if (immediateEffect) {
                if (pc.isFishing())
                    CFishingController.getInstance().EndFishing(pc);
                long sound = SC_SkillSound.pack(pc.getId(), 169);
                SC_SkillSound.sendPacked(pc, sound);
                try (var shared = new CAsyncSendConstBuffer(SC_SkillSound.nativeWriter(pc.getId(), 169),
                        Integer.MIN_VALUE, Integer.MAX_VALUE)) {
                    for (L1PcInstance viewer : oldViewers) {
                        if (viewer != pc && viewer.getNetConnection() != null)
                            shared.send(viewer.getNetConnection(), viewer.getId());
                    }
                }
            }
            final boolean restoreGroundSight = pc.suspendGroundSight();
            clearOldViewers(pc, oldViewers);
            if (!SC_MAP_ID.sendCreate(pc, destination.getBaseMapId(), destination.isUnderwater()))
                throw new IllegalStateException("Teleport map packet not accepted");
            ExpAmplifierLoader.getInstance().set(pc);
            updateEssentialState(pc);
            refreshVisibility(pc, oldMap, oldX, oldY, restoreGroundSight);
            clientMapReady = true;
            syncBuffsAndEffects(pc);
            processCompanions(pc, destination);
            processMapContentLogic(pc, oldMap, pc.getMapId());
            return true;
        } catch (RuntimeException failure) {
            LOG.log(Level.SEVERE, "Teleport synchronization failed for player " + pc.getId(), failure);
            return moved;
        } finally {
            world.releaseVisiblePlayerFast(oldViewers);
            if (moved && !clientMapReady) {
                final var client = pc.getNetConnection();
                if (client != null && client.isConnected()) client.kick();
            }
        }
    }

    private static final int LANDING_RADIUS = 8;
    private static final WorldCollisionHash COLLISION = WorldCollisionHash.getInstance();

    public static boolean hasRaidRecallLanding(L1PcInstance pc, L1Map map, int bossX, int bossY, int heading) {
        return (heading & ~7) == 0 && findRaidRecallLanding(pc, map, bossX, bossY, heading, false);
    }

    private static boolean findRaidRecallLanding(L1PcInstance pc, L1Map map, int bossX, int bossY,
            int heading, boolean claim) {
        // Claiming takes the world object lock. Door updates take that lock
        // before the terrain monitor, so do not hold the terrain monitor here.
        return tryRaidRecallLanding(pc, map, bossX, bossY, heading, claim)
                || tryRaidRecallLanding(pc, map, bossX, bossY, (heading + 1) & 7, claim)
                || tryRaidRecallLanding(pc, map, bossX, bossY, (heading + 7) & 7, claim);
    }

    private static boolean tryRaidRecallLanding(L1PcInstance pc, L1Map map, int bossX, int bossY,
            int heading, boolean claim) {
        final int x = bossX + GameUtils.HEADING_TABLE_X[heading], y = bossY + GameUtils.HEADING_TABLE_Y[heading];
        if (!CMoveAction.canWalkTile(map, heading, bossX, bossY, x, y)
                || !canStandAndLeave(pc, map, x, y, (heading + 4) & 7, false)) return false;
        final var world = CWorld.getInstance();
        return claim ? world.tryRaidRecallTile(pc, x, y, map) == TeleportResult.MOVED
                : world.canClaimRaidRecallTile(pc, x, y, map);
    }

    private static boolean canStandAndLeave(L1PcInstance pc, L1Map map, int x, int y,
            int excludedHeading, boolean ignoreCreatureOccupancy) {
        if (!map.isInMap(x, y) || map.isTileBlocked(x, y) || map.isClosedDoorCached(x, y)) return false;
        final short mapId = (short) map.getId();
        for (int heading = 0; heading < 8; heading++) {
            if (heading == excludedHeading) continue;
            final int nextX = x + GameUtils.HEADING_TABLE_X[heading];
            final int nextY = y + GameUtils.HEADING_TABLE_Y[heading];
            if (CMoveAction.canWalkTile(map, heading, x, y, nextX, nextY)
                    && (ignoreCreatureOccupancy || COLLISION.canEnter(mapId, nextX, nextY, pc.getId())))
                return true;
        }
        return false;
    }

    /** Shared world transition for restart, which publishes its own resurrection packets. */
    public static boolean relocateForRestart(L1PcInstance pc, int x, int y, int mapId) {
        final CInstantZone<?> zone = CInstantZoneManager.destination(mapId);
        final L1Map map = L1WorldMap.getInstance().findMap(mapId);
        final L1Map previous = pc.getMap();
        final boolean moved = map != null && (zone == null || zone.map() == map)
                && CInstantZoneManager.tryEnterDestination(mapId, zone, () -> moveToLandingTile(pc, x, y, map));
        if (moved && previous != map) CInstantZone.LeaveZoneWithoutTeleport(pc, previous);
        return moved;
    }

    private static boolean moveToLandingTile(L1Character actor, int x, int y, L1Map destination) {
        if (!isDestination(actor, x, y, destination)) return false;
        final var world = CWorld.getInstance();
        final TeleportResult result = world.tryTeleportVisibleObject(actor, x, y, destination);
        if (result == TeleportResult.MOVED) return true;
        // Group/raid portals may aim several creatures at the same tile.
        // Keep the established passability and occupancy checks for nearby landings.
        return result == TeleportResult.OCCUPIED
                && searchLandingRing(destination, x, y, (nx, ny) -> world.teleportVisibleObject(actor, nx, ny, destination));
    }

    /** Check that a receipt has a viable destination before its item write. The move still claims the tile. */
    public static boolean hasLandingTile(L1PcInstance pc, int x, int y, L1Map destination) {
        return findPlayerLanding(pc, x, y, destination, false);
    }

    private static boolean findPlayerLanding(L1PcInstance pc, int x, int y, L1Map destination, boolean claim) {
        if (!isDestination(pc, x, y, destination)) return false;
        if (claim && (pc.isGm() || pc.isGhost())) return moveToLandingTile(pc, x, y, destination);
        final var world = CWorld.getInstance();
        final boolean checkExit = !pc.isGm() && !pc.isGhost();
        final boolean ignoreCreatures = pc.isPlaySupportHuntingOnMap(destination.getId());
        return tryPlayerLanding(pc, destination, world, x, y, checkExit, ignoreCreatures, claim)
                || searchLandingRing(destination, x, y, (nx, ny) ->
                        tryPlayerLanding(pc, destination, world, nx, ny, checkExit, ignoreCreatures, claim));
    }

    private static boolean tryPlayerLanding(L1PcInstance pc, L1Map map, CWorld world, int x, int y,
            boolean checkExit, boolean ignoreCreatures, boolean claim) {
        if (checkExit && !canStandAndLeave(pc, map, x, y, -1, ignoreCreatures)) return false;
        return claim ? world.teleportVisibleObject(pc, x, y, map) : world.canClaimTeleportTile(pc, x, y, map);
    }

    @FunctionalInterface
    private interface LandingTile {
        boolean available(int x, int y);
    }

    private static boolean searchLandingRing(L1Map map, int x, int y, LandingTile landing) {
        for (int ring = 1; ring <= LANDING_RADIUS; ring++) {
            for (int offset = -ring; offset < ring; offset++) {
                if (tryLanding(map, landing, x + offset, y - ring)
                        || tryLanding(map, landing, x + ring, y + offset)
                        || tryLanding(map, landing, x - offset, y + ring)
                        || tryLanding(map, landing, x - ring, y - offset)) return true;
            }
        }
        return false;
    }

    private static boolean tryLanding(L1Map map, LandingTile landing, int x, int y) {
        return map.isInMap(x, y) && map.isPassable(x, y) && landing.available(x, y);
    }

    private static void updateEssentialState(L1PcInstance pc) {
        // 안전지대 UI
        boolean isSafety = pc.getZoneType() != 0;
        if (pc.getSafetyZone() != isSafety) {
            SC_ActionUI.send(pc, SC_ActionUI.SAFETYZONE, isSafety);
            pc.setSafetyZone(isSafety);
        }

        // 낚시 종료 처리
        if (pc.isFishing()) CFishingController.getInstance().CancelFishing(pc, 0, false);
        else if (pc.getMapId() == 5490) SC_CharVisualUpdate.sendPacked(pc, SC_CharVisualUpdate.pack(pc));

        updateRulerIcon(pc);
    }

    private static void refreshVisibility(
            L1PcInstance pc,
            int oldMap,
            int oldX,
            int oldY, boolean restoreGroundSight) {

        if (!SC_WorldPutObject.put(pc.getNetConnection(), pc))
            throw new IllegalStateException("Teleport self object not accepted");

        pc.removeAllKnownObjects();
        if (restoreGroundSight) pc.resumeGroundSight();
        pc.onWorldMove(oldMap, oldX, oldY);

        if (pc.isInParty()) {
            pc.getParty().refreshPartyMemberStatus(pc);
        }

        pc.sendVisualEffectAtTeleport();
        SC_CharVisualUpdate.sendPacked(pc, SC_CharVisualUpdate.pack(pc));
    }

    private static void syncBuffsAndEffects(L1PcInstance pc) {
        if (!pc.hasSkillEffect(L1SkillId.비욘드)) {
            pc.killSkillEffectTimer(L1SkillId.MEDITATION);
        }

        if (pc.IsGuilty()) {
            SC_PinkName.send(pc, pc.getId(), pc.GetGuiltyRemainingTime());
        }

        if (pc.hasSkillEffect(L1SkillId.STATUS_DRAGON_PEARL)) {
            int sec = pc.getSkillEffectTimeSec(L1SkillId.STATUS_DRAGON_PEARL);
            SC_Liquor.send(pc, pc.getId(), 8);
            SC_PacketBox.send(pc, SC_PacketBox.DRAGON_PEARL, 8, sec / 4);
            pc.setPearl(1);
        }

        if (pc.isGm() && pc.hasSkillEffect(L1SkillId.INVISIBILITY)) {
            SC_RemoveObject.broadcast(pc);
        }

        // 주변 핑크네임 유저 확인
        CParty party = pc.getParty();
        for (L1PcInstance visible : CWorld.getInstance().getVisiblePlayerFast(pc)) {
            if (visible.IsGuilty()) {
                SC_PinkName.send(pc, visible.getId(), visible.GetGuiltyRemainingTime());
            }
            if (party != null && party.isMember(visible)) {
                party.refreshPartyMemberStatus(visible);
            }
        }
    }

    public static boolean canTakePets(L1PcInstance pc, L1Map map) {
        return !pc.isGhost() && map.isTakePets() && isPetAllowedMap(map.getId());
    }

    private static void processCompanions(L1PcInstance pc, L1Map map) {
        final boolean allowed = canTakePets(pc, map);
        final int epoch = pc.teleportTimerEpoch(), session = pc.getSessionStamp();
        final int ownerX = pc.getX(), ownerY = pc.getY();
        for (L1NpcInstance pet : pc.getPetList().values())
            postFollower(pc, pet, map, ownerX, ownerY, epoch, session, allowed);
        final L1CompanionInstance companion = pc.get_companion();
        if (companion != null) postFollower(pc, companion, map, ownerX, ownerY, epoch, session, allowed);
        // Doll projection shares this PC owner; no NPC-owner handoff.
        for (Object value : pc.getDollList().values().toArray()) {
            if (!(value instanceof L1DollInstance doll) || !doll.isActive() || !doll.hasCurrentOwner(pc)) continue;
            if (allowed) moveDoll(pc, doll, map, ownerX, ownerY);
            else doll.deleteDoll(false);
        }
    }

    /** Also used by the doll's next owner tick if the first relocation could not land. */
    public static boolean moveDoll(L1PcInstance pc, L1DollInstance doll, L1Map map, int x, int y) {
        synchronized (pc) {
            if (!doll.isActive() || !doll.hasCurrentOwner(pc) || pc.isDead() || pc.getMap() != map
                    || CWorld.getInstance().findObject(pc.getId()) != pc || pc.getDollList().get(doll.getId()) != doll
                    || L1WorldMap.getInstance().findMap(map.getId()) != map
                    || !canTakePets(pc, map)) return false;
            final CInstantZone<?> zone = CInstantZoneManager.destination(map.getId());
            if (zone != null && zone.map() != map) return false;
            return CInstantZoneManager.tryEnterDestination(map.getId(), zone, () -> {
                final L1Location location = new L1Location(x, y, map).randomLocation(3, false);
                final boolean fixed = isFixedCoordMap(map.getId());
                final int nx = fixed ? 32799 + CommonUtil.random(5) - 3 : location.getX();
                final int ny = fixed ? 32864 + CommonUtil.random(5) - 3 : location.getY();
                return doll.relocate(nx, ny, map, pc.getHeading());
            });
        }
    }

    private static void postFollower(L1PcInstance pc, L1NpcInstance follower, L1Map map,
            int x, int y, int epoch, int session, boolean allowed) {
        final var world = CWorld.getInstance();
        final long identity = world.smartIdOf(follower);
        if (identity == 0L) return;
        final CInstantZone<?> zone = CInstantZoneManager.destination(map.getId());
        final var engine = CNPCServer.getInstance();
        if (allowed && !pc.isDead() && follower instanceof L1CompanionInstance companion && companion.getMap() != map
                && !companion.isDead() && companion.getCurrentHp() > 0) {
            final long ownerIdentity = world.smartIdOf(pc);
            if (ownerIdentity != 0L) {
                final var transfer = new CompanionTransfer(pc, companion, map, zone,
                        epoch, session, ownerIdentity, identity);
                pc.reserveFollowerTeleport();
                transfer.run();
                return;
            }
        }
        pc.reserveFollowerTeleport();
        var work = new CIOThreadCallback.WheelTask() {
            @Override public boolean isCancelled() {
                final int current = pc.teleportTimerEpoch();
                return pc.getSessionStamp() != session || pc.isLogoutStarted() || pc.getMap() != map
                        || (current != epoch && current != epoch + 1)
                        || world.smartIdOf(follower) != identity || follower.isDestroyed()
                        || !stillOwned(pc, follower);
            }

            @Override public void run() {
                try {
                    synchronized (pc) {
                        if (!isCancelled()) move();
                    }
                } finally {
                    pc.retireFollowerTeleport(epoch);
                }
            }

            private void move() {
                if (follower instanceof L1SummonInstance || follower instanceof L1CompanionInstance)
                    follower.allTargetClear();
                if (!allowed) {
                    if (follower instanceof L1CompanionInstance) {
                        final var client = pc.getNetConnection();
                        if (client != null) CIOThreadCallback.getInstance().completeSession(client, () -> {
                            synchronized (pc) {
                                if (!isCancelled()) pc.remove_companion();
                            }
                        });

                    } else if (follower instanceof L1SummonInstance summon) {
                        for (L1PcInstance viewer : world.getVisiblePlayerFast(summon))
                            SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(viewer, summon, viewer);
                    }
                    return;
                }
                CInstantZoneManager.enterDestination(map.getId(), zone, () -> {
                    if (isCancelled()) return;
                    if (follower instanceof L1CompanionInstance companion) {
                        CompanionTeleportHandler.TeleportCompanion(pc, companion, x, y, map);
                        return;
                    }
                    moveFollower(pc, follower, x, y, map);
                });
            }
        };
        if (engine.isOwnerThread(follower)) work.run();
        else if (!engine.postNpcWheelTask(follower, work))
            retryFollower(pc, epoch, engine, follower, work, 0);
    }

    /** One transfer alternates between the existing wheel and the companion's owner. */
    private static final class CompanionTransfer implements CIOThreadCallback.WheelTask, BooleanSupplier {
        private final L1PcInstance owner;
        private final L1CompanionInstance companion;
        private final L1Map destination;
        private final CInstantZone<?> zone;
        private final int epoch;
        private final int session;
        private final long ownerIdentity;
        private final long companionIdentity;
        private final long ownerLife;
        private final int companionLife;
        private boolean firstAttempt = true;
        private long retryMillis = 100L;

        CompanionTransfer(L1PcInstance owner, L1CompanionInstance companion, L1Map destination,
                CInstantZone<?> zone, int epoch, int session, long ownerIdentity, long companionIdentity) {
            this.owner = owner;
            this.companion = companion;
            this.destination = destination;
            this.zone = zone;
            this.epoch = epoch;
            this.session = session;
            this.ownerIdentity = ownerIdentity;
            this.companionIdentity = companionIdentity;
            ownerLife = L1PcInstance.focusWaveLifeOf(owner);
            companionLife = companion.npcEventEpoch();
        }

        @Override public boolean isCancelled() {
            final int current = owner.teleportTimerEpoch();
            final var world = CWorld.getInstance();
            return (current != epoch && current != epoch + 1) || owner.getSessionStamp() != session
                    || owner.isLogoutStarted() || owner.isDead() || owner.getMap() != destination
                    || L1PcInstance.focusWaveLifeOf(owner) != ownerLife || !canTakePets(owner, destination)
                    || owner.get_companion() != companion || companion.get_master() != owner
                    || companion.isDestroyed() || companion.isDead() || companion.getCurrentHp() <= 0
                    || companion.npcEventEpoch() != companionLife
                    || world.findObjectBySmartId(ownerIdentity) != owner
                    || world.findObjectBySmartId(companionIdentity) != companion
                    || L1WorldMap.getInstance().findMap(destination.getId()) != destination;
        }

        @Override public void run() {
            final var engine = CNPCServer.getInstance();
            if (engine.isOwnerThread(companion)) {
                runOnNpc(companion);
                return;
            }
            boolean admitted = false;
            try {
                if (isCancelled()) return;
                admitted = engine.postNpcWheelTask(companion, this);
            } finally {
                if (!admitted) releaseFirstAttempt();
            }
            if (!admitted) retry();
        }

        @Override public void runOnNpc(L1NpcInstance npc) {
            boolean attempted = false;
            try {
                synchronized (owner) {
                    if (npc != companion || isCancelled()) return;
                    attempted = true;
                    if (companion.getMap() != destination)
                        CInstantZoneManager.tryEnterDestination(destination.getId(), zone, this);
                }
            } finally {
                releaseFirstAttempt();
                if (attempted && !isCancelled()) {
                    // The structural move can commit before a visibility send fails.
                    if (companion.getMap() == destination) companion.resumeAfterFollowTeleport();
                    else retry();
                }
            }
        }

        @Override public boolean getAsBoolean() {
            companion.allTargetClear();
            return CompanionTeleportHandler.TeleportCompanion(owner, companion,
                    owner.getX(), owner.getY(), destination);
        }

        private void releaseFirstAttempt() {
            if (!firstAttempt) return;
            firstAttempt = false;
            owner.retireFollowerTeleport(epoch);
        }

        private void retry() {
            final long delay = retryMillis;
            retryMillis = Math.min(1_000L, delay * 2L);
            if (!CIOThreadCallback.getInstance().scheduleCharacterEffectTick(owner, this, delay))
                companion.deferFollowTransferRetry(this);
        }
    }

    private static void retryFollower(L1PcInstance owner, int epoch, CNPCServer engine,
            L1NpcInstance follower, CIOThreadCallback.WheelTask work, int attempt) {
        final var socket = owner.getNetConnection();
        if (attempt >= 4 || work.isCancelled() || socket == null) {
            owner.retireFollowerTeleport(epoch);
            return;
        }
        // Retry on the existing CIO wheel. The owner epoch bounds the transfer.
        CIOThreadCallback.getInstance().completeSession(socket, 20L << attempt, () -> {
            if (work.isCancelled()) owner.retireFollowerTeleport(epoch);
            else if (!engine.postNpcWheelTask(follower, work))
                retryFollower(owner, epoch, engine, follower, work, attempt + 1);
        }, failure -> {
            if (failure != null) owner.retireFollowerTeleport(epoch);
        });
    }

    private static boolean stillOwned(L1PcInstance pc, L1NpcInstance npc) {
        if (npc instanceof L1CompanionInstance) return pc.get_companion() == npc;
        if (npc instanceof L1SupportInstance) return false;
        return pc.getPetList().get(npc.getId()) == npc;
    }

    private static void moveFollower(L1PcInstance owner, L1NpcInstance follower, int x, int y, L1Map map) {
        final L1Location location = new L1Location(x, y, map).randomLocation(3, false);
        final int nx = isFixedCoordMap(map.getId()) ? 32799 + CommonUtil.random(5) - 3 : location.getX();
        final int ny = isFixedCoordMap(map.getId()) ? 32864 + CommonUtil.random(5) - 3 : location.getY();
        final var world = CWorld.getInstance();
        final List<L1PcInstance> oldViewers = world.borrowVisiblePlayerFast(follower, Config.PC_RECOGNIZE_RANGE);
        try {
            if (!TeleportNpc(follower, nx, ny, map, owner.getHeading())) return;
            for (L1PcInstance viewer : oldViewers) viewer.outOfSight(follower);
            if (follower instanceof L1SummonInstance summon)
                SC_WORLD_PUT_OBJECT_NOTI.sendNewInstance(owner, summon, owner);
            final List<L1PcInstance> viewers = world.borrowVisiblePlayerFast(follower, Config.PC_RECOGNIZE_RANGE);
            try {
                for (L1PcInstance viewer : viewers) viewer.reconcileSight(follower);
            } finally {
                world.releaseVisiblePlayerFast(viewers);
            }
        } finally {
            world.releaseVisiblePlayerFast(oldViewers);
        }
    }

    private static void processMapContentLogic(L1PcInstance pc, int oldMapId, int newMapId) {
        // 인스턴스 던전 밖으로 나갈 때 아이템 삭제
        if (!isIndunMap(pc.getMap().getBaseMapId())) {
            cleanupIndunItems(pc);
        }

        // 공포의 집 버프 해제
        if ((oldMapId == 5140 || oldMapId == 5143) && oldMapId != newMapId) {
            L1HauntedHouse.getInstance().clearBuff(pc);
        }

        // 특정 퀘스트/던전 상태 업데이트
        updateQuestState(pc, oldMapId);

        // 공성 관련 위치 이동 처리
        CCastleSiegeManager.updateSiegeZone(pc);

        // 개인 상점 찾기 HTML 복구
        if (pc.getFindMerchantId() != 0) {
            SC_NPCTalkReturn.send(pc, pc.getFindMerchantId(), "usershop");
            pc.setFindMerchantId(0);
        }
    }

    private static void updateQuestState(L1PcInstance pc, int mapid) {
        if (pc.isInFantasy && pc.getMap().getBaseMapId() != 1936) {
            if (isIndunMap(pc.getMap().getBaseMapId())) {
                pc.getInventory().DeleteItemInInventory(810006);
                pc.getInventory().DeleteItemInInventory(810007);
            }
            pc.isInFantasy = false;
        }
        if (pc.isInValakasBoss && pc.getMap().getBaseMapId() != 2600) {
            pc.isInValakasBoss = false;
        }

        if(!isGahoMap(mapid)) {
            if(pc.getInventory().IsEquippedByClassID(900022)) {
                SC_PacketBox.send(pc, SC_PacketBox.UNLIMITED_ICON1, 484, false);
            }
        }

        if (!isForbiddenItemMap(mapid)) {
            pc.getInventory().DeleteItemInInventory(30055);
            pc.getInventory().DeleteItemInInventory(30056);
        }
    }

    // --- 편의 및 가독성을 위한 Helper 메서드들 ---

    private static boolean isRulerMap(int mid) {
        return mid == 495 || mid == 479 || mid == 461 || mid == 453 || mid == 452 ||
               mid == 475 || mid == 492 || mid == 471 || mid == 462 ||
               (mid >= 15410 && mid <= 15440);
    }

    private static boolean isPetAllowedMap(int mid) {
        return mid != 5153 && mid != 5140 && mid != 781 && mid != 782;
    }

    private static boolean isFixedCoordMap(int mid) {
        return mid == 5125 || (mid >= 5131 && mid <= 5134) || mid == 781 || mid == 782;
    }

    private static boolean isIndunMap(int mid) {
        return mid == 1936 || mid == 2600 || mid == 2699;
    }

    private static boolean isGahoMap(int mid) {
        return mid >= 1708 && mid <= 1712;
    }

    private static boolean isForbiddenItemMap(int mid) {
        return (mid >= 2101 && mid <= 2201) || (mid >= 12152 && mid <= 12252);
    }

    private static void updateRulerIcon(L1PcInstance pc) {
        if (pc.getInventory().HaveItemByClassId(900111)) {
            if (isRulerMap(pc.getMapId())) {
                SC_InventoryIcon.iconNewUnLimit(pc, L1SkillId.TELEPORT_RULER, 5119, true);
            } else {
                SC_InventoryIcon.icoEnd(pc, L1SkillId.TELEPORT_RULER);
            }
        }
    }

    private static void cleanupIndunItems(L1PcInstance pc) {
        pc.getInventory().DeleteItemInInventory(203003);
        pc.getInventory().DeleteItemInInventory(810006);
        pc.getInventory().DeleteItemInInventory(810007);
    }

    public static boolean TeleportNpc(L1NpcInstance npc, int x, int y, L1Map map, int heading) {
        if (npc.isDestroyed() || !moveToLandingTile(npc, x, y, map)) return false;
        npc.ResetPassingPos(npc.getX(), npc.getY(), npc.getMapId());
        npc.setHeading(heading);
        NpcEventFactory.onNpcWorldEvent(npc);
        return true;
    }

    public static L1Location summonPosition(L1Character target, int distance) {
        L1Location loc = new L1Location();
        int lx = target.getX(), ly = target.getY(), h = target.getHeading();
        loc.setMap(target.getMapId());
        switch (h) {
            case 1: lx += distance; ly -= distance; break;
            case 2: lx += distance; break;
            case 3: lx += distance; ly += distance; break;
            case 4: ly += distance; break;
            case 5: lx -= distance; ly += distance; break;
            case 6: lx -= distance; break;
            case 7: lx -= distance; ly -= distance; break;
            case 0: ly -= distance; break;
        }
        loc.setX(lx); loc.setY(ly);
        return loc;
    }

    public static void teleportToTargetFront(L1Character cha, L1Character target, int distance, boolean check) {
        L1Location loc = summonPosition(target, distance);
        if (target.getMap().isPassable(loc.getX(), loc.getY())) {
            if (cha instanceof L1PcInstance) {
                ((L1PcInstance) cha).TeleportToLocation(loc.getX(), loc.getY(), (short)loc.getMapId(), cha.getHeading(), 169, true, check);
            }
        }
    }

    public static void clearOldViewers(L1PcInstance pc, List<L1PcInstance> viewers) {
        try (var shared = new CAsyncSendConstBuffer(SC_RemoveObject.nativeWriter(pc.getId()),
                Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (L1PcInstance viewer : viewers) {
                if (viewer == pc) continue;
                viewer.removeKnownObject(pc);
                final var socket = viewer.getNetConnection();
                if (socket != null && socket.isClientConnected()) shared.send(socket, viewer.getId());
            }
        }
    }
}
