package l1j.server.server.Controller;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.TimeZone;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;

/** The Giran manager has its own admission hours. Other island routes keep their rules. */
public class 잊섬Controller extends Thread {
    private static final Logger LOG = Logger.getLogger(잊섬Controller.class.getName());
    private static final String ID = "forgotten-island-manager";
    private static final long HOUR = 3_600_000L;
    private static final int[] OPEN_MINUTES = {0, 120, 360, 690, 840, 960, 1080, 1200, 1320};
    private static final DateTimeFormatter DISPLAY = DateTimeFormatter.ofPattern("MM-dd HH:mm");
    private static final 잊섬Controller _instance = new 잊섬Controller();

    private final List<L1PcInstance> list = new ArrayList<>();
    public volatile boolean isGmOpen;
    public volatile long openTime;
    private volatile long closesAt;
    private volatile boolean boarding;
    private long openedThrough = Long.MIN_VALUE;

    public static 잊섬Controller getInstance() { return _instance; }

    /** Run on the world clock even before the first conversation with the manager. */
    public static void Init() {
        CEventManager.getInstance().Reload(new CEvent(ID, CEvent.Type.ET_WORLD, true) {
            @Override protected long DoTickAction(long now) {
                return getInstance().TimerExpired(now);
            }

            @Override protected void Stop() {
                getInstance().StopEvent();
            }
        });
    }

    private static ZoneId zone() {
        String zone = Config.TIME_ZONE;
        return zone == null ? ZoneId.of("Asia/Seoul") : TimeZone.getTimeZone(zone).toZoneId();
    }

    // Startup in the middle of a window resumes only the time left in that window.
    private static long openingAt(long now) {
        var time = Instant.ofEpochMilli(now).atZone(zone());
        int minute = time.getHour() * 60 + time.getMinute();
        for (int i = OPEN_MINUTES.length - 1; i >= 0; --i) {
            int elapsed = minute - OPEN_MINUTES[i];
            if (elapsed < 0) continue;
            if (elapsed >= 60) break;
            return now - elapsed * 60_000L - Math.floorMod(now, 60_000L);
        }
        return Long.MIN_VALUE;
    }

    public boolean get잊섬Start() {
        long end = closesAt;
        long now = System.currentTimeMillis();
        return now < end && now >= end - HOUR;
    }

    public synchronized void set잊섬Start(boolean open) {
        if (open) OpenEvent(System.currentTimeMillis());
        else CloseEvent();
    }

    private void OpenEvent(long start) {
        openTime = start;
        openedThrough = Math.max(openedThrough, start);
        boarding = true;
        closesAt = start + HOUR;
    }

    private void CloseEvent() {
        closesAt = 0L;
        boarding = false;
    }

    private synchronized void StopEvent() {
        CloseEvent();
        isGmOpen = false;
        synchronized (list) { list.clear(); }
    }

    public void add_list(L1PcInstance pc) {
        synchronized (list) {
            if (pc != null && !list.contains(pc)) list.add(pc);
        }
    }

    public void removeList(L1PcInstance pc) {
        synchronized (list) { list.remove(pc); }
    }

    public void end_pc_map() {
        final L1PcInstance[] pending;
        synchronized (list) {
            if (list.isEmpty()) return;
            pending = list.toArray(L1PcInstance[]::new);
            list.clear();
        }
        for (L1PcInstance pc : pending) {
            if (pc.isDead() || pc.isLogoutStarted() || pc.getOnlineStatus() == 0) continue;
            try {
                if (pc.getMapId() >= 1708 && pc.getMapId() <= 1712)
                    pc.TeleportToLocation(33970, 33246, 4, 5, 169, true, false);
            } catch (RuntimeException problem) {
                LOG.log(Level.WARNING, "Forgotten Island return failed for " + pc.getId(), problem);
            }
        }
    }

    private synchronized long TimerExpired(long now) {
        if (closesAt != 0L) {
            if (now >= openTime && now < closesAt) return closesAt;
            CloseEvent();
            end_pc_map();
            CWorld.getInstance().broadcastServerMessage("잊혀진 섬 이용 시간이 만료되었습니다.");
        }
        long opening = openingAt(now);
        if (isGmOpen || opening > openedThrough) {
            long start = isGmOpen ? now : opening;
            isGmOpen = false;
            OpenEvent(start);
            CWorld.getInstance().broadcastServerMessage(now - start < 60_000L
                    ? "잊혀진 섬 입장이 1시간 동안 가능합니다." : "잊혀진 섬 입장이 가능합니다.");
            return closesAt;
        }
        end_pc_map();
        // Keep supporting the public GM flag while closed, without a dedicated thread.
        return now + 1_000L - Math.floorMod(now, 1_000L);
    }

    /** Legacy entry point. The server uses Init() and its existing event worker. */
    @Override public void run() { TimerExpired(System.currentTimeMillis()); }

    public String OpenTime() { return DISPLAY.format(Instant.ofEpochMilli(openTime).atZone(zone())); }

    public boolean isOpen() {
        long now = System.currentTimeMillis();
        return openingAt(now) == now - Math.floorMod(now, 1_000L);
    }

    public void set배탑승(boolean enabled) { boarding = enabled; }
    public boolean is배탑승() { return boarding; }
}
