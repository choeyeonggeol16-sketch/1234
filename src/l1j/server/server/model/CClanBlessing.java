package l1j.server.server.model;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.logging.Logger;

import l1j.server.server.datatables.ClanTable;
import l1j.server.server.model.Instance.L1PcInstance;
import l1j.server.server.model.network.core.sc.packet.SC_Pledge;
import l1j.server.server.model.network.thread.CIOThreadCallback;
import l1j.server.server.model.network.thread.CServerTimer;
import l1j.server.server.model.world.CWorldWork;
import l1j.server.server.storage.CacheD;

/** Drives the existing countdown for the world's active clan blessings. */
public final class CClanBlessing implements Runnable {
    private static final Logger LOG = Logger.getLogger(CClanBlessing.class.getName());
    private static final CClanBlessing INSTANCE = new CClanBlessing();
    private static final int TICK_MS = 2000;

    private final AtomicBoolean started = new AtomicBoolean(false);
    private final AtomicBoolean running = new AtomicBoolean(false);
    private final AtomicBoolean queued = new AtomicBoolean(false);
    private volatile boolean stopped = true;
    private volatile CServerTimer ticker;
    private volatile int generation;

    public static CClanBlessing getInstance() {
        return INSTANCE;
    }

    private CClanBlessing() {}

    public synchronized void start() {
        if (started.get()) return;
        stopped = false;
        final int epoch = ++generation;
        // Reuse one worker callback for this start generation; an older callback
        // cannot change the new generation's world state after stop/restart.
        final Runnable work = () -> {
            try {
                if (!stopped && generation == epoch) run();
            } finally {
                queued.set(false);
            }
        };
        // The timer signals the existing world worker for each clan countdown.
        final CServerTimer future = CServerTimer.fixedDelaySignal(() -> {
            if (stopped || generation != epoch || !queued.compareAndSet(false, true)) return;
            try {
                CWorldWork.execute(work);
            } catch (RejectedExecutionException rejected) {
                queued.set(false);
                // The next scheduled tick retries worker admission.
                LOG.log(Level.WARNING, "Clan blessing tick admission rejected", rejected);
            }
        }, 0L, TICK_MS);
        if (future == null) {
            stopped = true;
            ++generation;
            throw new RejectedExecutionException("Clan blessing recurring tick admission rejected");
        }
        ticker = future;
        started.set(true);
    }

    public synchronized void stop() {
        stopped = true;
        ++generation;
        final CServerTimer future = ticker;
        ticker = null;
        if (future != null) future.cancel();
        started.set(false);
    }

    @Override
    public void run() {
        if (stopped) return;

        if (!running.compareAndSet(false, true)) return;

        try {
            tickClanBuff();
        } catch (Throwable t) {
            LOG.log(Level.SEVERE, "Clan blessing tick error", t);
        } finally {
            running.set(false);
        }
    }

    private void tickClanBuff() {
        final CWorld world = CWorld.getInstance();
        final var cache = CacheD.getInstance();
        for (L1Clan clan : world.getActiveClanBlessings()) {
            try {
                synchronized (clan) {
                    final int clanId = clan.getClanId();
                    final int bless = clan.getBless();
                    if (bless == 0 || world.getClan(clanId) != clan || clan.hasPendingBlessingExpiry()
                            || cache.hasPendingOwnerApply(clanId)) continue;
                    final int slot = bless - 1;
                    clan.setBuffTime(slot, clan.getBuffTime(slot) - 1);
                    if (clan.getBuffTime(slot) != 0) continue;
                    final long generation = clan.beginBlessingExpiry(bless);
                    if (generation == 0) continue;
                    try {
                        cache.submitDbJobRetryOrdered(clanId, () -> expireBlessing(world, clan, clanId, bless, generation));
                    } catch (RuntimeException failure) {
                        clan.cancelBlessingExpiry(clanId, bless, generation);
                        throw failure;
                    }
                }
            } catch (RuntimeException failure) {
                LOG.log(Level.WARNING, "Clan blessing tick failed: " + clan.getClanId(), failure);
            }
        }
    }

    private void expireBlessing(CWorld world, L1Clan clan, int clanId, int bless, long generation) {
        if (world.getClan(clanId) != clan || !clan.matchesBlessingExpiry(clanId, bless, generation)) return;
        if (!ClanTable.persistBlessingExpiry(world, clan, clanId, bless, generation)) return;
        if (world.getClan(clanId) != clan) return;
        final long expired = clan.completeBlessingExpiry(clanId, bless, generation);
        if (expired == 0) return;
        try {
            for (L1PcInstance member : clan.getOnlineClanMember()) {
                final int stamp = member.getSessionStamp();
                CIOThreadCallback.getInstance().completeWarehouseMove(member, stamp, () -> {
                    if (member.getClan() != clan || !clan.matchesBlessing(0, expired)) return;
                    try { SC_Pledge.sendBless(member, clan, bless); }
                    finally { member.removeSkillEffect(bless + 504); }
                }, failure -> {
                    if (failure != null) LOG.log(Level.FINE, "Clan blessing expiry notification", failure);
                });
            }
        } catch (RuntimeException failure) {
            LOG.log(Level.WARNING, "Clan blessing expiry notification failed: " + clanId, failure);
        }
    }

}
