package l1j.server.server.model.Instance;

import java.util.concurrent.atomic.AtomicIntegerFieldUpdater;
import l1j.server.server.model.item.doll.CDoll;

/** One activation's state; the shared template has no owner-specific data. */
final class DollActivationInfo {
    private static final int ACTIVATING = 0;
    private static final int ACTIVE = 1;
    private static final int RETIRE_REQUESTED = 2;
    private static final int RETIRED = 3;
    private static final AtomicIntegerFieldUpdater<DollActivationInfo> STATE =
            AtomicIntegerFieldUpdater.newUpdater(DollActivationInfo.class, "state");

    final CDoll template;
    final int itemObjectId;
    final int itemLevel;
    final long expiresAtNanos;
    int appliedPotential;
    int[] appliedOptions;
    boolean directOptionsApplied;
    private volatile int state;

    DollActivationInfo(CDoll template, int itemObjectId, int itemLevel, long durationMillis) {
        this.template = java.util.Objects.requireNonNull(template);
        this.itemObjectId = itemObjectId;
        this.itemLevel = itemLevel;
        this.expiresAtNanos = System.nanoTime() + durationMillis * 1_000_000L;
    }

    long remainingMillis() {
        long nanos = expiresAtNanos - System.nanoTime();
        return nanos <= 0 ? 1 : 1 + (nanos - 1) / 1_000_000L;
    }

    boolean isActive() { return state == ACTIVE; }
    boolean isRetired() { return state >= RETIRE_REQUESTED; }

    /** Only the activation owner calls this, after completing all publication. */
    boolean finishActivation() {
        if (STATE.compareAndSet(this, ACTIVATING, ACTIVE)) return true;
        if (STATE.compareAndSet(this, RETIRE_REQUESTED, RETIRED)) return false;
        throw new IllegalStateException("Doll activation already completed");
    }

    /** True means this caller owns cleanup. During activation defer to its owner. */
    boolean retire() {
        for (;;) {
            final int observed = state;
            if (observed >= RETIRE_REQUESTED) return false;
            final int next = observed == ACTIVATING ? RETIRE_REQUESTED : RETIRED;
            if (STATE.compareAndSet(this, observed, next)) return observed == ACTIVE;
        }
    }
}
