package l1j.server.server.model.world.instance;
import l1j.server.server.model.network.thread.CServerTimer;

/** Record the next movement delay, allowing manual advancement without sleeping. */
public final class CInstanceWork {
    public static long delay;
    public static CServerTimer schedule(Runnable task, long ms) { delay=ms; return null; }
}
