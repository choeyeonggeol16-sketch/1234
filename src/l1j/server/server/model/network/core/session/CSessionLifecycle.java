package l1j.server.server.model.network.core.session;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import l1j.server.server.task.COwnedWork;

/** Owns blocking session transitions after the transport or character owner has published them. */
public final class CSessionLifecycle {
    private static final COwnedWork RELEASES = new COwnedWork("RKern-SessionRelease-",
            Math.clamp(Runtime.getRuntime().availableProcessors(), 2, 8), 8192, 0);
    private CSessionLifecycle() { }

    /** Socket release is mandatory. Its caller retains the terminal recovery path. */
    public static void release(Runnable task) throws RejectedExecutionException {
        RELEASES.execute(task);
    }

    /** Retire the published private store or retire the character for selection. */
    public static void retireCharacter(Runnable task) throws RejectedExecutionException {
        RELEASES.execute(task);
    }

    public static void stopAccepting() {
        RELEASES.stopAccepting();
    }

    public static boolean awaitDrained(long timeout, TimeUnit unit) throws InterruptedException {
        return RELEASES.awaitDrained(timeout, unit);
    }
}
