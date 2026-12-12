package l1j.server.server.model.world.instance.dungeon.time;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1ItemInstance;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeInformationLoader;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeProgressLoader;
import l1j.server.server.model.world.instance.dungeon.time.progress.AccountTimeProgress;
import l1j.server.server.model.world.instance.dungeon.time.progress.CharacterTimeProgress;
import l1j.server.server.model.world.instance.dungeon.time.progress.DungeonTimeProgress;
import l1j.server.server.model.world.instance.dungeon.time.updator.DungeonTimeUpdator;
import l1j.server.server.shared.observer.CopyMapObservable;

public class DungeonTimeUserInformation {
    private static final Logger LOG = Logger.getLogger(DungeonTimeUserInformation.class.getName());
    private static final long CHECKPOINT_MS = TimeUnit.MINUTES.toMillis(1);
    private volatile Visit active;
    private volatile boolean retry;
    private final HashMap<Integer, DungeonTimeProgress<?>> character = new HashMap<>(8);
    private final HashMap<Integer, DungeonTimeProgress<?>> account = new HashMap<>(8);
    private long generation = DungeonTimeProgressLoader.generation();

    public static DungeonTimeUserInformation newInstance() { return new DungeonTimeUserInformation(); }

    private DungeonTimeUserInformation() { }

    private void refresh() {
        long current = DungeonTimeProgressLoader.generation();
        if (generation == current) return;
        stop(false);
        character.clear();
        account.clear();
        generation = current;
    }

    public synchronized void put_dungeon_progress(int timerId, CharacterTimeProgress progress) {
        refresh();
        if (progress.generation() == generation) character.put(timerId, progress);
    }

    public synchronized void put_dungeon_progress(int timerId, AccountTimeProgress progress) {
        refresh();
        if (progress.generation() == generation) account.put(timerId, progress);
    }

    public synchronized DungeonTimeProgress<?> remove_dungeon_progress(int timerId) {
        refresh();
        DungeonTimeProgress<?> progress = character.remove(timerId);
        return progress == null ? account.remove(timerId) : progress;
    }

    public synchronized Collection<DungeonTimeProgress<?>> get_character_progresses() {
        refresh();
        return List.copyOf(character.values());
    }

    public synchronized Collection<DungeonTimeProgress<?>> get_account_progresses() {
        refresh();
        return List.copyOf(account.values());
    }

    public synchronized DungeonTimeProgress<?> get_progress(DungeonTimeInformation info) {
        if (info == null) return null;
        refresh();
        return (info.get_is_account_share() ? account : character).get(info.get_timer_id());
    }

    public synchronized DungeonTimeProgress<?> get_progress(int timerId) {
        refresh();
        DungeonTimeProgress<?> progress = account.get(timerId);
        return progress == null ? character.get(timerId) : progress;
    }

    private DungeonTimeProgress<?> findOrCreate(L1PcInstance pc, DungeonTimeInformation info) {
        refresh();
        var progresses = info.get_is_account_share() ? account : character;
        int timerId = info.get_timer_id();
        DungeonTimeProgress<?> progress = progresses.get(timerId);
        if (progress == null) {
            progress = info.to_progress(pc);
            if (progress != null && progress.generation() == generation) {
                progresses.put(timerId, progress);
                save(progress);
            }
        }
        return progress;
    }

    private static boolean save(DungeonTimeProgress<?> progress) {
        try {
            DungeonTimeProgressLoader.update(progress);
            return true;
        } catch (RuntimeException failure) {
            // The in-memory value is still included in the next checkpoint and logout snapshot.
            LOG.log(Level.WARNING, "Dungeon timer save rejected for timer " + progress.get_timer_id(), failure);
            return false;
        }
    }

    // Use the published map. Exit positions can be changed for the next login
    // without moving the current actor, and attempted teleports can fail.
    public void onMapChanged(L1PcInstance pc) {
        final int display;
        synchronized (this) {
            final var socket = pc.getNetConnection();
            if (pc.isLogoutStarted() || socket == null || !socket.isCurrentCharacter(pc)
                    || pc.getSessionStamp() == 0 || pc.getClusterMapId() < 0) return;
            refresh();
            int mapId = pc.getClusterMapId();
            var info = DungeonTimeUpdator.getInstance().is_running()
                    ? DungeonTimeInformationLoader.getInstance().from_map_id(mapId) : null;
            Visit visit = active;
            if (visit != null && (visit.stamp != pc.getSessionStamp() || info == null
                    || info.get_timer_id() != visit.progress.get_timer_id()
                    || info.get_is_account_share() != (visit.progress instanceof AccountTimeProgress))) {
                stop(true);
                visit = null;
            }
            if (info == null) return;
            if (visit == null) {
                var progress = findOrCreate(pc, info);
                if (progress == null || progress.generation() != generation) return;
                active = visit = new Visit(pc, progress);
                progress.start(System.nanoTime());
                visit.arm();
            }
            if (visit.mapId == mapId) return;
            visit.mapId = mapId;
            display = visit.progress.get_remain_seconds();
        }
        display(pc, display);
    }

    private static void display(L1PcInstance pc, int seconds) {
        if (!pc.isNoPlayerCK() && !pc.isNoPlayerck2()) {
            SC_PacketBox.send(pc, SC_PacketBox.MAP_TIMER, seconds);
        }
    }

    // The selector can close a transport before its outstanding saves drain.
    // Mark the cutoff only. Cleanup, timer cancellation and SQL stay off the selector.
    public void transportClosing() {
        Visit visit = active;
        if (visit != null) visit.disconnectedAt = System.nanoTime();
    }

    public synchronized void endSession() {
        stop(false); // logout submits the final ordered snapshot
    }

    public synchronized void detachShop() {
        stop(true);
        // A detached shop can outlive another character on this account.
        // Its eventual logout must not write a stale account timer.
        character.clear();
        account.clear();
    }

    private void stop(boolean persist) {
        Visit visit = active;
        if (visit == null) return;
        active = null;
        retry = false;
        if (visit.timer != null) visit.timer.cancel();
        long cutoff = visit.disconnectedAt;
        visit.progress.pause(cutoff == 0L ? System.nanoTime() : cutoff);
        if (persist && !visit.zeroSaved && visit.progress.generation() == DungeonTimeProgressLoader.generation())
            save(visit.progress);
    }

    public void initialize(L1PcInstance pc) {
        synchronized (this) {
            DungeonTimeProgressLoader.delete(pc);
            stop(false);
            character.clear();
            account.clear();
        }
        onMapChanged(pc);
    }

    /** A null item is the existing NPC grant. A potion only refills exhausted time. */
    public boolean refill(L1PcInstance pc, DungeonTimeInformation info, L1ItemInstance item) {
        if (info == null || info.get_amount_seconds() <= 0 || !DungeonTimeProgressLoader.tryPinGeneration())
            return false;
        final boolean show;
        try {
            synchronized (this) {
                if (pc.isLogoutStarted() || DungeonTimeInformationLoader.getInstance()
                        .from_timer_id(info.get_timer_id()) != info) return false;
                var progress = get_progress(info);
                if (progress == null) return false;
                if (item != null && (progress.get_remain_seconds() > 0
                        || pc.getInventory().GetByServerID(item.getId()) != item
                        || pc.getInventory().DeleteItemAmount(item, 1) != 1)) return false;
                show = active != null && active.progress == progress;
                if (show) stop(false);
                progress.set_remain_seconds(info.get_amount_seconds());
                save(progress);
            }
        } finally {
            DungeonTimeProgressLoader.unpinGeneration();
        }
        if (show) onMapChanged(pc);
        return true;
    }

    // Normally the existing instance wheel owns the sole wakeup. Only if
    // admission was refused, let the existing PC controller retry it.
    public void retryAdmission() {
        if (!retry) return;
        final Visit visit;
        synchronized (this) {
            if (!retry || active == null) return;
            visit = active;
            long left = visit.wakeAt - System.nanoTime();
            if (left > 0L) {
                visit.schedule((left + 999_999L) / 1_000_000L);
                return;
            }
            retry = false;
        }
        visit.run();
    }

    private final class Visit implements Runnable {
        final L1PcInstance pc;
        final int stamp;
        final DungeonTimeProgress<?> progress;
        int mapId = -1;
        volatile long disconnectedAt;
        CServerTimer timer;
        long wakeAt;
        boolean zeroSaved;

        Visit(L1PcInstance pc, DungeonTimeProgress<?> progress) {
            this.pc = pc;
            this.stamp = pc.getSessionStamp();
            this.progress = progress;
        }

        void arm() {
            long nanos = progress.remainingNanos(System.nanoTime());
            long delay = nanos == 0 ? 1L : Math.min(CHECKPOINT_MS, (nanos + 999_999L) / 1_000_000L);
            schedule(delay);
        }

        void schedule(long delay) {
            wakeAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(delay);
            try {
                timer = CInstanceWork.schedule(this, delay);
            } catch (RuntimeException failure) {
                timer = null;
                if (!retry) LOG.log(Level.WARNING, "Dungeon timer admission failed for " + pc.getId(), failure);
            }
            retry = timer == null;
        }

        @Override public void run() {
            final var socket = pc.getNetConnection();
            if (socket == null || active != this) return;
            // Match TeleportImmediately's lock order. Never move a player while
            // holding the progress monitor. World publication re-enters onMapChanged.
            synchronized (socket) {
                synchronized (pc) {
                    if (!socket.isCurrentCharacter(pc) || pc.isLogoutStarted() || pc.getSessionStamp() != stamp
                            || CWorld.getInstance().findObject(pc.getId()) != pc) return;
                    final DungeonTimeInformation info;
                    synchronized (DungeonTimeUserInformation.this) {
                        if (active != this || disconnectedAt != 0L) return;
                        timer = null;
                        if (!DungeonTimeUpdator.getInstance().is_running()
                                || progress.generation() != DungeonTimeProgressLoader.generation()) {
                            stop(true);
                            return;
                        }
                        if (!pc.isPublishedIn(pc.getMap()) || mapId != pc.getClusterMapId()) {
                            schedule(1_000L);
                            return;
                        }
                        info = DungeonTimeInformationLoader.getInstance().from_map_id(mapId);
                        if (info == null || info.get_timer_id() != progress.get_timer_id()
                                || info.get_is_account_share() != (progress instanceof AccountTimeProgress)) {
                            stop(true);
                            return;
                        }
                        if (progress.get_remain_seconds() > 0) {
                            save(progress);
                            arm();
                            return;
                        }
                        if (!DungeonTimeProgressLoader.tryPinGeneration()) {
                            schedule(250L);
                            return;
                        }
                    }
                    try {
                        if (active != this || progress.generation() != DungeonTimeProgressLoader.generation()
                                || !DungeonTimeUpdator.getInstance().is_running()) return;
                        if (pc.TeleportImmediately(CopyMapObservable.RESET_X, CopyMapObservable.RESET_Y,
                                CopyMapObservable.RESET_MAPID)) {
                            pc.sendPackets(info.get_description() + " 사용 시간이 만료되었습니다.");
                        }
                    } finally {
                        DungeonTimeProgressLoader.unpinGeneration();
                        synchronized (DungeonTimeUserInformation.this) {
                            if (active == this && progress.generation() == DungeonTimeProgressLoader.generation()) {
                                if (!zeroSaved) zeroSaved = save(progress);
                                schedule(1_000L);
                            }
                        }
                    }
                }
            }
        }
    }
}
