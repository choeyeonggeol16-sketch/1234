// 이벤트의 등록 조건과 실행 주기, 종료 절차를 정의한다.
package l1j.server.server.model.world.event;

import java.util.Objects;
import java.util.concurrent.TimeUnit;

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

    protected abstract long DoTickAction(long now);

    protected void Reload(CEvent previous) {}

    protected void ReplacedBy(CEvent replacement) {}

    protected void Deactivate() { Stop(); }

    protected void Stop() {}
}
