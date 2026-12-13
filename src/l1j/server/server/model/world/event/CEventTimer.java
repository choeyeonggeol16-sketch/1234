// 지정한 대기 시간이 지나면 작업을 한 번 실행하거나 일정한 간격으로 반복한다.
package l1j.server.server.model.world.event;

import java.util.Objects;

public final class CEventTimer extends CEvent {
    private final long firstDelay;
    private final long interval;
    private final Runnable action;
    private long due;
    private boolean initialized;

    public CEventTimer(String id, Type type, long firstDelay, long interval, Runnable action) {
        super(id, type, false);
        if (firstDelay < 0L || interval < 0L) throw new IllegalArgumentException("Negative timer delay");
        this.firstDelay = firstDelay;
        this.interval = interval;
        this.action = Objects.requireNonNull(action);
    }

    @Override protected long Init(long now) {
        if (!initialized) {
            initialized = true;
            due = now + firstDelay;
        }
        return due;
    }

    @Override protected void Reload(CEvent previous) {
        final CEventTimer old = (CEventTimer) previous;
        if (interval > 0L && firstDelay == old.firstDelay && interval == old.interval
                && action.getClass() == old.action.getClass() && GetEventType() == old.GetEventType()) {
            initialized = old.initialized;
            due = old.due;
        }
    }

    @Override protected void Stop() { initialized = false; }

    @Override protected long DoTickAction(long now) {
        action.run();
        if (interval == 0L) return due = DONE;
        due = now + interval - Math.max(0L, now - due) % interval;
        return due;
    }
}
