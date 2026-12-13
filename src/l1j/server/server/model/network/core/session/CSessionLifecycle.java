// 접속 세션의 생성과 종료 작업을 관리한다.
package l1j.server.server.model.network.core.session;

import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.TimeUnit;

import l1j.server.server.task.COwnedWork;

public final class CSessionLifecycle {
    private static final COwnedWork RELEASES = new COwnedWork("RKern-SessionRelease-",
            Math.clamp(Runtime.getRuntime().availableProcessors(), 2, 8), 8192, 0);
    private CSessionLifecycle() { }

    public static void release(Runnable task) throws RejectedExecutionException {
        RELEASES.execute(task);
    }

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
