// 요정 숲에서 플레이어가 없는 빈 칸에 정령의 돌을 하나씩 보충한다.
package l1j.server.server.model;

import java.lang.ref.WeakReference;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.datatables.CObjectDB;
import l1j.server.server.model.Instance.CItem;
import l1j.server.server.model.inventory.CGroundInventory;
import l1j.server.server.model.map.CMap;
import l1j.server.server.model.map.CWorldMap;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.shared.GameRandom;
import l1j.server.server.templates.CItemConstInfo;

public final class CElementalStoneMaker {
    private static final Logger LOG = Logger.getLogger(CElementalStoneMaker.class.getName());
    private static final short MAP_ID = 4;
    private static final int STONE_ID = 40515;
    private static final int MIN_X = 32911, END_X = 33141;
    private static final int MIN_Y = 32210, END_Y = 32500;
    private static final int PLAYER_RANGE = 20;
    private static final int MAX_ATTEMPTS = 32;
    private static final int INITIAL_BATCH = 8;
    private static final long FULL_DELAY = TimeUnit.MINUTES.toNanos(5);
    private static final long RETRY_DELAY = TimeUnit.SECONDS.toNanos(10);

    private static long[] identities = new long[0];
    private static long[] placements = new long[0];
    private static WeakReference<CWorld> owner = new WeakReference<>(null);
    private static int size;
    private static int limit;
    private static long nextCheck;
    private static long generation;
    private static boolean initialFill;
    private static boolean queued;
    private static CServerTimer timer;

    private CElementalStoneMaker() {}

    public static synchronized void start(int amount) {
        if (amount <= 0) {
            stop();
            return;
        }
        limit = Math.min(amount, (END_X - MIN_X) * (END_Y - MIN_Y));
        if (identities.length < limit) {
            identities = Arrays.copyOf(identities, limit);
            placements = Arrays.copyOf(placements, limit);
        }
        if (timer != null && !timer.isCancelled()) return;
        nextCheck = System.nanoTime();
        initialFill = true;
        queued = false;
        final long epoch = ++generation;
        timer = CWorldWork.scheduleWithFixedDelay(() -> timerExpired(epoch, false), 1_000L, 3_000L);
        if (timer == null) LOG.warning("정령의 돌 생성 예약 실패");
    }

    public static synchronized void stop() {
        ++generation;
        if (timer != null) timer.cancel();
        timer = null;
    }

    private static synchronized void timerExpired(long epoch, boolean continuation) {
        if (epoch != generation || timer == null || queued != continuation) return;
        queued = false;
        final long now = System.nanoTime();
        if (now - nextCheck < 0L) return;
        try {
            nextCheck = now + replenish(epoch, continuation);
        } catch (RuntimeException failure) {
            nextCheck = now + RETRY_DELAY;
            LOG.log(Level.WARNING, "정령의 돌 생성 실패", failure);
        }
    }

    private static long replenish(long epoch, boolean continuation) {
        final CMap map = CWorldMap.getInstance().findMap(MAP_ID);
        if (map == null || map.isNull()) return RETRY_DELAY;
        final CWorld world = CWorld.getInstance();
        if (!owner.refersTo(world)) {
            owner = new WeakReference<>(world);
            size = 0;
            initialFill = true;
        }
        if (size >= limit || (initialFill && !continuation)) {
            removeCollected(world, map);
            if (size >= limit) {
                initialFill = false;
                return FULL_DELAY;
            }
        }
        final CItemConstInfo stone = CObjectDB.GetItem(STONE_ID);
        if (stone == null) return RETRY_DELAY;
        final int before = size;
        final int goal = Math.min(limit, size + (initialFill ? INITIAL_BATCH : 1));
        for (int attempt = 0; attempt < MAX_ATTEMPTS && size < goal; attempt++) {
            final int x = GameRandom.nextInt(MIN_X, END_X);
            final int y = GameRandom.nextInt(MIN_Y, END_Y);
            if (!map.isInMap(x, y) || !map.isPassable(x, y)
                    || world.getClusterGrid().hasNearbyPlayer(map, x, y, PLAYER_RANGE)
                    || world.findGroundInventory(x, y, MAP_ID) != null) continue;
            final CGroundInventory tile = world.getInventory(new CLocation(x, y, map));
            if (tile == null) continue;
            synchronized (tile) {
                final CItem item = tile.dropOnEmptyTile(stone);
                if (item == null) continue;
                final long identity = world.smartIdOf(item);
                if (identity == 0L) {
                    tile.DeleteItemAmount(item, 1);
                    return RETRY_DELAY;
                }
                identities[size] = identity;
                placements[size++] = ((long) item.terrainPublicationRevision() << 32)
                        | Integer.toUnsignedLong(tile.getId());
            }
        }
        if (size >= limit) initialFill = false;
        else if (initialFill && size > before) queued = CWorldWork.tryExecute(() -> timerExpired(epoch, true));
        return 0L;
    }

    private static void removeCollected(CWorld world, CMap map) {
        int kept = 0;
        final var registry = world.getVisibleObjects(MAP_ID);
        for (int i = 0; i < size; i++) {
            final long identity = identities[i];
            final long placement = placements[i];
            if (!(world.findObjectBySmartId(identity) instanceof CItem item)
                    || item.getItemId() != STONE_ID) continue;
            final int revision = (int) (placement >>> 32);
            if (!item.isPublishedIn(map) || item.terrainPublicationRevision() != revision) {
                if (registry == null || !(registry.get((int) placement) instanceof CGroundInventory tile)) continue;
                synchronized (tile) {
                    if (tile.GetByServerID(item.getId()) != item) continue;
                    if (tile.getMap() != map && !keepRetiredStonePending(world, tile, item, revision)) continue;
                }
            }
            identities[kept] = identity;
            placements[kept++] = placement;
        }
        size = kept;
    }

    private static boolean keepRetiredStonePending(CWorld world, CGroundInventory tile, CItem item, int revision) {
        if (item.terrainPublicationRevision() != revision || !item.isPublishedIn(tile.getMap())
                || item.getCount() != 1) return false;
        if (CWorld.getInstance() != world || CWorldMap.getInstance().findMap(MAP_ID) == tile.getMap()
                || item.isGroundPickupPending() || item.isGroundDropUnsettled()) return true;
        if (tile.DeleteItemAmount(item, 1) != 1) return true;
        if (tile.getSize() == 0) world.removeVisibleObject(tile);
        return false;
    }
}
