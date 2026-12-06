package l1j.server.server.model.world.event;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

/** An event owns its domain state and returns the next deadline in its own clock. */
public abstract class CEvent {
    public static final long DONE = Long.MAX_VALUE;

    public enum Type { ET_WORLD, ET_MATCH, ET_ANNOUNCE, ET_MAINTENANCE, ET_SPAWN, ET_TRANSPORT }

    private final String id;
    private final Type type;
    private final boolean wallClock;

    protected CEvent(String id, Type type, boolean wallClock) {
        if (id == null || id.isBlank()) throw new IllegalArgumentException("Missing event id");
        this.id = id;
        this.type = Objects.requireNonNull(type);
        this.wallClock = wallClock;
    }

    public final String GetEventId() { return id; }
    public final Type GetEventType() { return type; }

    final boolean usesWallClock() { return wallClock; }

    final long now() {
        return wallClock ? System.currentTimeMillis() : TimeUnit.NANOSECONDS.toMillis(System.nanoTime());
    }

    protected boolean ShouldBeRegistered() { return true; }
    protected long Init(long now) { return now; }
    protected boolean InMyTick(long now, long deadline) { return now >= deadline; }
    protected boolean IsAllDone(long nextDeadline) { return nextDeadline == DONE; }

    /** Executed on the existing bounded world worker. */
    protected abstract long DoTickAction(long now);

    /** Copy valid domain state into the replacement, leaving the published definition intact. */
    protected void Reload(CEvent previous) {}

    /** Called after the replacement is published. */
    protected void ReplacedBy(CEvent replacement) {}

    /** Administrative disable or removal, while the world is still running. */
    protected void Deactivate() { Stop(); }

    /** Release the event's own admission state. World shutdown drains actors separately. */
    protected void Stop() {}
}
