package l1j.server.server.model.world.instance.dungeon.time.updator;

import java.util.Calendar;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.gametime.CDateTime;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.gametime.CTimeListener;
import l1j.server.server.model.map.L1Map;
import l1j.server.server.model.map.L1WorldMap;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_PacketBox;
import l1j.server.server.model.network.core.sc.packet.SC_SkillSound;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.instance.CInstanceWork;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeInformationLoader;
import l1j.server.server.model.world.instance.dungeon.time.loader.DungeonTimeProgressLoader;

public final class DungeonTimeUpdator implements CTimeListener {
    private static final Logger LOG = Logger.getLogger(DungeonTimeUpdator.class.getName());
    private static final DungeonTimeUpdator INSTANCE = new DungeonTimeUpdator();
    private static final int KST_OFFSET_SECONDS = 9 * 3600;
    private static final int DAY_SECONDS = 24 * 3600;

    private volatile boolean running;
    private boolean resetInProgress;
    private long previousSecond = Long.MIN_VALUE;
    private long lastScheduledReset = Long.MIN_VALUE;
    private Calendar pendingScheduledReset;
    private long resetRetryAfterNanos;

    private DungeonTimeUpdator() { }

    public static DungeonTimeUpdator getInstance() { return INSTANCE; }

    public static void release() { INSTANCE.dispose(); }

    public static void reload() {
        DungeonTimeInformationLoader.reload();
        if (INSTANCE.running) reconcilePlayers();
    }

    public void run() {
        synchronized (this) {
            if (running) return;
            previousSecond = CGameTime.getDateTime().getSeconds();
            CGameTime.addRealListener(this, Calendar.SECOND);
            running = true;
        }
        reconcilePlayers();
    }

    public void dispose() {
        synchronized (this) {
            if (!running) return;
            running = false;
            CGameTime.removeRealListener(this, Calendar.SECOND);
        }
        reconcilePlayers();
    }

    public boolean is_running() { return running; }

    // Only administrative changes and reset boundaries need a roster pass.
    private static void reconcilePlayers() {
        for (L1PcInstance pc : CWorld.getInstance().getAllPlayers()) reconcile(pc);
    }

    private static void reconcile(L1PcInstance pc) {
        try {
            pc.refreshDungeonTime();
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Cannot refresh dungeon timer for " + pc.getId(), failure);
        }
    }

    public synchronized boolean do_initialize(Calendar time) {
        return submitReset((Calendar) time.clone(), false);
    }

    private boolean submitReset(Calendar time, boolean scheduled) {
        if (resetInProgress || (scheduled && resetRetryAfterNanos != 0
                && System.nanoTime() - resetRetryAfterNanos < 0)) return false;
        resetInProgress = true;
        try {
            CInstanceWork.execute(() -> applyReset(time, scheduled));
            return true;
        } catch (RejectedExecutionException failure) {
            resetInProgress = false;
            LOG.log(Level.WARNING, "Dungeon reset admission rejected", failure);
            return false;
        }
    }

    private void applyReset(Calendar time, boolean scheduled) {
        boolean done = false;
        try {
            final boolean changed;
            try {
                changed = DungeonTimeProgressLoader.resetAll(time);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Dungeon reset failed before notifying players", failure);
                return;
            }
            done = true;
            if (!changed) return;
            CWorld world = CWorld.getInstance();
            for (L1PcInstance pc : world.getAllPlayers()) {
                if (pc.getNetConnection() == null) continue;
                reconcile(pc);
                try {
                    SC_PacketBox.send(pc, SC_PacketBox.GREEN_MESSAGE, "전체 던전 시간이 초기화되었습니다.");
                    SC_SystemMessage.send(pc, "[NOTICE] All dungeon timers have been reset.");
                } catch (RuntimeException failure) {
                    LOG.log(Level.WARNING, "Dungeon reset notification failed for " + pc.getId(), failure);
                }
            }
            try {
                if (scheduled) teleportAfterReset(world);
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Dungeon reset relocation failed", failure);
            }
        } finally {
            synchronized (this) {
                if (scheduled) resetRetryAfterNanos = done ? 0 : System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                if (done && scheduled) {
                    lastScheduledReset = time.getTimeInMillis() / 1000L;
                    if (pendingScheduledReset == time) pendingScheduledReset = null;
                    Config.네쥬던전초기화 = time.get(Calendar.DAY_OF_WEEK);
                }
                resetInProgress = false;
            }
        }
    }

    @Override
    public synchronized void onSecondChanged(CDateTime time) {
        if (!running) return;
        long now = time.getSeconds();
        int hour = Config.DungeonResetHour, minute = Config.DungeonResetMinute;
        if (now > previousSecond && hour >= 0 && hour < 24 && minute >= 0 && minute < 60) {
            long boundary = resetBoundary(now, hour, minute);
            if (previousSecond < boundary && boundary > lastScheduledReset) {
                Calendar due = time.getCalendar();
                due.setTimeInMillis(boundary * 1000L);
                pendingScheduledReset = due;
            }
        }
        if (now > previousSecond) previousSecond = now;
        if (pendingScheduledReset != null) submitReset(pendingScheduledReset, true);
    }

    // With several missed days, only the most recent scheduled reset is relevant.
    public static long resetBoundary(long now, int hour, int minute) {
        long midnight = Math.floorDiv(now + KST_OFFSET_SECONDS, DAY_SECONDS) * DAY_SECONDS - KST_OFFSET_SECONDS;
        long boundary = midnight + hour * 3600L + minute * 60L;
        return boundary > now ? boundary - DAY_SECONDS : boundary;
    }

    private void teleportAfterReset(CWorld world) {
        final String message = "던전 초기화 시간으로, 더 이용하시기 위해서는 재입장 해주십시오.";
        try (var shared = new CAsyncSendConstBuffer(SC_PacketBox.nativeGreenWriter(message),
                Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (L1PcInstance pc : world.getAllPlayers())
                CSharedBroadcast.sendRecipientBestEffort(shared, pc);
        }
        for (int pass = 0; pass < 2; pass++) {
            for (int mapId = 53; mapId <= 54; mapId++) {
                L1Map terrain = L1WorldMap.getInstance().findMap(mapId);
                if (terrain == null) continue;
                for (L1PcInstance pc : world.getVisiblePlayers(terrain)) {
                    int stamp = pc.getSessionStamp();
                    if (!eligible(world, pc, terrain, stamp)) continue;
                    if (pass == 0) pc.TeleportToLocation(33430, 32823, 4, pc.getHeading(), 169, true, false);
                    else pc.TeleportImmediately(33436, 32812, 4);
                    SC_SkillSound.send(pc, pc.getId(), 491);
                }
            }
        }
    }

    private static boolean eligible(CWorld world, L1PcInstance pc, L1Map terrain, int stamp) {
        var session = pc.getNetConnection();
        return session != null && session.isConnected() && session.getActiveChar() == pc && !pc.isLogoutStarted()
                && pc.getSessionStamp() == stamp && pc.getMap() == terrain && pc.isPublishedIn(terrain)
                && world.findObject(pc.getId()) == pc;
    }
}
