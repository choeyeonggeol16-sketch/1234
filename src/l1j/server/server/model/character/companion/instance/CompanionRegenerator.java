package l1j.server.server.model.character.companion.instance;

import java.util.Calendar;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Consumer;

import l1j.server.DatabaseFactory;
import l1j.server.server.model.CWorld;
import l1j.server.server.model.character.companion.CompanionSettings;
import l1j.server.server.model.gametime.CDateTime;
import l1j.server.server.model.gametime.CGameTime;
import l1j.server.server.model.gametime.CTimeListener;
import l1j.server.server.model.network.core.broadcast.CAsyncSendConstBuffer;
import l1j.server.server.model.network.core.broadcast.CSharedBroadcast;
import l1j.server.server.model.network.core.sc.packet.SC_SystemMessage;
import l1j.server.server.model.world.CWorldWork;

/** Announces the daily boundary. Claims calculate eligibility independently of this listener. */
public final class CompanionRegenerator implements CTimeListener {
    private static final CompanionRegenerator INSTANCE = new CompanionRegenerator();
    private long announcedCycle;

    private CompanionRegenerator() {}

    public static CompanionRegenerator getInstance() {
        return INSTANCE;
    }

    public void do_run() {
        announcedCycle = CompanionTraining.cycleStartMillis(System.currentTimeMillis(),
                CompanionSettings.TRANING_INITIALIZE_HOUR);
        CGameTime.addRealListener(this, Calendar.HOUR_OF_DAY);
    }

    @Override
    public void onHourChanged(CDateTime time) {
        long cycle = CompanionTraining.cycleStartMillis(time.getSeconds() * 1000L,
                CompanionSettings.TRANING_INITIALIZE_HOUR);
        if (cycle <= announcedCycle) return;
        announcedCycle = cycle;
        CWorldWork.execute(CompanionRegenerator::announceReset);
    }

    public void do_traning_initialized(Consumer<Boolean> complete) {
        try {
            CWorldWork.execute(() -> {
                try {
                    CompanionTraining.resetAll();
                } catch (Exception failure) {
                    DatabaseFactory.logOperationFailure(CompanionRegenerator.class, "manual training reset", failure);
                    complete.accept(false);
                    return;
                }
                complete.accept(true);
                announceReset();
            });
        } catch (RejectedExecutionException failure) {
            complete.accept(false);
        }
    }

    private static void announceReset() {
        try (var shared = new CAsyncSendConstBuffer(
                SC_SystemMessage.nativeWriter("펫 훈련시간이 초기화 되었습니다."),
                Integer.MIN_VALUE, Integer.MAX_VALUE)) {
            for (var pc : CWorld.getInstance().getAllPlayers()) {
                CSharedBroadcast.sendRecipient(shared, pc);
            }
        }
    }
}
