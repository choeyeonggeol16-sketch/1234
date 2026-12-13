package l1j.server.server.model;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.stream.Stream;

import it.unimi.dsi.fastutil.longs.LongArrays;
import l1j.server.Config;
import l1j.server.server.appcenter.AppCenterService;
import l1j.server.server.datatables.CNpcMakerDB;
import l1j.server.server.datatables.MapsTable;
import l1j.server.server.model.Instance.CPet;
import l1j.server.server.model.Instance.CFurniture;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.Instance.CNPC;
import l1j.server.server.model.Instance.CMagicDoll;
import l1j.server.server.model.Instance.CMerchant;
import l1j.server.server.model.Instance.User;
import l1j.server.server.model.world.trap.CWorldTrap;
import l1j.server.server.model.Instance.CSummon;
import l1j.server.server.model.ai.core.WorldCollisionHash;
import l1j.server.server.model.inventory.CInventory;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.world.door.CDoor;
import l1j.server.server.model.world.instance.CInstantZone;
import l1j.server.server.model.world.instance.CInstantZoneManager;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.network.core.connection.CUserSocket;
import l1j.server.server.model.npc.chat.NpcChatTable;
import l1j.server.server.model.npc.ai.NpcEventFactory;
import l1j.server.server.model.world.instance.inn.InnHelper;
import l1j.server.server.model.world.instance.inn.InnRoom;
import l1j.server.server.model.world.siege.War;
import l1j.server.server.shared.CObjectType;
import l1j.server.server.templates.CNPCClassConst;

/**
 * Owns the world registries and spatial indexes. Synchronous mutations keep
 * their identity and spatial locks. Async operations use a ticket serializer.
 * The first submitting thread drains other producers in FIFO order and
 * executes nested submissions on that same thread.
 * No worker, scheduler or CIO command lane is created.
 */
public final class CWorld {
    private final CWorldMapObjects mapObjects;
    private final CWorldGroundItems groundItems;
    private final CWorldUsers users = new CWorldUsers();
    // Login can precede cell publication and a named player can already have
    // exit coordinates while its old visible body is being retired.
    private final Set<User> playersOutsideCells = ConcurrentHashMap.newKeySet();

    private final CClanRegistry clanRegistry = new CClanRegistry();
    private final CWorldNpcIndex npcLookup = new CWorldNpcIndex();

    private volatile int _weather = 4;

    private volatile boolean _worldChatEnabled = true;


    static final int MAX_MAP_ID = 32768;

    private static volatile CWorld _instance;

    private CWorld() {
        mapObjects = new CWorldMapObjects(MapsTable.getInstance().getMaps().keySet(), objectFactory);
        groundItems = new CWorldGroundItems(this, mapObjects);
    }

    public static CWorld getInstance() {
        CWorld instance = _instance;
        if (instance == null) {
            synchronized (CWorld.class) {
                instance = _instance;
                if (instance == null) {
                    instance = new CWorld();
                    _instance = instance;
                }
            }
        }
        return instance;
    }

    public void clear() {
        _instance = new CWorld();
    }

    private final CObjectFactory objectFactory = new CObjectFactory();
    private final Collection<CWorldObject> allObjects = Collections.unmodifiableCollection(objectFactory.values());
    private final LocalWorldMap clusterGrid = new LocalWorldMap();
    private final WorldCollisionHash collision = WorldCollisionHash.getInstance();

    private final CWorldExecutionSerializer execution = new CWorldExecutionSerializer(this);
    private static final int EXEC_STORE = 1;
    private static final int EXEC_REMOVE = 2;
    private static final int EXEC_STORE_ENTER = 3;
    private static final int EXEC_ENTER = 4;
    private static final int EXEC_LEAVE = 5;
    private static final int EXEC_MOVE = 6;
    private static final int EXEC_ITEM_TIMER = 7;

    /** World jobs are admitted without routing through the CIO command FIFO. */
    public boolean AsyncStoreObject(CWorldObject object) {
        return publishWorld(EXEC_STORE, object, 0, 0, null);
    }

    public boolean AsyncRemoveObject(CWorldObject object) {
        return publishWorld(EXEC_REMOVE, object, 0, 0, null);
    }

    public boolean AsyncStoreAndEnterWorld(CWorldObject object) {
        return publishWorld(EXEC_STORE_ENTER, object, 0, 0, null);
    }

    public boolean AsyncEnterWorld(CWorldObject object) {
        return publishWorld(EXEC_ENTER, object, 0, 0, null);
    }

    public boolean AsyncLeaveWorld(CWorldObject object) {
        return publishWorld(EXEC_LEAVE, object, 0, 0, null);
    }

    public boolean AsyncMove(CWorldObject object, int x, int y, int mapId) {
        return object != null && publishWorld(EXEC_MOVE, object, x, y, CWorldMap.getInstance().findMap(mapId));
    }

    /** Ground item expiry shares the same world identity serializer as removal. */
    public boolean AsyncItemTimer(CItem item, int timerId, int generation) {
        return publishWorld(EXEC_ITEM_TIMER, item, timerId, generation, null);
    }

    public int ExecutableBacklog() {
        return execution.backlog();
    }

    private boolean publishWorld(int operation, CWorldObject object, int x, int y, CMap destination) {
        return object != null && execution.submit(operation, object, x, y, destination, objectFactory.worldIdentityOf(object));
    }

    void executeWorld(int operation, CWorldObject object, int x, int y, CMap destination, long identity) {
        // A queued STORE followed by ENTER may have been admitted before the first
        // registration existed. Bind that dependency now, then validate under the
        // factory stripe at the actual mutation (same Java object can be reinstalled).
        if (identity == 0 && operation != EXEC_STORE && operation != EXEC_STORE_ENTER) {
            identity = objectFactory.worldIdentityOf(object);
            if (identity == 0) return;
        }
        switch (operation) {
        case EXEC_STORE:
            installObject(object, identity);
            break;
        case EXEC_REMOVE:
            // Remove both registries and visibility as one transition.
            leaveAndRemoveObject(object, identity);
            break;
        case EXEC_STORE_ENTER:
            installAndEnterWorld(object, identity);
            break;
        case EXEC_ENTER:
            addVisibleObject0(object, true, identity);
            break;
        case EXEC_LEAVE:
            removeVisibleObject(object, identity);
            break;
        case EXEC_MOVE:
            relocateVisibleObject(object, x, y, destination, identity);
            break;
        case EXEC_ITEM_TIMER:
            if (object instanceof CItem && objectFactory.findByWorldIdentity(identity) == object) {
                ((CItem) object).TimerExpired(x, y);
            }
            break;
        default:
            throw new IllegalArgumentException("invalid world executable " + operation);
        }
    }

    // World mutations commit canonical spatial data synchronously.

    public LocalWorldMap getClusterGrid() {
        return clusterGrid;
    }

    WorldCollisionHash worldCollision() {
        return collision;
    }

    public long smartIdOf(int objectId) {
        return objectFactory.smartIdOf(objectId);
    }

    public long smartIdOf(CWorldObject object) {
        return objectFactory.smartIdOf(object);
    }

    public CWorldObject findObjectBySmartId(long smartId) {
        return objectFactory.findBySmartId(smartId);
    }

    public CWorldObject findObject(int objectId) {
        return objectFactory.find(objectId);
    }

    public Collection<CWorldObject> values() {
        return objectFactory.values();
    }

    public List<CFurniture> findFurnitureByItem(int itemObjectId) {
        return npcLookup.furniture.find(itemObjectId);
    }

    public static void furnitureItemChanged(CFurniture furniture) {
        CWorld world = _instance;
        if (world != null) world.npcLookup.furniture.rekey(furniture);
    }

    /** Read only published counters. Do not initialize maps or actors from the manager. */
    public static String GetNpcCount() {
        final CWorld world = _instance;
        if (world == null) return "월드 초기화 전";
        return "등록 NPC " + world.npcLookup.all.size() + " · 전체 객체 " + world.objectFactory.size()
                + " · 아이템 " + world.objectFactory.classWork.GetItemCount();
    }

    public static long[] GetClassWork() {
        final CWorld world = _instance;
        return world == null ? new long[0] : world.objectFactory.classWork.GetClassWork();
    }

    public static String ReportClassWorkDelta(long[] start, long[] end) {
        return CClassWork.ReportClassWorkDelta(start, end);
    }

    public static String ReportDistribution() {
        final CWorld world = _instance;
        if (world == null) return "월드 초기화 전";
        final StringBuilder out = new StringBuilder(2048);
        out.append("월드 등록 객체 ").append(world.objectFactory.size())
                .append("개   ·   동시 이동 중에는 집계 시점에 따라 차이가 날 수 있습니다.\n\n");
        world.objectFactory.classWork.Report(out);
        world.mapObjects.ReportDistribution(out);
        return out.toString();
    }

    public int objectCount() {
        return objectFactory.size();
    }

    // World object identity and its secondary registries must change in one
    // serial operation. Reuse the factory's existing ID writer monitor instead
    // of creating a global lock, worker, task object, or new queue.
    public void storeObject(CWorldObject object) {
        installObject(object, 0L);
    }

    /** Synchronous registration and entry; callers can use the actor immediately. */
    public void storeAndEnterWorld(CWorldObject object) {
        installAndEnterWorld(object, 0L);
    }

    /** Spawn registration must not take an ID already owned by another actor. */
    public boolean storeAndEnterWorldIfAbsent(CWorldObject object) {
        final long installed = installObject(object, 0L, true);
        if (installed == 0L) return false;
        addVisibleObject0(object, true, installed);
        return true;
    }

    /** Remove the identity and its visibility as one generation transition. */
    public void leaveAndRemoveObject(CWorldObject object) {
        leaveAndRemoveObject(object, 0L);
    }

    private void leaveAndRemoveObject(CWorldObject object, long expected) {
        leaveAndRemoveObject(object, expected, true);
    }

    /** Unload a saved key at logout. The room keeps only its ID for the next login. */
    public void unloadInnKey(CItem key) {
        if (key.getItemId() != InnHelper.INN_KEYID) throw new IllegalArgumentException("Expected an inn key");
        leaveAndRemoveObject(key, 0L, false);
    }

    private void leaveAndRemoveObject(CWorldObject object, long expected, boolean destroyKey) {
        if (object == null) {
            throw new NullPointerException("object");
        }
        // The same instance can be removed and re-registered under its old ID.
        // Keep the object's relocation lock and the existing ID writer lock
        // across both operations, otherwise a delayed leave can erase the new
        // registration's visibility/occupancy after the ID has been reinstalled.
        // Object -> ID stripe is also the order used by relocation and visibility.
        if (object instanceof CGroundInventory) {
            removeVisibleObject(object, expected);
            return;
        }
        final long oldPos;
        final boolean removed;
        synchronized (object) {
            synchronized (objectFactory.slotLock(object.getId())) {
                if (expected != 0 && objectFactory.findByWorldIdentity(expected) != object) return;
                oldPos = removeVisibleObjectLocked(object);
                removed = objectFactory.remove(object);
                if (removed) removeSecondary(object);
            }
        }
        clusterGrid.reconcileLeave(object, oldPos);
        if (removed) {
            if (object instanceof CNPC npc) {
                npc.StopRegenerationIfUnregistered();
                npc.retireTimedChatRegistration();
            }
            if (destroyKey && object instanceof CItem item && item.getItemId() == InnHelper.INN_KEYID)
                InnRoom.remove(item);
        }
    }

    // The previous actor must be captured under the same ID writer lock
    // used for replacement; a read outside the lock can miss an intervening
    // registration and strand its visible entry on another map.
    private void installAndEnterWorld(CWorldObject object, long expected) {
        final long installed = installObject(object, expected);
        if (installed != 0) addVisibleObject0(object, true, installed);
    }

    private long installObject(CWorldObject object, long expected) {
        return installObject(object, expected, false);
    }

    private long installObject(CWorldObject object, long expected, boolean onlyIfAbsent) {
        if (object == null) {
            throw new NullPointerException();
        }

        final CWorldObject previous;
        final long installed;
        synchronized (objectFactory.slotLock(object.getId())) {
            if (expected != 0 && objectFactory.findByWorldIdentity(expected) != object) return 0L;
            final int id = object.getId();
            final CWorldObject registered = objectFactory.find(id);
            final CWorldObject local = mapObjects.mapOnlyOwner(id);
            if (onlyIfAbsent && (registered != null || local != null)) return 0L;
            if (local != null) mapObjects.forgetMapOnly(local);
            previous = registered != null ? registered : local;
            if (registered != null && registered != object) removeSecondary(registered);
            objectFactory.install(object);
            installSecondary(object);
            installed = objectFactory.worldIdentityOf(object);
        }
        // Keep NPC regeneration and chat initialization outside the registry page monitor.
        if (object instanceof CNPC npc) {
            npc.StartRegeneration();
            npc.requestTimedChatRefresh();
        }
        if (previous != null && previous != object) {
            retireReplacedVisible(previous);
        }
        return installed;
    }

    // An earlier registration can lose its ID, then regain it before the
    // replacement's delayed visibility cleanup runs. In that case it is live
    // again and its occupancy/view must not be removed. Recheck the canonical
    // ID under the same per-object -> ID stripe order used by relocation.
    private void retireReplacedVisible(CWorldObject previous) {
        long oldPos = -1L;
        synchronized (previous) {
            synchronized (objectFactory.slotLock(previous.getId())) {
                if (objectFactory.find(previous.getId()) != previous && mapObjects.mapOnlyOwner(previous.getId()) != previous) {
                    oldPos = removeVisibleObjectLocked(previous);
                }
            }
        }
        clusterGrid.reconcileLeave(previous, oldPos);
        if (previous instanceof CNPC npc) {
            npc.StopRegenerationIfUnregistered();
            npc.retireTimedChatRegistration();
        }
    }

    public void removeObject(CWorldObject object) {
        leaveAndRemoveObject(object);
    }

    private void installSecondary(CWorldObject object) {
        if (object instanceof User) {
            final User pc = (User) object;
            if (LocalWorldMap.publishedPosition(pc) == LocalWorldMap.NO_POSITION) playersOutsideCells.add(pc);
            users.register(pc);
            if (pc.isPrivateShop()) AppCenterService.privateShopChanged(pc);
        } else if (object instanceof CNPC npc) {
            npcLookup.add(npc, npc instanceof CSummon ? objectFactory.smartIdOf(npc) : 0L);
        }
    }

    private void removeSecondary(CWorldObject object) {
        if (object instanceof User) {
            final User pc = (User) object;
            users.remove(pc);
            playersOutsideCells.remove(pc);
            if (pc.isPrivateShop()) AppCenterService.privateShopChanged(pc);
        } else if (object instanceof CNPC npc) {
            npcLookup.remove(npc);
            // ID replacement bypasses deleteMe(). Never remove a successor
            // that happens to use the same object number.
            if (npc instanceof CSummon summon) summon.UnlinkSummonedNpc();
        }
    }

    static final int PICK_REJECTED = 0;
    static final int PICK_INVENTORY = 1;
    static final int PICK_GROUND = 2;

    /** Carries the generation at death even when the terrain of a borrowed base room is reused. */
    public static class DropOrigin extends CLocation {
        private final CInstantZone<?> generation;

        public DropOrigin(CLocation position) {
            super(position);
            generation = CInstantZoneManager.destination(getMapId());
        }

        public DropOrigin(CWorldObject object) {
            super(object.getX(), object.getY(), object.getMap());
            generation = CInstantZoneManager.destination(getMapId());
        }

        final boolean belongsTo(CInstantZone<?> zone) {
            return generation == zone;
        }
    }

    boolean PickItemCond(CInventory source, CItem item, int count) {
        return groundItems.ownsStack(source, item, count);
    }

    int PickItem(CLocation origin, CInventory source, CItem item, int count,
            User recipient) {
        return groundItems.pickItem(origin, source, item, count, recipient);
    }

    boolean PutItem(CLocation origin, CInventory source, CItem item) {
        return groundItems.putItem(origin, source, item);
    }

    boolean RecoverDropRemainder(CLocation origin, CInventory source, CItem item) {
        return groundItems.recoverRemainder(origin, source, item);
    }

    public boolean deleteGroundItem(CItem item, CMap expected) {
        return groundItems.deleteGroundItem(item, expected);
    }

    public CGroundInventory findGroundInventory(int x, int y, short mapId) {
        return groundItems.findGroundInventory(x, y, mapId);
    }

    public CGroundInventory getGroundInventory(int x, int y, short mapId) {
        return groundItems.getGroundInventory(x, y, mapId);
    }

    public void addVisibleObject(CWorldObject object) {
        addVisibleObject0(object, false, 0L);
    }

    private void addVisibleObject0(CWorldObject object, boolean registeredOnly, long expected) {
        if (object == null)
            return;

        final long newPos;
        synchronized (object) {
            if (object instanceof CGroundInventory && !registeredOnly) {
                // Ground tiles have coordinate-derived IDs and no factory registration.
                if (!mapObjects.enter(object, false)) return;
                newPos = clusterGrid.enterSilently(object);
            } else {
                final int id = object.getId();
                synchronized (objectFactory.slotLock(id)) {
                    if (expected != 0 && objectFactory.findByWorldIdentity(expected) != object) return;
                    final CWorldObject owner = objectFactory.find(id);
                    // Traps and certain item publications legitimately have no factory entry.
                    // A registered actor's late enter must never displace its replacement.
                    final boolean canonical = owner == object;
                    if (!canonical && (registeredOnly || object instanceof User || object instanceof CNPC || object instanceof CMagicDoll))
                        return;
                    final CWorldObject local = canonical ? null : mapObjects.mapOnlyOwner(id);
                    if ((!canonical && owner != null) || (local != null && local != object)
                            || !mapObjects.enter(object, canonical)) {
                        // The inventory insertion path uses failure to undo the staged item and its timer.
                        if (!registeredOnly && object instanceof CItem)
                            throw new IllegalStateException("Conflicting ground item visibility: " + id);
                        return;
                    }
                    if (!canonical) mapObjects.rememberMapOnly(object);
                    final long old = LocalWorldMap.publishedPosition(object);
                    if (old != LocalWorldMap.NO_POSITION && (object instanceof User || object instanceof CNPC)
                            && (LocalWorldMap.positionMap(old) != object.getMapId()
                            || LocalWorldMap.positionX(old) != object.getX() || LocalWorldMap.positionY(old) != object.getY()))
                        collision.leaveCreature(object, LocalWorldMap.publishedTerrain(object),
                                LocalWorldMap.positionX(old), LocalWorldMap.positionY(old));
                    if (object instanceof CDoor door) door.EnterWorld();
                    collision.enterCreature(object);
                    newPos = clusterGrid.enterSilently(object);
                    if (object instanceof User pc
                            && LocalWorldMap.publishedPosition(pc) != LocalWorldMap.NO_POSITION) {
                        playersOutsideCells.remove(pc);
                    }
                }
            }
        }
        if (object instanceof CNPC) {
            NpcEventFactory.onNpcWorldEvent((CNPC) object);
        }

        if (object instanceof User) {
            final User pc = (User) object;
            pc.onWorldMove(pc.getMapId(), pc.getX(), pc.getY());
        }
        clusterGrid.reconcileEnter(object, newPos);
    }

    public void removeVisibleObject(CWorldObject object) {
        removeVisibleObject(object, 0L);
    }

    private void removeVisibleObject(CWorldObject object, long expected) {
        if (object == null) return;
        final long oldPos;
        synchronized (object) {
            if (expected == 0) {
                oldPos = removeVisibleObjectLocked(object);
            } else {
                synchronized (objectFactory.slotLock(object.getId())) {
                    if (objectFactory.findByWorldIdentity(expected) != object) return;
                    oldPos = removeVisibleObjectLocked(object);
                }
            }
        }
        clusterGrid.reconcileLeave(object, oldPos);
    }

    // Called under the object monitor. Keep numeric collision ownership and map membership
    // ordered with ID replacements, while ground tiles require no factory page.
    private long removeVisibleObjectLocked(CWorldObject object) {
        if (object instanceof CGroundInventory) {
            mapObjects.remove(object, object.getClusterMapId());
            return clusterGrid.leaveSilently(object);
        }
        synchronized (objectFactory.slotLock(object.getId())) {
            if (object instanceof CDoor door) door.LeaveWorld();
            mapObjects.forgetMapOnly(object);
            if (object instanceof User pc && objectFactory.find(pc.getId()) == pc) {
                playersOutsideCells.add(pc);
            }
            final long old = LocalWorldMap.publishedPosition(object);
            if (old != LocalWorldMap.NO_POSITION) {
                int map = LocalWorldMap.positionMap(old);
                boolean removed = mapObjects.remove(object, map);
                if (object instanceof User || object instanceof CNPC) {
                    final CWorldObject current = removed ? null : objectFactory.find(object.getId());
                    // The collision table stores numeric IDs. Retiring an old actor at
                    // the replacement's exact tile must preserve the new occupancy.
                    if (current == null || LocalWorldMap.publishedPosition(current) != old
                            || (object instanceof User) != (current instanceof User)) {
                        collision.leaveCreature(object, LocalWorldMap.publishedTerrain(object), LocalWorldMap.positionX(old), LocalWorldMap.positionY(old));
                    }
                }
            }
            return clusterGrid.leaveSilently(object);
        }
    }

    /** Respawn a hidden, map-only trap on the same published terrain. */
    public boolean relocateTrap(CWorldTrap trap, int x, int y) {
        synchronized (trap) {
            final CMap map = trap.getMap();
            synchronized (objectFactory.slotLock(trap.getId())) {
                if (mapObjects.mapOnlyOwner(trap.getId()) != trap || !trap.isPublishedIn(map)
                        || CWorldMap.getInstance().findMap(map.getId()) != map
                        || !mapObjects.move(trap, map.getId(), x, y)) return false;
                trap.SetPos(x, y, map);
                clusterGrid.relocateSilently(trap);
                return true;
            }
        }
    }

    public void moveVisibleObject(CWorldObject object, int newMap) {
        if (object == null) return;
        final CMap destination = CWorldMap.getInstance().findMap(newMap);
        synchronized (object) {
            relocateLocked(object, object.getX(), object.getY(), destination);
        }
    }

    /** Update saved exit coordinates without moving the live world body. */
    public static void setPlayerExitPosition(User pc, int x, int y, int mapId) {
        final CMap terrain = CWorldMap.getInstance().getMap((short) mapId);
        final CWorld world = _instance;
        if (world == null) {
            pc.SetPos(x, y, terrain);
            return;
        }
        synchronized (pc) {
            // Logout, character selection, forced disconnect and position
            // recovery may all set the exit before normal teleport cleanup.
            if (pc.getMap() != terrain) CInstantZone.LeaveZoneWithoutTeleport(pc, pc.getMap());
            synchronized (world.objectFactory.slotLock(pc.getId())) {
                if (world.objectFactory.find(pc.getId()) != pc) {
                    pc.SetPos(x, y, terrain);
                    return;
                }
                final long published = LocalWorldMap.publishedPosition(pc);
                final boolean samePosition = published != LocalWorldMap.NO_POSITION
                        && LocalWorldMap.publishedTerrain(pc) == terrain
                        && LocalWorldMap.positionX(published) == x && LocalWorldMap.positionY(published) == y;
                if (!samePosition) world.playersOutsideCells.add(pc);
                final int oldMapId = pc.getMapId();
                pc.SetPos(x, y, terrain);
                if (samePosition) world.playersOutsideCells.remove(pc);
                AppCenterService.privateShopMoved(pc, oldMapId);
            }
        }
    }

    public void relocateVisibleObject(CWorldObject object, int x, int y, int mapId) {
        if (object != null)
            relocateVisibleObject(object, x, y, CWorldMap.getInstance().findMap(mapId));
    }

    /** A delayed caller holding a recycled terrain reference cannot enter the replacement. */
    public boolean relocateVisibleObject(CWorldObject object, int x, int y, CMap destination) {
        return relocateVisibleObject(object, x, y, destination, 0L);
    }

    /** Claim the landing tile before publishing the new position. Keep the old tile on refusal. */
    public boolean teleportVisibleObject(CCreature actor, int x, int y, CMap destination) {
        return tryTeleportVisibleObject(actor, x, y, destination) == TeleportResult.MOVED;
    }

    /** Publish the landing through the viewer controllers after the NPC's departure has been sent. */
    public void reconcileNpcTeleportArrival(CNPC npc) {
        if (npc.isDestroyed() || objectFactory.find(npc.getId()) != npc) return;
        clusterGrid.reconcileEnter(npc, LocalWorldMap.publishedPosition(npc));
    }

    public enum TeleportResult { MOVED, OCCUPIED, REFUSED }

    public TeleportResult tryTeleportVisibleObject(CCreature actor, int x, int y, CMap destination) {
        return tryTeleportVisibleObject(actor, x, y, destination, false);
    }

    public TeleportResult tryRaidRecallTile(User pc, int x, int y, CMap destination) {
        return tryTeleportVisibleObject(pc, x, y, destination, true);
    }

    private TeleportResult tryTeleportVisibleObject(CCreature actor, int x, int y, CMap destination,
            boolean forceLandingClaim) {
        synchronized (actor) {
            if (actor instanceof User pc && pc.isLogoutStarted()
                    || actor instanceof CNPC npc && npc.isDestroyed()) return TeleportResult.REFUSED;
            synchronized (objectFactory.slotLock(actor.getId())) {
                if (!canRelocate(actor, x, y, destination, 0L)) return TeleportResult.REFUSED;
                final long source = LocalWorldMap.publishedPosition(actor);
                final CMap sourceMap = LocalWorldMap.publishedTerrain(actor);
                final int oldX = LocalWorldMap.positionX(source), oldY = LocalWorldMap.positionY(source);
                final boolean sameTile = sourceMap == destination && oldX == x && oldY == y;
                final boolean useOccupancy = forceLandingClaim || !(sourceMap == destination && actor instanceof User pc
                        && pc.isPlaySupportHuntingOnMap(destination.getId()));
                if (useOccupancy && !collision.claimTeleportTile(actor, destination, x, y))
                    return TeleportResult.OCCUPIED;
                if (!mapObjects.move(actor, destination.getId(), x, y)) {
                    if (useOccupancy && !sameTile) collision.leaveCreature(actor, destination, x, y);
                    return TeleportResult.REFUSED;
                }
                // Even on the same terrain, an accepted teleport retires delayed attacks.
                actor.advanceTeleportPublicationRevision();
                if (actor instanceof User pc) {
                    final int oldMapId = pc.getMapId();
                    clusterGrid.movePcSilently(pc, x, y, destination);
                    playersOutsideCells.remove(pc);
                    if (!sameTile) AppCenterService.privateShopMoved(pc, oldMapId);
                } else {
                    actor.SetPos(x, y, destination);
                    clusterGrid.relocateSilently(actor);
                }
                if (!sameTile || !useOccupancy) collision.leaveCreature(actor, sourceMap, oldX, oldY);
                // Crossing a map boundary always checks the landing. If a
                // still-installed lease applies there, release the landing claim.
                if ((sourceMap != destination || forceLandingClaim) && actor instanceof User pc
                        && pc.isPlaySupportHuntingOnMap(destination.getId())) {
                    collision.leaveCreature(pc, destination, x, y);
                }
            }
        }
        if (actor instanceof User pc) pc.InvalidateWarehouseAccess();
        return TeleportResult.MOVED;
    }

    public boolean canClaimTeleportTile(User actor, int x, int y, CMap destination) {
        return canClaimTeleportDestination(actor, x, y, destination)
                && ((actor.getMap() == destination && actor.isPlaySupportHuntingOnMap(destination.getId()))
                    || collision.canEnter((short) destination.getId(), x, y, actor.getId()));
    }

    public boolean canClaimRaidRecallTile(User actor, int x, int y, CMap destination) {
        return canClaimTeleportDestination(actor, x, y, destination)
                && collision.canEnter((short) destination.getId(), x, y, actor.getId());
    }

    private boolean canClaimTeleportDestination(User actor, int x, int y, CMap destination) {
        return canRelocate(actor, x, y, destination, 0L) && mapObjects.canMove(actor, destination.getId());
    }

    /** Apply a PSS start or stop at the actor's current published tile. */
    public void refreshPlaySupportOccupancy(User pc, CUserSocket session) {
        synchronized (pc) {
            synchronized (objectFactory.slotLock(pc.getId())) {
                final CMap terrain = LocalWorldMap.publishedTerrain(pc);
                if (terrain == null || terrain != pc.getMap() || objectFactory.find(pc.getId()) != pc
                        || !session.isGameSessionReady() || !session.isCurrentCharacter(pc)
                        || pc.isDead() || pc.isGhost() || pc.isLogoutStarted()) return;
                final long position = LocalWorldMap.publishedPosition(pc);
                if (position == LocalWorldMap.NO_POSITION
                        || LocalWorldMap.positionX(position) != pc.getX()
                        || LocalWorldMap.positionY(position) != pc.getY()) return;
                if (pc.isPlaySupportHuntingOnMap(terrain.getId())) {
                    collision.leaveCreature(pc, terrain, pc.getX(), pc.getY());
                } else {
                    collision.enterCreature(pc);
                }
            }
        }
    }

    private boolean relocateVisibleObject(CWorldObject object, int x, int y, CMap destination, long expected) {
        if (object == null) return false;
        synchronized (object) {
            if (!relocateLocked(object, x, y, destination, expected)) return false;
        }
        if (object instanceof User pc) pc.InvalidateWarehouseAccess();
        return true;
    }

    /** Move with the ordinary old/new visibility notification after the structural locks are released. */
    public boolean moveVisibleObject(CWorldObject object, int x, int y, CMap destination) {
        if (object == null) return false;
        final long previous, current;
        final CMap unchangedTerrain;
        synchronized (object) {
            previous = LocalWorldMap.publishedPosition(object);
            unchangedTerrain = LocalWorldMap.publishedTerrain(object) == destination ? destination : null;
            if (!relocateLocked(object, x, y, destination)) return false;
            current = LocalWorldMap.publishedPosition(object);
        }
        if (object instanceof User pc) pc.CheckWarehouseRange();
        clusterGrid.reconcileMove(object, previous, current, unchangedTerrain);
        return true;
    }

    private boolean relocateLocked(CWorldObject object, int x, int y, CMap destination) {
        return relocateLocked(object, x, y, destination, 0L);
    }

    private boolean relocateLocked(CWorldObject object, int x, int y, CMap destination, long expected) {
        if (destination == null) return false;
        synchronized (objectFactory.slotLock(object.getId())) {
            if (!canRelocate(object, x, y, destination, expected)) return false;
            if (!mapObjects.move(object, destination.getId(), x, y)) return false;
            if (object instanceof User pc) {
                final int oldMapId = pc.getMapId();
                clusterGrid.movePcSilently(pc, x, y, destination);
                playersOutsideCells.remove(pc);
                AppCenterService.privateShopMoved(pc, oldMapId);
            } else {
                object.SetPos(x, y, destination);
                if (object instanceof CDoor door) door.EnterWorld();
                clusterGrid.relocateSilently(object);
            }
            return true;
        }
    }

    private boolean canRelocate(CWorldObject object, int x, int y, CMap destination, long expected) {
        return destination != null
                && (expected != 0 ? objectFactory.findByWorldIdentity(expected) : objectFactory.find(object.getId())) == object
                && LocalWorldMap.publishedPosition(object) != LocalWorldMap.NO_POSITION
                && LocalWorldMap.isSanePosition(destination.getId(), x, y)
                && CWorldMap.getInstance().findMap(destination.getId()) == destination;
    }

    /**
     * Commit a same-map PC step with the existing object/slot lock order.
     * All fallible map/identity checks precede the occupancy commit; a refused
     * world move cannot leave the actor occupying its rejected destination.
     * The caller owns the PC action serializer and reserves the destination for an ordinary walk.
     */
    public boolean commitPcWalk(User pc, CUserSocket session, int stamp, int teleportEpoch,
            CMap terrain, int sx, int sy, int nx, int ny, int heading, boolean playSupportHunting) {
        if (pc == null || session == null || terrain == null || (heading & ~7) != 0
                || Math.max(Math.abs(nx - sx), Math.abs(ny - sy)) != 1) return false;
        final long previous, current, steppedAtNanos;
        synchronized (pc) {
            synchronized (objectFactory.slotLock(pc.getId())) {
                if (pc.isDead() || pc.isGhost() || pc.get_teleport() || pc.isLogoutStarted()
                        || pc.getNetConnection() != session || !session.isConnected()
                        || session.getActiveChar() != pc || pc.getSessionStamp() != stamp
                        || pc.teleportTimerEpoch() != teleportEpoch || pc.getMap() != terrain
                        || pc.getX() != sx || pc.getY() != sy
                        || pc.getClusterMapId() != terrain.getId()
                        || playSupportHunting != pc.isPlaySupportHuntingOnMap(terrain.getId())
                        || !canRelocate(pc, nx, ny, terrain, 0L)) return false;
                previous = LocalWorldMap.publishedPosition(pc);
                if (LocalWorldMap.publishedTerrain(pc) != terrain
                        || LocalWorldMap.positionX(previous) != sx
                        || LocalWorldMap.positionY(previous) != sy
                        || !mapObjects.move(pc, terrain.getId(), nx, ny)) return false;
                // Same-map mapObjects.move is a pure admission predicate.
                if (!playSupportHunting && !collision.commitPcMove(terrain.getId(), sx, sy, nx, ny, pc.getId()))
                    return false;
                pc.setHeading(heading);
                current = clusterGrid.movePcSilently(pc, nx, ny, terrain);
                if (pc.isPrivateShop()) AppCenterService.privateShopMoved(pc, terrain.getId());
                steppedAtNanos = System.nanoTime();
            }
        }
        // A post-commit notification failure is not a rejected walk.
        try { pc.AddPassingPos(sx, sy, nx, ny, terrain.getId()); }
        catch (RuntimeException failure) { failure.printStackTrace(); }
        try { pc.CheckWarehouseRange(); }
        catch (RuntimeException failure) { failure.printStackTrace(); }
        try { clusterGrid.reconcileWalk(pc, previous, current, terrain, steppedAtNanos); }
        catch (RuntimeException failure) { failure.printStackTrace(); }
        return true;
    }

    /**
     * Same-map NPC step. Commit occupancy, location, and canonical membership
     * under the existing lock order; ordinary movement reconciles AOI outside.
     * No per-step context object or new queue is required.
     */
    public boolean commitNpcWalk(CNPC npc, CMap terrain, int sx, int sy, int nx, int ny) {
        if (npc == null || terrain == null
                || Math.max(Math.abs((long) nx - sx), Math.abs((long) ny - sy)) != 1L) return false;
        final int mapId = terrain.getId();
        final long previous, current;
        synchronized (npc) {
            synchronized (objectFactory.slotLock(npc.getId())) {
                if (npc.isDead() || npc.isDestroyed() || npc.getMap() != terrain
                        || npc.getX() != sx || npc.getY() != sy
                        || objectFactory.find(npc.getId()) != npc
                        || npc.getClusterMapId() != mapId
                        || LocalWorldMap.publishedTerrain(npc) != terrain) return false;
                previous = LocalWorldMap.publishedPosition(npc);
                if (previous == LocalWorldMap.NO_POSITION
                        || LocalWorldMap.positionX(previous) != sx
                        || LocalWorldMap.positionY(previous) != sy
                        || !mapObjects.move(npc, mapId, nx, ny)) return false;
                // Same-map move above is a predicate, not a new membership.
                if (!npc.commitNpcMove(sx, sy, nx, ny)) return false;
                npc.SetPos(nx, ny);
                current = clusterGrid.relocateSilently(npc);
            }
            // Keep the passing trail ordered with a competing teleport/reset.
            try { npc.AddPassingPos(sx, sy, nx, ny, mapId); }
            catch (RuntimeException failure) { failure.printStackTrace(); }
        }
        // Like commitPcWalk, a notification failure is not a rejected move.
        try { clusterGrid.reconcileMove(npc, previous, current, terrain); }
        catch (RuntimeException failure) { failure.printStackTrace(); }
        return true;
    }

    /** Caller has already updated its location; reconcile from the last published tile. */
    public void moveTo(CWorldObject object, int oldMap, int oldX, int oldY) {
        if (object == null) return;
        final long previous, current;
        final CMap unchangedTerrain;
        synchronized (object) {
            synchronized (objectFactory.slotLock(object.getId())) {
                if (objectFactory.find(object.getId()) != object) return;
                previous = LocalWorldMap.publishedPosition(object);
                if (previous == LocalWorldMap.NO_POSITION) return;
                final CMap before = LocalWorldMap.publishedTerrain(object);
                final CMap destination = object.getMap();
                unchangedTerrain = before == destination ? before : null;
                if ((destination != before && CWorldMap.getInstance().findMap(destination.getId()) != destination)
                        || !mapObjects.move(object, object.getMapId(), object.getX(), object.getY())) {
                    object.SetPos(LocalWorldMap.positionX(previous), LocalWorldMap.positionY(previous), before);
                    return;
                }
                if (object instanceof CDoor door) door.EnterWorld();
                current = clusterGrid.relocateSilently(object);
                if (object instanceof User pc) {
                    playersOutsideCells.remove(pc);
                    AppCenterService.privateShopMoved(pc, oldMap);
                }
            }
        }
        if (object instanceof User pc) pc.CheckWarehouseRange();
        clusterGrid.reconcileMove(object, previous, current, unchangedTerrain);
    }

    public CWorldObject findObject(String name) {
        return users.find(name);
    }

    public Collection<CWorldObject> getObject() {
        return allObjects;
    }

    private CIntRegistry<CWorldObject> visibleMap(int mapId, boolean create) {
        return mapObjects.registry(mapId, create);
    }

    public boolean PickNpcDrop(CLocation origin, CInventory source, CItem item,
            User recipient) {
        if (item == null) return false;
        if (PickItem(origin, source, item, item.getCount(), recipient)
                != PICK_REJECTED) return true;
        return RecoverDropRemainder(origin, source, item);
    }

    public boolean PutNpcDrop(CLocation origin, CInventory source, CItem item) {
        return PutItem(origin, source, item);
    }

    public boolean RecoverNpcDrop(CLocation origin, CInventory source, CItem item) {
        return RecoverDropRemainder(origin, source, item);
    }

    public CGroundInventory getInventory(int x, int y, short map) {
        return getGroundInventory(x, y, map);
    }

    public CGroundInventory getInventory(CLocation loc) {
        return loc == null ? null : groundItems.tryGroundInventory(loc.getX(), loc.getY(), loc.getMap());
    }

    public void attack(User attacker, CCreature target) {
        if (attacker == null || target == null) {
            return;
        }
        target.onAction(attacker);
    }


    public ArrayList<CWorldObject> getVisibleLineObjects(CWorldObject src, CWorldObject target) {
        final CMap map = target.getMap();
        final CIntRegistry<CWorldObject> visible = visibleMap((short) map.getId(), false);
        if (visible == null || visible.isEmpty()) return null;
        final ArrayList<CWorldObject> result = clusterGrid.queryLine(map, src, target);
        sortByWorldId(result);
        return result;
    }

    /** Borrow the same ordered line snapshot for a scoped skill query. */
    public List<CWorldObject> borrowVisibleLineObjects(CWorldObject source, CWorldObject target) {
        final CMap map = target.getMap();
        final CIntRegistry<CWorldObject> visible = visibleMap((short) map.getId(), false);
        if (visible == null || visible.isEmpty()) return null;
        return sortBorrowedByWorldId(clusterGrid.borrowLine(map, source, target));
    }

    public void releaseVisibleLineObjects(List<CWorldObject> result) {
        clusterGrid.releaseNearby(result);
    }

    public ArrayList<CWorldObject> getVisibleBoxObjects(CWorldObject object, int heading, int width, int height) {
        final CMap map = object.getMap();
        final CIntRegistry<CWorldObject> visible = visibleMap((short) map.getId(), false);
        if (visible == null || visible.isEmpty()) return null;
        final ArrayList<CWorldObject> result = clusterGrid.queryBox(map, object, heading, width, height);
        sortByWorldId(result);
        return result;
    }

    /** Ordered directional snapshot. Release a non-null result with releaseVisibleObjects. */
    public List<CWorldObject> borrowVisibleBoxObjects(CWorldObject origin, int heading, int width, int height) {
        final CMap map = origin.getMap();
        final CIntRegistry<CWorldObject> visible = visibleMap((short) map.getId(), false);
        if (visible == null || visible.isEmpty()) return null;
        return sortBorrowedByWorldId(clusterGrid.borrowBox(map, origin, heading, width, height));
    }

    public final Collection<User> getVisiblePlayers(int mapId) {
        return mapObjects.players(mapId, null);
    }

    public final Collection<User> getVisiblePlayers(CMap map) {
        if (map == null || map.isNull()) return Collections.emptyList();
        return mapObjects.players(map.getId(), map);
    }

    boolean isOnlinePlayer(User pc) {
        return users.contains(pc);
    }

    public boolean hasOtherLivingPlayerAt(CWorldObject target) {
        final int id = target.getId(), mapId = target.getMapId(), x = target.getX(), y = target.getY();
        return hasLivingPlayerOutsideCells(id, mapId, x, y)
                || clusterGrid.hasOtherLivingPlayerAt(this, mapId, x, y, id)
                || hasLivingPlayerOutsideCells(id, mapId, x, y);
    }

    private boolean hasLivingPlayerOutsideCells(int excludedId, int mapId, int x, int y) {
        if (playersOutsideCells.isEmpty()) return false;
        for (User pc : playersOutsideCells) {
            if (pc.getId() != excludedId && !pc.isDead() && pc.getMapId() == mapId
                    && pc.isSamePoint(x, y) && isOnlinePlayer(pc)) return true;
        }
        return false;
    }

    /** The same named sessions as getAllPlayers, scoped to one map, including unpublished actors. */
    public List<User> getOnlinePlayersOnMap(int mapId) {
        final List<User> players = mapObjects.players(mapId, null);
        players.removeIf(pc -> pc.getMapId() != mapId || !isOnlinePlayer(pc));
        if (!playersOutsideCells.isEmpty()) {
            for (User pc : playersOutsideCells) {
                if (pc.getMapId() == mapId && isOnlinePlayer(pc) && !players.contains(pc)) players.add(pc);
            }
        }
        return players;
    }

    public boolean hasOtherMapPlayer(CMap terrain, User except) {
        return terrain != null && !terrain.isNull() && mapObjects.hasOtherPlayer(terrain, except);
    }

    /** Snapshot one terrain generation before running actor callbacks outside the registry. */
    public List<CWorldObject> snapshotZoneOccupants(CMap expected) {
        if (expected == null) throw new NullPointerException("expected");
        final CIntRegistry<CWorldObject> visible = visibleMap(expected.getId(), false);
        if (visible == null || visible.isEmpty()) return Collections.emptyList();
        final ArrayList<CWorldObject> result = new ArrayList<>();
        for (CWorldObject object : visible.values()) {
            if (object.getMap() == expected) result.add(object);
        }
        return result;
    }

    private static final class VisibleScratch {
        CNeighborUsers[] levels = new CNeighborUsers[4];
        int depth;

        CNeighborUsers acquire(int limit) {
            if (depth == levels.length) levels = Arrays.copyOf(levels, depth << 1);
            CNeighborUsers users = levels[depth];
            if (users == null) levels[depth] = users = new CNeighborUsers();
            users.limit = limit;
            ++depth;
            return users;
        }

        CNeighborUsers current() {
            if (depth == 0) throw new IllegalStateException("No active AOI snapshot");
            return levels[depth - 1];
        }

        void release(CNeighborUsers users) {
            if (current() != users) throw new IllegalStateException("AOI snapshot release out of order");
            --depth;
            boolean oversized = users.players.size() > users.limit;
            users.players.clear();
            if (oversized) users.players = new ArrayList<>();
        }
    }

    private static final ThreadLocal<VisibleScratch> VISIBLE_SCRATCH =
            ThreadLocal.withInitial(VisibleScratch::new);

    /**
     * Synchronous, thread-local view. Use try-with-resources and never retain
     * the view past close. Reentrant broadcasts use another stack level.
     */
    public static final class CNeighborUsers implements AutoCloseable {
        private ArrayList<User> players = new ArrayList<>();
        private int limit;

        private CNeighborUsers() {}

        public int size() { return players.size(); }
        public User get(int index) { return players.get(index); }

        // Multiple anchors may reuse one inner list. Remember any oversized
        // scan even when the last anchor has only a handful of recipients.
        public void Collect(CWorldObject anchor, int radius) {
            if (VISIBLE_SCRATCH.get().current() != this)
                throw new IllegalStateException("AOI snapshot refill out of order");
            if (players.size() > limit) limit = -1;
            CWorld.getInstance().collectVisiblePlayers(anchor, radius, players);
        }

        @Override public void close() {
            VISIBLE_SCRATCH.get().release(this);
        }
    }

    /** Empty inner view for a sequence of neighbor queries. */
    public CNeighborUsers GetNeighborUsers() {
        return VISIBLE_SCRATCH.get().acquire(LocalWorldMap.RETAINED_SCAN_SIZE);
    }

    public CNeighborUsers GetRecognizeUsers(CWorldObject anchor) {
        return GetNeighborUsers(anchor, Config.PC_RECOGNIZE_RANGE);
    }

    public CNeighborUsers GetNeighborUsers(CWorldObject anchor, int radius) {
        CNeighborUsers users = GetNeighborUsers();
        try {
            collectVisiblePlayers(anchor, radius, users.players);
            return users;
        } catch (RuntimeException | Error failure) {
            users.close();
            throw failure;
        }
    }

    /** Older synchronous callers return the list with releaseVisiblePlayerFast in finally. */
    public List<User> borrowVisiblePlayerFast(CWorldObject object) {
        return borrowVisiblePlayerFast(object, -1);
    }

    public List<User> borrowVisiblePlayerFast(CWorldObject object, int radius) {
        return GetNeighborUsers(object, Math.max(-1, radius)).players;
    }

    public List<User> borrowMoveBroadcastPlayers(CWorldObject object) {
        CNeighborUsers users = VISIBLE_SCRATCH.get().acquire(LocalWorldMap.MOVE_BROADCAST_LIMIT);
        try {
            if (!clusterGrid.collectMoveBroadcastPlayers(object, users.players))
                clusterGrid.collectCanonicalMoveBroadcastPlayers(object, users.players);
            return users.players;
        } catch (RuntimeException | Error failure) {
            users.close();
            throw failure;
        }
    }

    public void releaseVisiblePlayerFast(List<User> list) {
        final VisibleScratch scratch = VISIBLE_SCRATCH.get();
        final CNeighborUsers users = scratch.current();
        if (users.players != list) throw new IllegalStateException("AOI snapshot release out of order");
        scratch.release(users);
    }

    public List<User> getVisiblePlayerFast(CWorldObject object) {
        return clusterGrid.queryScreenPlayers(object);
    }

    public int getAllPlayersSize() {
        return users.online().size();
    }

    // The map registry enumerates unsigned world IDs. Skills that choose the
    // first matching target must see the same order after a spatial lookup.
    private static void sortByWorldId(List<CWorldObject> objects) {
        if (objects.size() > 1) {
            objects.sort((left, right) -> Integer.compareUnsigned(left.getId(), right.getId()));
        }
    }

    private static final ThreadLocal<WorldIdSortScratch> WORLD_ID_SORT =
            ThreadLocal.withInitial(WorldIdSortScratch::new);

    private static final class WorldIdSortScratch {
        private CWorldObject[] snapshot = new CWorldObject[32];
        private long[] order = new long[32];
        private boolean inUse;

        void sort(List<CWorldObject> objects, int size) {
            if (size > order.length) {
                final int capacity = Integer.highestOneBit(size - 1) << 1;
                snapshot = new CWorldObject[capacity];
                order = new long[capacity];
            }
            inUse = true;
            try {
                for (int i = 0; i < size; i++) {
                    final CWorldObject object = objects.get(i);
                    snapshot[i] = object;
                    // Signed long ordering of the high word gives unsigned
                    // object IDs. The original index makes equal IDs stable.
                    order[i] = ((long) (object.getId() ^ Integer.MIN_VALUE) << Integer.SIZE) | i;
                }
                LongArrays.quickSort(order, 0, size);
                for (int i = 0; i < size; i++) objects.set(i, snapshot[(int) order[i]]);
            } finally {
                Arrays.fill(snapshot, 0, size, null);
                inUse = false;
            }
        }
    }

    private List<CWorldObject> sortBorrowedByWorldId(List<CWorldObject> objects) {
        try {
            final int size = objects.size();
            if (size >= 32 && size <= LocalWorldMap.RETAINED_SCAN_SIZE) {
                final WorldIdSortScratch scratch = WORLD_ID_SORT.get();
                if (!scratch.inUse) {
                    scratch.sort(objects, size);
                    return objects;
                }
            }
            sortByWorldId(objects);
            return objects;
        } catch (RuntimeException | Error failure) {
            clusterGrid.releaseNearby(objects);
            throw failure;
        }
    }

    /** Borrow the ordered screen snapshot and release it on the calling thread. */
    public List<CWorldObject> borrowVisibleObjects(CWorldObject object) {
        return sortBorrowedByWorldId(clusterGrid.borrowNearby(object, -1));
    }

    public void releaseVisibleObjects(List<CWorldObject> objects) {
        clusterGrid.releaseNearby(objects);
    }

    public ArrayList<CWorldObject> getVisibleObjects(CWorldObject object) {
        return getVisibleObjects(object, -1);
    }

    public ArrayList<CWorldObject> getVisibleObjects(CWorldObject object, int radius) {
        final ArrayList<CWorldObject> result = new ArrayList<>();
        clusterGrid.collectVisibleObjects(object, radius, result);
        sortByWorldId(result);
        return result;
    }

    public ArrayList<CWorldObject> getVisiblePoint(CLocation loc, int radius) {
        final ArrayList<CWorldObject> result = new ArrayList<>();
        clusterGrid.queryPoint(loc, radius, result);
        sortByWorldId(result);
        return result;
    }

    public ArrayList<CWorldObject> getVisiblePoint(CWorldObject object, int radius) {
        if (object == null || radius < 0) return new ArrayList<>();
        final ArrayList<CWorldObject> result = new ArrayList<>();
        clusterGrid.queryPoint(object.getMap(), object.getX(), object.getY(), radius, result);
        sortByWorldId(result);
        return result;
    }

    public ArrayList<User> getVisiblePlayer(CWorldObject object) {
        return getVisiblePlayer(object, -1);
    }

    public ArrayList<User> getVisiblePlayer(CWorldObject object, int radius) {
        final ArrayList<User> result = new ArrayList<>();
        collectVisiblePlayers(object, radius, result);
        return result;
    }

    /** Replace the destination with players currently present in the visible cells. */
    public void collectVisiblePlayers(CWorldObject object, int radius, List<User> result) {
        clusterGrid.collectVisiblePlayers(object, radius, result);
    }

    /** Legacy overload returns all spatial object types within a tile radius. */
    public ArrayList<CWorldObject> getVisiblePlayer(CWorldObject object, int radius, int unused) {
        return radius < 0 ? new ArrayList<>() : getVisibleObjects(object, radius);
    }

    public boolean hasRecognizePlayerFast(CWorldObject obj) {
        return getClusterGrid().hasNearbyPlayer(obj, -1);
    }

    public ArrayList<User> getRecognizePlayer(CWorldObject object) {
        return getVisiblePlayer(object, Config.PC_RECOGNIZE_RANGE);
    }

    public User[] getAllPlayers3() {
        return users.online().toArray(User[]::new);
    }

    public Collection<User> getAllPlayers() {
        return users.online();
    }

    public int getConnectedPlayerCount() {
        return users.connectedCount();
    }

    public Collection<User> getGameMasters() {
        return users.gms();
    }

    CWorldUsers.OnlineClanPlayers getOnlineClanCandidates(int clanId) {
        return users.clanPlayers(clanId);
    }

    public int getOnlineClanCandidateCount(int clanId) {
        return getOnlineClanCandidates(clanId).players().length;
    }

    public long getOnlineClanCandidateRevision(int clanId) {
        return getOnlineClanCandidates(clanId).revision();
    }

    /** Character creation/loading can set names before the world exists. */
    public static void playerKeysChanged(User pc) {
        CWorld world = _instance;
        if (world != null) {
            world.users.keysChanged(pc);
            if (pc.isPrivateShop()) AppCenterService.privateShopChanged(pc);
        }
    }

    public static void playerDirectoryStateChanged(User pc) {
        CWorld world = _instance;
        if (world != null) world.users.stateChanged(pc);
    }

    public static void playerSocketDisconnected(CUserSocket socket) {
        CWorld world = _instance;
        if (world != null) world.users.socketDisconnected(socket);
    }

    public static void playerTownChanged(User pc) {
        CWorld world = _instance;
        if (world != null) world.users.townChanged(pc);
    }

    public Collection<User> getTownResidents() {
        return users.residents();
    }

    public boolean hasOtherPrivateShop(User pc) {
        return users.hasOtherPrivateShop(pc);
    }

    public Stream<User> getAllPlayerStream(){
        Collection<User> col = getAllPlayers();
        return col.size() > 1024 ? col.parallelStream() : col.stream();
    }

    public Collection<CNPC> getAllNpc() {
        return npcLookup.all;
    }

    public User getPlayer(String name) {
        return users.find(name);
    }

    public CMerchant getShopNpc(String name) {
        return npcLookup.findShop(name);
    }

    public Collection<CMerchant> getAllShopNpc() {
        return npcLookup.allShops;
    }


    public Collection<CPet> getAllCompanions() {
        return npcLookup.allCompanions;
    }

    public boolean contains_companion(int companion_id){
        return npcLookup.containsCompanion(companion_id);
    }

    public Collection<CSummon> getAllSummons() {
        return npcLookup.allSummons;
    }

    public long[] GetAllSummonedNpc(int ownerId) {
        return npcLookup.GetAllSummonedNpc(ownerId);
    }

    /** Serialize a login link against withdrawal and ID reuse. The caller
     * owns the summon monitor; notifications stay outside the ID stripe. */
    public boolean LinkSummonedNpc(CSummon summon, long sid, java.util.function.BooleanSupplier link) {
        if (!Thread.holdsLock(summon)) throw new IllegalMonitorStateException();
        synchronized (objectFactory.slotLock(summon.getId())) {
            return objectFactory.findBySmartId(sid) == summon && summon.isPublishedIn(summon.getMap())
                    && CWorldMap.getInstance().findMap(summon.getMapId()) == summon.getMap()
                    && link.getAsBoolean();
        }
    }

    /** Map-wide, read-only ID-order traversal. A read of a cold map does not allocate a registry. */
    public Collection<CWorldObject> getMapObjects(int mapId) {
        return mapObjects.members(mapId);
    }

    public final CIntRegistry<CWorldObject> getVisibleObjects(int mapId) {
        return mapObjects.legacyRegistry(mapId);
    }

    public void addWar(War war) {
        clanRegistry.addWar(war);
    }

    public War removeWar(War war) {
        return clanRegistry.removeWar(war);
    }

    public Stream<War> createWarStream() {
        return clanRegistry.wars();
    }

    public void storeClan(CPledge clan) {
        clanRegistry.store(clan);
    }

    public void removeClan(CPledge clan) {
        clanRegistry.remove(clan);
    }

    public void clearClan() {
        clanRegistry.clear();
    }

    public CPledge findCastleOwner(int castleId) {
        return clanRegistry.findCastleOwner(castleId);
    }

    public boolean hasDuplicateCastleOwners(int castleId) {
        return clanRegistry.hasDuplicateCastleOwners(castleId);
    }

    public CPledge findClan(String clanName) {
        return clanRegistry.find(clanName);
    }

    public boolean hasDuplicateClanNames(String clanName) {
        return clanRegistry.hasDuplicateNames(clanName);
    }

    public CPledge getClan(int clanId) {
        return clanRegistry.get(clanId);
    }

    public CPledge findHouseOwner(int houseId) {
        return clanRegistry.findHouseOwner(houseId);
    }

    public List<CPledge> getAuctionClans(int houseId, int bidderId) {
        return clanRegistry.auctionClans(houseId, bidderId);
    }

    public Collection<CPledge> getAllClans() {
        return clanRegistry.clans();
    }

    public Collection<CPledge> getActiveClanBlessings() {
        return clanRegistry.activeBlessings();
    }

    public void setWeather(int weather) {
        _weather = weather;
    }

    public int getWeather() {
        return _weather;
    }

    public void set_worldChatElabled(boolean flag) {
        _worldChatEnabled = flag;
    }

    public boolean isWorldChatElabled() {
        return _worldChatEnabled;
    }

    public CWorldObject[] getObject2() {
        return allObjects.toArray(CWorldObject[]::new);
    }

    /** Compatibility entry point for administrative spawn reloads. */
    public void getMapObject(int mapId) {
        CNpcMakerDB.despawnForReload(getMapObjects(mapId), mapId);
    }

    public void broadcastServerMessage(String message) {
        SC_SystemMessage.broadcast(message);
    }

    // Legacy callers pass template IDs, not world object IDs.
    public CNPC findNpc(int id) {
        return findNpcByNpcId(id);
    }

    public CNPC findNpcByNpcId(int npcId) {
        return npcLookup.find(npcId);
    }

    public List<CNPC> getNpcsByTemplateId(int npcId) {
        return npcLookup.findAll(npcId);
    }

    public CNPC findNpc(String name) {
        return npcLookup.find(name);
    }

    public static void npcIdentityChanged(CNPC npc) {
        final CWorld world = _instance;
        if (world != null) world.npcLookup.changed(npc);
    }

    public static void npcTemplateIdChanged(CNPCClassConst prototype, int previousId) {
        final CWorld world = _instance;
        if (world == null) return;
        world.npcLookup.templateChanged(prototype, previousId);
        final var table = NpcChatTable.current();
        final int currentId = prototype.get_npcId();
        if (table != null && (table.getTemplateGameTime(previousId) != null
                || table.getTemplateGameTime(currentId) != null)) {
            for (CNPC npc : world.getNpcsByTemplateId(currentId))
                if (npc.getNpcTemplate() == prototype) npc.requestTimedChatRefresh();
        }
    }

    public Stream<CWorldObject> createVisibleObjectsStream(int mapId) {
        Collection<CWorldObject> objects = getMapObjects(mapId);
        return objects.size() > 1024 ? objects.parallelStream() : objects.stream();
    }

    public void fillVisibleObjectsLimit(
            CWorldObject origin,
            int radius,
            int limit,
            List<CWorldObject> out) {

        if (out != null) clusterGrid.queryNearby(origin, radius, limit, out);
    }


}
