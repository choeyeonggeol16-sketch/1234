package l1j.server.server.model.world.instance;

import java.util.Objects;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.function.BooleanSupplier;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.CSetting;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import java.util.concurrent.Future;
import l1j.server.server.model.map.L1Map;

/** One dungeon generation. Callbacks retain this handle, never just its reusable map number. */
public final class CInstantZone<T> {
    private static final Logger LOG = Logger.getLogger(CInstantZone.class.getName());
    private static final Runnable NO_CLEANUP = () -> {};
    final CInstantZoneManager<T> manager;
    final boolean borrowed;
    private final int id;
    private volatile L1Map map;
    private T encounter;
    private boolean closing;
    private boolean cleaned;
    private boolean retiring;
    private boolean eventPending;
    private Thread eventThread;
    private Future<?> event;
    private int entries;
    private Runnable cleanup;
    private int exitX, exitY, exitMap = -1;
    private volatile long exitPoint = CSetting.NO_RESTART_POINT;
    // Append-only pairs (character/session stamp, unique CacheD session).
    // Publish the length last. Saves take no room or player monitor and
    // never retain a character, its socket or its dungeon after a close.
    private volatile long[] enteredUserMap;
    private volatile int enteredLength;
    private long closedAt;
    private Set<Integer> evacuating;

    CInstantZone(CInstantZoneManager<T> manager, int id, boolean borrowed) {
        this.manager = manager;
        this.id = id;
        this.borrowed = borrowed;
    }

    void publish(L1Map map) { this.map = map; }
    public int mapId() { return id; }
    public L1Map map() { return map; }
    public boolean ownsMap() { return map != null && CInstantZoneManager.destination(id) == this; }

    public synchronized boolean acceptsTeleport(L1Map expected) {
        return !closing && encounter != null && map == expected && ownsMap();
    }

    public synchronized void setExit(int x, int y, int mapId) {
        exitX = x;
        exitY = y;
        exitMap = mapId;
        exitPoint = validLocation(x, y, mapId) ? CSetting.PackRestartPoint(x, y, mapId)
                : CSetting.NO_RESTART_POINT;
    }

    /** Encounters with a capacity limit reserve a place before starting the
     * asynchronous PC teleport. Only actual arrivals become participants. */
    public interface UserAdmission {
        boolean RequestEnterZone(L1PcInstance pc);
        boolean OnEnterZone(L1PcInstance pc, boolean arrived);
        void LeaveZoneWithoutTeleport(L1PcInstance pc);
    }

    public boolean EnterZone(L1PcInstance pc) {
        return tryEnter(() -> {
            if (!(encounter() instanceof UserAdmission admission)) return false;
            synchronized (pc) {
                if (pc.get_teleport() || pc.isLogoutStarted() || !ownsMap()) return false;
                return admission.RequestEnterZone(pc);
            }
        });
    }

    /** Called with the PC monitor held by finish/cancel/session teardown.
     * A forced move can supersede an outstanding request to another terrain. */
    public void OnEnterZone(L1PcInstance pc, boolean arrived) {
        if (encounter() instanceof UserAdmission admission
                && admission.OnEnterZone(pc, arrived && pc.getMap() == map && !pc.isLogoutStarted())) {
            rememberUser(userKey(pc), pc.getCacheDSessionEpoch());
        }
    }

    public static void LeaveZoneWithoutTeleport(L1PcInstance pc, L1Map previous) {
        if (previous == null) return;
        final var room = CInstantZoneManager.destination(previous.getId());
        if (room != null && room.map() == previous && room.encounter() instanceof UserAdmission admission)
            admission.LeaveZoneWithoutTeleport(pc);
    }

    /** Scripts call this only after party, ticket and encounter checks. Pin
     * this generation through teleport admission, never through its ACK. */
    public boolean EnterZoneWithNoCheck(L1PcInstance pc, int x, int y, int heading, int effect, boolean showEffect) {
        return tryEnter(() -> {
            synchronized (pc) {
                if (pc.get_teleport() || pc.isLogoutStarted() || !ownsMap()) return false;
                pc.TeleportToLocation(x, y, id, heading, effect, showEffect, false);
                if (!pc.get_teleport()) return false;
                rememberUser(userKey(pc), pc.getCacheDSessionEpoch());
                return true;
            }
        });
    }

    private static long userKey(L1PcInstance pc) {
        return (long) pc.getId() << 32 | Integer.toUnsignedLong(pc.getSessionStamp());
    }

    private synchronized void rememberUser(long key, long epoch) {
        if (epoch == 0 || entered(key, epoch)) return;
        int used = enteredLength;
        if (enteredUserMap == null) enteredUserMap = new long[2];
        else if (enteredUserMap.length == used) enteredUserMap = java.util.Arrays.copyOf(enteredUserMap, used * 2);
        enteredUserMap[used] = key;
        enteredUserMap[used + 1] = epoch;
        enteredLength = used + 2;
    }

    private boolean entered(long key, long epoch) {
        final int length = enteredLength;
        final long[] users = enteredUserMap;
        for (int i = 0; i < length; i += 2) {
            if (users[i] == key && users[i + 1] == epoch) return true;
        }
        return false;
    }

    private static boolean validLocation(int x, int y, int target) {
        return x > 0 && y > 0 && x <= 0xffff && y <= 0xffff && target >= 0 && target <= Short.MAX_VALUE;
    }

    /** Called under user-state ownership, including while a room drains.
     * Admission alone does not take effect until the actual terrain changes. */
    public long GetSavingPos(L1PcInstance pc, CSetting settings) {
        final L1Map terrain = map;
        if (terrain == null || pc.getMap() != terrain || pc.isDead() || pc.getCurrentHp() <= 0
                || pc.isGhost() || !entered(userKey(pc), pc.getCacheDSessionEpoch())
                || !ownsMap()) return CSetting.NO_RESTART_POINT;
        final L1WorldMap world = L1WorldMap.getInstance();
        if (world.findMap(id) != terrain) return CSetting.NO_RESTART_POINT;
        long point = settings.GetRestartPointForMap(id);
        final int template = terrain.getBaseMapId();
        if (point == CSetting.NO_RESTART_POINT && template != id)
            point = settings.GetRestartPointForMap(template);
        if (point == CSetting.NO_RESTART_POINT) point = exitPoint;
        if (point == CSetting.NO_RESTART_POINT) return point;
        final int x = settings.GetRestartX(point), y = settings.GetRestartY(point);
        final int target = settings.GetRestartMap(point);
        final L1Map destination = world.findMap(target);
        if (!validLocation(x, y, target) || destination == null || !destination.isInMap(x, y)
                || CInstantZoneManager.destination(target) != null) return CSetting.NO_RESTART_POINT;

        if (!CSetting.IsKeepPositionMap(target) || settings.GetRestartPointForMap(target) != CSetting.NO_RESTART_POINT) {
            // E.g. the ice caves redirect to 622. Saving 622 directly would
            // trigger a second return during login. Persist the permanent
            // template key so login applies its configured rule exactly once.
            if (template == id || settings.GetRestartPointForMap(template) != point)
                return CSetting.NO_RESTART_POINT;
            final L1Map base = world.findMap(template);
            final int tileX = pc.getX(), tileY = pc.getY();
            if (base == null || !validLocation(tileX, tileY, template) || !base.isInMap(tileX, tileY))
                return CSetting.NO_RESTART_POINT;
            point = CSetting.PackRestartPoint(tileX, tileY, template);
        }
        return pc.getMap() == terrain && map == terrain && ownsMap() ? point : CSetting.NO_RESTART_POINT;
    }

    void evacuateRemaining() {
        final L1Map terrain;
        final int x, y, destination;
        synchronized (this) {
            if (map == null || exitMap < 0 || !cleaned
                    || System.nanoTime() - closedAt < TimeUnit.SECONDS.toNanos(2L)) return;
            terrain = map;
            x = exitX;
            y = exitY;
            destination = exitMap;
        }
        for (L1PcInstance pc : CWorld.getInstance().getVisiblePlayers(terrain)) {
            if (pc.get_teleport()) continue;
            final var socket = pc.getNetConnection();
            if (socket == null || !socket.isConnected() || socket.getActiveChar() != pc) continue;
            final int playerId = pc.getId();
            synchronized (this) {
                if (map != terrain || retiring || !cleaned) return;
                if (evacuating == null) evacuating = new HashSet<>();
                if (!evacuating.add(playerId)) continue;
            }
            try {
                CIOThreadCallback.getInstance().completeSession(socket, () -> {
                    if (ownsMap() && pc.getMap() == terrain && !pc.get_teleport()
                            && pc.getNetConnection() == socket && socket.getActiveChar() == pc)
                        pc.TeleportImmediately(x, y, destination, false);
                }, failure -> finishEvacuation(playerId));
            } catch (RuntimeException | LinkageError failure) {
                // Submission itself may throw before installing its completion.
                finishEvacuation(playerId);
                LOG.log(Level.WARNING, "Dungeon evacuation admission failed: " + playerId, failure);
            }
        }
    }

    private synchronized void finishEvacuation(int playerId) {
        if (evacuating == null) return;
        evacuating.remove(playerId);
        if (evacuating.isEmpty()) evacuating = null;
    }

    void closePrepared() {
        requestClose(null);
    }

    public synchronized void bind(T value) {
        if (closing || encounter != null || map == null) throw new IllegalStateException("Dungeon unavailable");
        encounter = Objects.requireNonNull(value);
    }

    synchronized T encounter() { return closing ? null : encounter; }

    /** Pin the generation while an already-admitted operation enters the world. */
    public boolean enter(Runnable action) {
        return tryEnter(() -> { action.run(); return true; });
    }

    boolean tryEnter(BooleanSupplier action) {
        synchronized (this) {
            if (closing || encounter == null) return false;
            entries++;
        }
        try {
            return action.getAsBoolean();
        } finally {
            synchronized (this) { entries--; }
            finishClose();
        }
    }

    /** Finish a corpse/ground transaction on its original terrain, including during evacuation. */
    public boolean trySettle(L1Map expected, BooleanSupplier action) {
        synchronized (this) {
            if (expected == null || map != expected || retiring || (closing && cleanup == null && !cleaned))
                return false;
            entries++;
        }
        try {
            return action.getAsBoolean();
        } finally {
            synchronized (this) { entries--; }
            finishClose();
        }
    }

    public synchronized void onClose(Runnable action) {
        if (closing) throw new IllegalStateException("Dungeon closing");
        cleanup = Objects.requireNonNull(action);
    }

    public Future<?> start(Runnable script, Runnable onClose) { return start(script, onClose, 0L); }

    public Future<?> start(Runnable script, Runnable onClose, long delayMs) {
        Objects.requireNonNull(script);
        synchronized (this) {
            if (closing || eventPending || encounter == null) throw new IllegalStateException("Dungeon cannot start");
            cleanup = Objects.requireNonNull(onClose);
            eventPending = true;
        }
        final Future<?> scheduled;
        try {
            scheduled = CInstanceEvents.schedule(() -> {
                synchronized (this) {
                    if (closing) return;
                    eventThread = Thread.currentThread();
                }
                script.run();
            }, delayMs, this::eventRetired);
        } catch (RuntimeException | Error failure) {
            eventRetired();
            throw failure;
        }
        boolean cancel;
        synchronized (this) {
            cancel = closing;
            if (eventPending) event = scheduled;
        }
        if (cancel) scheduled.cancel(true);
        return scheduled;
    }

    private void eventRetired() {
        synchronized (this) {
            eventPending = false;
            eventThread = null;
            event = null;
            closing = true;
        }
        finishClose();
    }

    public void close(Runnable action) {
        requestClose(Objects.requireNonNull(action));
    }

    private void requestClose(Runnable action) {
        final Future<?> cancel;
        synchronized (this) {
            // Terrain still being copied is rolled back by the allocator
            // after the shutdown admission cutoff.
            if (closing || map == null) return;
            closing = true;
            if (action != null) cleanup = action;
            else if (cleanup == null) cleanup = NO_CLEANUP;
            cancel = eventThread == Thread.currentThread() ? null : event;
        }
        if (cancel != null) cancel.cancel(true);
        finishClose();
    }

    private void finishClose() {
        final Runnable action;
        synchronized (this) {
            if (!closing || entries != 0 || eventPending || cleanup == null) return;
            action = cleanup;
            cleanup = null;
        }
        try {
            action.run();
        } finally {
            synchronized (this) {
                encounter = null;
                closedAt = System.nanoTime();
                cleaned = true;
            }
            manager.cleaned(this);
        }
    }

    void reap() { manager.retire(this); }
    synchronized boolean beginRetirement() {
        if (!cleaned || entries != 0 || retiring || map == null) return false;
        retiring = true;
        return true;
    }
    synchronized void deferRetirement() { retiring = false; }
    synchronized void released() {
        map = null;
        evacuating = null;
    }
}
