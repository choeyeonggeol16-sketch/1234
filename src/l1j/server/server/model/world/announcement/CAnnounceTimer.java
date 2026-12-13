// 반복 공지 설정을 읽고 정해진 주기에 맞춰 공지를 방송한다. (GPL 2 이상, 무보증. src/NOTICE.txt 참조)
package l1j.server.server.model.world.announcement;

import java.io.BufferedReader;
import java.io.FileReader;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.Config;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.event.CEvent;
import l1j.server.server.model.world.event.CEventManager;
import l1j.server.server.model.world.event.CEventTimer;

public final class CAnnounceTimer {
    private static final Logger LOG = Logger.getLogger(CAnnounceTimer.class.getName());
    private static final String ID = "announcements";
    private static final String FILE = "data/Announcecycle.txt";
    private static final long FIRST_DELAY_MS = TimeUnit.MINUTES.toMillis(3L);
    private static final CAnnounceTimer INSTANCE = new CAnnounceTimer();

    private final Object reloadLock = new Object();
    private List<String> messages = List.of();
    private int nextMessage;
    private long intervalMs;

    private CAnnounceTimer() {}

    public static CAnnounceTimer getInstance() {
        return INSTANCE;
    }

    public boolean reload() {
        synchronized (reloadLock) {
            final List<String> loaded = new ArrayList<>();
            try (BufferedReader reader = new BufferedReader(new FileReader(FILE))) {
                for (String line; (line = reader.readLine()) != null;) {
                    if (!line.isEmpty()) loaded.add(line);
                }
            } catch (IOException failure) {
                LOG.log(Level.WARNING, "Could not load " + FILE, failure);
                return false;
            }

            final var manager = CEventManager.getInstance();
            final long nextInterval = TimeUnit.MINUTES.toMillis(Config.Show_Announcecycle_Time);
            final boolean enabled = Config.Use_Show_Announcecycle && !loaded.isEmpty();
            if (enabled && nextInterval <= 0L) {
                LOG.warning("Show_Announcecycle_Time must be positive");
                return false;
            }
            synchronized (this) {
                messages = List.copyOf(loaded);
                if (nextMessage >= loaded.size()) nextMessage = 0;
            }
            if (!enabled) return manager.ReloadAll(ID, List.of(), () -> {});
            if (nextInterval == intervalMs && manager.GetEvent(ID) != null) return true;
            final boolean installed = manager.Reload(new CEventTimer(ID, CEvent.Type.ET_ANNOUNCE,
                    FIRST_DELAY_MS, nextInterval, this::broadcast));
            if (installed) intervalMs = nextInterval;
            return installed;
        }
    }

    private void broadcast() {
        final String message;
        synchronized (this) {
            if (!Config.Use_Show_Announcecycle || messages.isEmpty()) return;
            message = messages.get(nextMessage);
            if (++nextMessage == messages.size()) nextMessage = 0;
        }
        try {
            CSharedBroadcast.sendWrittenRecipientsBestEffort(
                    CWorld.getInstance().getAllPlayers(), SC_SystemMessage.nativeWriter(message));
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Scheduled announcement failed", failure);
        }
    }
}
