package l1j.server.server.model.world.event;

import java.util.Objects;

/** A fixed-rate world action or a one-shot owner-admission action. */
public final class CEventTimer extends CEvent {
    private final long firstDelay;
    private final long interval;
    private final Runnable action;
    private long due;

    public CEventTimer(String id, Type type, long firstDelay, long interval, Runnable action) {
        super(id, type, false);
        if (firstDelay < 0L || interval < 0L) throw new IllegalArgumentException("Negative timer delay");
        this.firstDelay = firstDelay;
        this.interval = interval;
        this.action = Objects.requireNonNull(action);
    }

    @Override protected long Init(long now) {
        due = now + firstDelay;
        return due;
    }

    @Override protected long DoTickAction(long now) {
        action.run();
        if (interval == 0L) return DONE;
        due = now + interval - Math.max(0L, now - due) % interval;
        return due;
    }
}
